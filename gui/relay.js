// Gives a video to its window: a page cannot send the signature and the
// "Referer" that the video servers ask for, so this adds them. It also loads far
// ahead, as these servers are slow at times. Only reachable from this computer,
// and from the TV that the user chose to play it on, with a secret address for
// each video.
"use strict";
const http = require("node:http");
const { randomBytes } = require("node:crypto");
const { read, download, VideoError } = require("./source.js");
const { chooseSound } = require("./sound.js");

const PLAYLIST = "application/vnd.apple.mpegurl";
// Lets the page of our window, or of a TV, read the answers
const ANY_PAGE = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "*",
  "Access-Control-Expose-Headers": "Content-Length, Content-Range",
};
const PIECES_AHEAD = 40; // of the picture, and of the sound
const PIECES_BEHIND = 2;
const MAX_LOADED = 128 * 1024 * 1024; // bytes, for each video
const LOADING_TOGETHER = 2;
const SUBTITLES_AHEAD = 60; // seconds
const SUBTITLES_BEHIND = 20;

const attributes = (line) => Object.fromEntries(
  [...line.matchAll(/([A-Z0-9-]+)=(?:"([^"]*)"|([^,]*))/g)].map(([, name, quoted, plain]) => [name, quoted ?? plain]),
);

const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

// The pieces of a playlist: { uri, start, end }, in seconds
function piecesOf(playlist) {
  const pieces = [];
  let [start, length] = [0, 0];
  for (const line of playlist.split(/\r?\n/)) {
    if (line.startsWith("#EXTINF:")) length = parseFloat(line.slice(8)) || 0;
    if (!line || line.startsWith("#")) continue;
    pieces.push({ uri: line, start, end: start + length });
    start += length;
  }
  return pieces;
}

const cuesOf = (text) => text.replace(/\r\n?/g, "\n").replace(/^\uFEFF?WEBVTT[^\n]*\n(?:[^\n]+\n)*/, "");

// The pieces of the video that were loaded, around the ones being played
function createStore(referer) {
  const pieces = new Map(); // by address: { promise, size, controller }
  const places = new Map(); // by address: { list, index }
  let isClosed = false;
  let now = 0; // where the last piece asked for starts, in seconds

  function drop(url) {
    pieces.get(url)?.controller.abort();
    pieces.delete(url);
  }

  function load(url) {
    if (pieces.has(url)) return pieces.get(url).promise;
    const piece = { size: 0, controller: new AbortController() };
    pieces.set(url, piece);
    piece.promise = download(url, referer, { signal: piece.controller.signal }).then((bytes) => {
      piece.size = bytes.length;
      return bytes;
    });
    piece.promise.catch(() => {
      if (pieces.get(url) === piece) pieces.delete(url); // to try again
    });
    return piece.promise;
  }

  // Load what comes after the last piece asked for. Stops at an error, until the next one.
  function loadAhead(list) {
    while (!isClosed && list.loading < LOADING_TOGETHER) {
      if ([...pieces.values()].reduce((sum, { size }) => sum + size, 0) >= MAX_LOADED) return;
      const url = list.urls.slice(list.at + 1, list.at + 1 + PIECES_AHEAD).find((other) => !pieces.has(other));
      if (!url) return;
      list.loading++;
      load(url).then(() => true, () => false).then((isLoaded) => {
        list.loading--;
        if (isLoaded) loadAhead(list);
      });
    }
  }

  return {
    isClosed: () => isClosed,
    now: () => now,
    addList(added) {
      const list = { urls: added.map(({ url }) => url), at: -1, loading: 0 };
      added.forEach(({ url, start }, index) => places.set(url, { list, index, start }));
    },
    async get(url) {
      const place = places.get(url);
      if (!place) return download(url, referer);
      const { list, index, start } = place;
      now = start;
      list.at = index;
      list.urls.forEach((other, i) => {
        if (i < index - PIECES_BEHIND || i > index + PIECES_AHEAD) drop(other);
      });
      const bytes = await load(url);
      loadAhead(list);
      return bytes;
    },
    close() {
      isClosed = true;
      for (const url of [...pieces.keys()]) drop(url);
    },
  };
}

const SUBTITLE_PIECES = 3; // loaded at once

// `audio` is the sound to start with: "french" or "original"
async function openVideo({ player, master, referer, signature, audio, isAnime }, log) {
  const secret = randomBytes(16).toString("hex");
  const lines = (await read(master, referer)).split(/\r?\n/);
  // Only the best picture
  const [best] = lines
    .map((line, i) => ({ line, uri: lines[i + 1], ...attributes(line) }))
    .filter(({ line }) => line.startsWith("#EXT-X-STREAM-INF:"))
    .sort((a, b) => b.BANDWIDTH - a.BANDWIDTH);
  if (!best) throw new VideoError("noSource", "The video has no picture");
  const media = lines.filter((line) => line.startsWith("#EXT-X-MEDIA:")).map((line) => ({ line, ...attributes(line) }));
  const sounds = media.filter((track) => track.TYPE === "AUDIO" && best.AUDIO && track["GROUP-ID"] === best.AUDIO);
  const subtitles = media.filter((track) => track.TYPE === "SUBTITLES" && track.URI);
  const store = createStore(referer);

  const sign = (uri, base) => {
    const url = new URL(uri, base);
    for (const [key, value] of signature) if (!url.searchParams.has(key)) url.searchParams.set(key, value);
    return url.href;
  };
  // `origin` is the server that was asked: this computer and a TV do not use the same
  const local = (uri, base, origin) => {
    const url = sign(uri, base);
    const kind = new URL(url).pathname.endsWith(".m3u8") ? "list" : "piece";
    return `${origin}/${secret}/${kind}/${Buffer.from(url).toString("base64url")}${kind === "list" ? ".m3u8" : ".ts"}`;
  };
  const localize = (text, base, origin) => text
    .replace(/URI="([^"]+)"/g, (match, uri) => `URI="${local(uri, base, origin)}"`)
    .replace(/^(?!#)(\S+)$/gm, (match, uri) => local(uri, base, origin));

  // The picture with one of the sounds
  function masterWith(sound, origin) {
    const track = sounds[sound];
    const text = ["#EXTM3U", "#EXT-X-VERSION:3"];
    if (track) {
      // It may say neither, or only one
      const rest = track.line.replace(/,(DEFAULT|AUTOSELECT)=\w+/g, "");
      text.push(`${rest},DEFAULT=YES,AUTOSELECT=YES`);
    }
    text.push(best.line.replace(/,(SUBTITLES|CLOSED-CAPTIONS)=("[^"]*"|\w+)/g, ""), best.uri, "");
    return localize(text.join("\n"), master, origin);
  }

  // They do not change, and are asked for again by a TV or for another sound
  const kept = new Map();
  function once(key, load) {
    if (!kept.has(key)) {
      kept.set(key, load());
      kept.get(key).catch(() => kept.delete(key)); // to try again
    }
    return kept.get(key);
  }

  async function mediaList(url, origin) {
    const text = await once(url, async () => {
      const list = await read(url, referer);
      store.addList(piecesOf(list).map(({ uri, start }) => ({ url: sign(uri, url), start })));
      return list;
    });
    return localize(text, url, origin);
  }

  // The pieces of a subtitle track as one file, for a TV
  async function subtitleFile(index) {
    const list = sign(subtitles[index].URI, master);
    const pieces = piecesOf(await read(list, referer));
    const texts = [];
    // Luluvid refuses everything for a while when asked for too many at once
    const next = pieces.entries();
    await Promise.all(Array.from({ length: SUBTITLE_PIECES }, async () => {
      for (const [i, { uri }] of next) texts[i] = await read(sign(uri, list), referer);
    }));
    return `WEBVTT\n\n${texts.map(cuesOf).join("\n\n")}`;
  }

  // For our window: a file that never ends, with the pieces around the place being
  // played. All of them at once would make Luluvid refuse the video too.
  let subtitlesSent = null; // the answer in progress: one track is shown at a time
  async function sendSubtitles(index, res) {
    subtitlesSent?.end();
    subtitlesSent = res;
    const list = sign(subtitles[index].URI, master);
    const left = new Set(piecesOf(await once(list, () => read(list, referer))));
    const sent = new Set(); // a cue can be in two pieces
    res.writeHead(200, { "Content-Type": "text/vtt", ...ANY_PAGE });
    res.write("WEBVTT\n\n");
    while (left.size && !store.isClosed() && !res.destroyed && !res.writableEnded) {
      const now = store.now();
      const piece = [...left].find(({ start, end }) => end > now - SUBTITLES_BEHIND && start < now + SUBTITLES_AHEAD);
      if (!piece) {
        await pause(500);
        continue;
      }
      try {
        const url = sign(piece.uri, list);
        const cues = cuesOf(await once(url, () => read(url, referer))).split(/\n{2,}/);
        for (const cue of cues) {
          if (!cue.trim() || sent.has(cue.trim()) || res.writableEnded) continue;
          sent.add(cue.trim());
          res.write(`${cue.trim()}\n\n`);
        }
        left.delete(piece);
      } catch (err) {
        log("ERROR", `${player}, subtitles: ${err.message}`);
        if (err.isFinal) left.delete(piece);
        else await pause(5000);
      }
    }
    res.end();
  }

  async function answer(req, res) {
    const origin = `http://${req.socket.localAddress}:${req.socket.localPort}`;
    const send = (type, body) => {
      const bytes = Buffer.from(body);
      const headers = { "Content-Type": type, ...ANY_PAGE };
      const range = /^bytes=(\d+)-(\d*)$/.exec(req.headers.range || "");
      const from = range ? Number(range[1]) : 0;
      const to = Math.min(range && range[2] ? Number(range[2]) : Infinity, bytes.length - 1);
      if (range && from <= to) {
        res.writeHead(206, { ...headers, "Content-Length": to - from + 1, "Content-Range": `bytes ${from}-${to}/${bytes.length}` });
        res.end(bytes.subarray(from, to + 1));
      } else {
        res.writeHead(200, { ...headers, "Content-Length": bytes.length });
        res.end(bytes);
      }
    };
    const [, given, kind, name = ""] = req.url.split("/");
    if (given !== secret) {
      res.writeHead(404).end();
      return;
    }
    if (req.method === "OPTIONS") { // a TV asks first
      res.writeHead(204, ANY_PAGE).end();
      return;
    }
    try {
      const url = Buffer.from(name.split(".")[0], "base64url").toString();
      if (kind === "master") send(PLAYLIST, masterWith(parseInt(name, 10), origin));
      else if (kind === "subtitles" && req.socket.localAddress === "127.0.0.1") await sendSubtitles(parseInt(name, 10), res);
      else if (kind === "subtitles") send("text/vtt", await once(name, () => subtitleFile(parseInt(name, 10))));
      else if (kind === "list") send(PLAYLIST, await mediaList(url, origin));
      else send(/\.(mp4|m4s)$/.test(new URL(url).pathname) ? "video/mp4" : "video/mp2t", await store.get(url));
    } catch (err) {
      if (err.name !== "AbortError") log("ERROR", `${player}, ${kind}: ${err.message}`);
      if (!res.headersSent) res.writeHead(502).end();
    }
  }

  // Resolves to the server and the start of its addresses
  async function listen(listener, ip) {
    const server = http.createServer(listener);
    await new Promise((resolve, reject) => {
      server.once("error", reject);
      server.listen(0, ip, resolve);
    });
    return { server, base: `http://${ip}:${server.address().port}/${secret}` };
  }
  const stop = ({ server }) => {
    server.close();
    server.closeAllConnections();
  };
  const addresses = (base) => ({
    sounds: sounds.length ? sounds.map((track, i) => `${base}/master/${i}.m3u8`) : [`${base}/master/0.m3u8`],
    subtitles: subtitles.map((track, i) => `${base}/subtitles/${i}.vtt`),
  });
  const own = await listen(answer, "127.0.0.1");
  const urls = addresses(own.base);
  let shared = null; // the server for a TV

  const first = chooseSound(sounds.map((track) => ({
    name: track.NAME || "", language: track.LANGUAGE || "", isDefault: track.DEFAULT === "YES",
  })), audio);
  // The anime have them apart from the picture, off or with any language as the
  // default. Those for only some lines are the last choice.
  const french = subtitles.filter((track) => /^fr/i.test(track.LANGUAGE || ""));
  const isForced = (track) => track.FORCED === "YES" || /forced/i.test(track.NAME || "");
  const firstSubtitle = isAnime && audio === "original" ? french.find((track) => !isForced(track)) || french[0] : null;
  return {
    player,
    url: urls.sounds[0],
    sounds: sounds.map((track, i) => ({ name: track.NAME, url: urls.sounds[i], isFirst: i === first })),
    subtitles: subtitles.map((track, i) => ({ name: track.NAME, language: track.LANGUAGE, url: urls.subtitles[i] })),
    firstSubtitle: subtitles.indexOf(firstSubtitle), // or -1 for none
    quality: best.RESOLUTION,
    // Let the TV at `device` read the video, and nothing else, at the address `ip`
    // of this computer. Resolves to the addresses to give it,
    // and to `isMp4`, whether its pieces are MP4 files.
    async share(ip, device) {
      this.unshare();
      shared = await listen((req, res) => {
        if (req.socket.remoteAddress === device) answer(req, res);
        else req.socket.destroy();
      }, ip);
      const isMp4 = (await mediaList(sign(best.uri, master), shared.base)).includes("#EXT-X-MAP");
      return { ...addresses(shared.base), isMp4 };
    },
    unshare() {
      if (shared) stop(shared);
      shared = null;
    },
    close() {
      store.close();
      this.unshare();
      stop(own);
    },
  };
}

module.exports = { openVideo };
