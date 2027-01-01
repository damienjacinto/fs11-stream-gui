// Finds the video of a film or an episode, on the site and in the players' pages.
"use strict";
const animeSama = require("./anime-sama.js");

const UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
const ANSWER_TIMEOUT = 8000; // ms for a server to start answering
const STALL_TIMEOUT = 10000; // ms without receiving anything
const PIECE_ATTEMPTS = 5;

const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const hostOf = (url) => new URL(url).host;

// `reason` is the text to show, in messages.js
class VideoError extends Error {
  constructor(reason, message) {
    super(message);
    this.reason = reason;
  }
}

// With `json`, it is sent as a POST request. The bytes have `address`, where they
// came from after the redirects.
async function readBytes(url, referer, { signal, timeout, json }) {
  const stalled = new AbortController();
  let timer;
  const wait = (ms) => {
    clearTimeout(timer);
    timer = setTimeout(() => stalled.abort(new VideoError("serverDown", `${hostOf(url)} does not answer`)), ms);
  };
  wait(timeout);
  try {
    const answer = await fetch(url, {
      headers: { "User-Agent": UA, Referer: referer, ...(json && { "Content-Type": "application/json" }) },
      ...(json && { method: "POST", body: JSON.stringify(json) }),
      signal: signal ? AbortSignal.any([signal, stalled.signal]) : stalled.signal,
    });
    if (!answer.ok) {
      const err = new VideoError(answer.status < 500 ? "videoGone" : "serverDown", `HTTP ${answer.status} from ${hostOf(url)}`);
      err.isFinal = answer.status < 500 && answer.status !== 429;
      throw err;
    }
    const chunks = [];
    for await (const chunk of answer.body) {
      chunks.push(chunk);
      wait(STALL_TIMEOUT);
    }
    return Object.assign(Buffer.concat(chunks), { address: answer.url });
  } finally {
    clearTimeout(timer);
  }
}

// The servers are slow at times: ask again when one does not answer
async function download(url, referer, { signal, attempts = PIECE_ATTEMPTS, timeout = STALL_TIMEOUT, json } = {}) {
  for (let attempt = 1; ; attempt++) {
    try {
      return await readBytes(url, referer, { signal, timeout, json });
    } catch (err) {
      if (attempt >= attempts || err.isFinal || signal?.aborted) throw err;
      await pause(500 * attempt);
    }
  }
}

async function read(url, referer, attempts = 3) {
  return (await download(url, referer, { attempts, timeout: ANSWER_TIMEOUT })).toString("utf8");
}

// Put back the words of a packed script: each is replaced by its index in the given base
function unpack(code, base, words) {
  const digits = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
  return code.replace(/\b\w+\b/g, (word) => {
    let index = 0;
    for (const char of word) {
      const digit = digits.indexOf(char);
      if (digit < 0 || digit >= base) return word;
      index = index * base + digit;
    }
    return words[index] || word;
  });
}

function findPacked(html, embed) {
  for (const [, code, base, words] of html.matchAll(/}\('(.*?)',(\d+),\d+,'(.*?)'\.split\('\|'\)/gs)) {
    const found = /file:\s*"(https?:\/\/[^"]+?\.m3u8[^"]*)"/.exec(unpack(code, Number(base), words.split("|")));
    if (found) return { master: found[1], referer: embed, signature: [] };
  }
  return null;
}

// VOE writes the details of its video as a JSON text that it hid: with ROT13,
// marks put in, base64, each character moved by 3, reversed, then base64 again
function decodeVoe(hidden) {
  let text = hidden.replace(/[a-z]/gi, (char) => {
    const start = char <= "Z" ? 65 : 97;
    return String.fromCharCode(((char.charCodeAt(0) - start + 13) % 26) + start);
  });
  for (const mark of ["@$", "^^", "~@", "%?", "*~", "!!", "#&"]) text = text.replaceAll(mark, "");
  const moved = [...Buffer.from(text, "base64")].map((byte) => String.fromCharCode(byte - 3)).reverse().join("");
  return JSON.parse(Buffer.from(moved, "base64").toString("utf8"));
}

const isPlaylist = (url) => /^https:\/\/\S+\.m3u8/.test(url || "");

// The number of times that a page of VOE can send to another one
const MAX_MOVES = 3;

// From the page of each player: { master, referer, signature }, or null.
// `embed` is the address on the site, and `page` where it led.
const FINDERS = {
  vidzy(html, { embed, site }) {
    const found = /\bSRC\s*=\s*"(https?:[^"]+?master\.m3u8[^"]*)"/i.exec(html);
    if (!found) return findPacked(html, embed); // the anime site has a few of Luluvid's here
    const master = found[1].replaceAll("\\/", "/");
    // Every address of the video needs the signature of the first one: all that
    // it has, since Vidzy adds to it at times
    return { master, referer: site, signature: [...new URL(master).searchParams] };
  },
  uqload(html, { embed }) {
    const video = findPacked(html, embed);
    // Its page still answers once the video is deleted, and says so
    if (!video && /no longer available|expired or has been deleted/i.test(html)) {
      throw Object.assign(new VideoError("videoGone", "the video was deleted"), { isFinal: true });
    }
    return video;
  },
  luluvid(html, context) {
    // The anime site has a few of Filemoon's here
    return findPacked(html, context.embed) || (/^https:\/\/vidara/.test(context.page) ? FINDERS.filmoon(html, context) : null);
  },
  // Its pages first send to the domain of the day
  async voe(html, { page, attempts }) {
    for (let move = 0; move <= MAX_MOVES; move++) {
      const hidden = /<script type="application\/json">\s*\["([^"]+)"\]\s*<\/script>/.exec(html);
      if (hidden) {
        let master;
        try {
          master = decodeVoe(hidden[1])?.source;
        } catch {
          return null; // hidden in another way
        }
        return isPlaylist(master) ? { master, referer: page, signature: [] } : null;
      }
      const next = /window\.location\.href\s*=\s*'(https:\/\/[^']+)'/.exec(html);
      if (!next) return null;
      const bytes = await download(next[1], page, { attempts, timeout: ANSWER_TIMEOUT });
      [html, page] = [bytes.toString("utf8"), bytes.address];
    }
    return null;
  },
  vidmoly(html, { embed }) {
    const found = /\bfile:\s*["'](https:\/\/[^"']+?\.m3u8[^"']*)["']/.exec(html);
    return found ? { master: found[1], referer: embed, signature: [] } : null;
  },
  // Its page asks its server for the video, with the code at the end of its address
  async filmoon(html, { page, attempts }) {
    const { origin, pathname } = new URL(page);
    const code = /\/e\/([A-Za-z0-9]+)/.exec(pathname);
    if (!code) return null;
    const bytes = await download(`${origin}/api/stream`, page, { attempts, timeout: ANSWER_TIMEOUT, json: { filecode: code[1] } });
    let master;
    try {
      master = JSON.parse(bytes.toString("utf8"))?.streaming_url;
    } catch {
      return null;
    }
    return isPlaylist(master) ? { master, referer: page, signature: [] } : null;
  },
};

// The page of `player` among those of an episode or a film, by the names of the
// site, which has another one for Filemoon in the series
const embedOf = (embeds, player) => embeds[player] || (player === "filmoon" && embeds.netu) || "";

// The pages of the players that have it: { vidzy: address, … }
async function findEmbeds({ domain, isAnime, id, episode, version, audio }) {
  const site = `https://${domain}/`;
  if (animeSama.isOfAnimeSama(id)) {
    const versions = await animeSama.fetchEpisodes(id, (url) => read(url, site));
    const found = versions.find((entry) => entry.version === version)?.episodes.find(({ number }) => number === episode);
    if (!found) throw new VideoError("episodeUnavailable", `No episode ${episode} in ${version}`);
    return found.embeds;
  }
  const parse = (text) => {
    try {
      return JSON.parse(text) || {};
    } catch {
      throw new VideoError("serverDown", "The site did not send the list of players");
    }
  };
  if (episode) {
    const versions = parse(await read(`${site}${isAnime ? "engine/ajax/manga_episodes_api.php" : "ep-data.php"}?id=${id}`, site));
    const embeds = versions[version] && versions[version][episode];
    if (!embeds) throw new VideoError("episodeUnavailable", `No episode ${episode} in ${version}`);
    return embeds;
  }
  const { players } = parse(await read(`${site}engine/ajax/film_api.php?id=${id}`, site));
  const embeds = {};
  for (const [player, entries] of Object.entries(players || {})) {
    // Some players have the original sound as another video; the others as a sound track, or not at all
    const embed = entries && ((audio === "original" && entries.vostfr) || entries.default);
    if (embed) embeds[player] = embed;
  }
  if (!Object.keys(embeds).length) throw new VideoError("noVideoYet", "No players found");
  return embeds;
}

// What `open` gives for the first of the players `film.order` whose video opens.
// It gets { player, master, referer, signature, audio }.
async function findVideo(film, open, log) {
  const embeds = await findEmbeds(film);
  const site = `https://${film.domain}/`;
  const order = film.order.filter((player) => embedOf(embeds, player));
  if (!order.length) throw new VideoError("noSource", "None of the chosen players has it");
  const players = [...order]; // to switch to another one from the video
  // A version chosen for an episode says its sound
  const audio = film.episode ? (film.version === "vf" ? "french" : "original") : film.audio;
  let failure;
  // One chance each, then insist, in case the servers are only slow
  for (const attempts of [1, 2]) {
    for (const player of [...order]) {
      try {
        const embed = await animeSama.embedPage(embedOf(embeds, player), (url) => read(url, site, attempts));
        const bytes = await download(embed, site, { attempts, timeout: ANSWER_TIMEOUT });
        const video = await FINDERS[player](bytes.toString("utf8"), { embed, page: bytes.address, site, attempts });
        if (!video) throw Object.assign(new VideoError("noSource", "no video address in its page"), { isFinal: true });
        return Object.assign(await open({ player, audio, isAnime: film.isAnime, ...video }), { players });
      } catch (err) {
        log("ERROR", `${player}: ${err.message}`);
        failure = err;
        if (err.isFinal) order.splice(order.indexOf(player), 1);
      }
    }
  }
  throw failure;
}

module.exports = { findVideo, embedOf, read, download, VideoError };
