// Finds the video of a film or an episode, on the site and in the players' pages.
"use strict";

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

async function readBytes(url, referer, { signal, timeout }) {
  const stalled = new AbortController();
  let timer;
  const wait = (ms) => {
    clearTimeout(timer);
    timer = setTimeout(() => stalled.abort(new VideoError("serverDown", `${hostOf(url)} does not answer`)), ms);
  };
  wait(timeout);
  try {
    const answer = await fetch(url, {
      headers: { "User-Agent": UA, Referer: referer },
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
    return Buffer.concat(chunks);
  } finally {
    clearTimeout(timer);
  }
}

// The servers are slow at times: ask again when one does not answer
async function download(url, referer, { signal, attempts = PIECE_ATTEMPTS, timeout = STALL_TIMEOUT } = {}) {
  for (let attempt = 1; ; attempt++) {
    try {
      return await readBytes(url, referer, { signal, timeout });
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

// From the page of each player: { master, referer, signature }, or null
const FINDERS = {
  vidzy(html, embed, site) {
    const found = /\bSRC\s*=\s*"(https?:[^"]+?master\.m3u8[^"]*)"/i.exec(html);
    if (!found) return findPacked(html, embed); // the anime site has a few of Luluvid's here
    const master = found[1].replaceAll("\\/", "/");
    // Every address of the video needs the signature of the first one
    const signature = [...new URL(master).searchParams].filter(([key]) => key === "s" || key === "e");
    return { master, referer: site, signature };
  },
  uqload: findPacked,
  luluvid: findPacked,
};

// The pages of the players that have it: { vidzy: address, … }
async function findEmbeds({ domain, isAnime, id, episode, version, audio }) {
  const site = `https://${domain}/`;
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
  const order = film.order.filter((player) => embeds[player]);
  if (!order.length) throw new VideoError("noSource", "None of the chosen players has it");
  // A version chosen for an episode says its sound
  const audio = film.episode ? (film.version === "vf" ? "french" : "original") : film.audio;
  let failure;
  // One chance each, then insist, in case the servers are only slow
  for (const attempts of [1, 2]) {
    for (const player of [...order]) {
      try {
        const video = FINDERS[player](await read(embeds[player], site, attempts), embeds[player], site);
        if (!video) throw Object.assign(new VideoError("noSource", "no video address in its page"), { isFinal: true });
        return await open({ player, audio, isAnime: film.isAnime, ...video });
      } catch (err) {
        log("ERROR", `${player}: ${err.message}`);
        failure = err;
        if (err.isFinal) order.splice(order.indexOf(player), 1);
      }
    }
  }
  throw failure;
}

module.exports = { findVideo, read, download, VideoError };
