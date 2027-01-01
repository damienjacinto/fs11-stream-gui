// The Children side: Okoo, the kids' offer of France Télévisions (france.tv).
// Replays only (video on demand): no ads, no DRM. The videos are only served
// in France. The Android TV app does the same, in Okoo.kt.
//
// - The lists are the programmes and films of the pages of france.tv/enfants/,
//   by age, with their posters (signed addresses of the site's image server).
// - A programme has seasons (links on its page); the episodes of a season come
//   from the Yatta API, which also lists replays that are gone or not out yet:
//   each one is checked with the player API, which says so.
// - A film is a page with its video id.
// - The player API gives an HLS address (when asked as Safari on iOS) and a
//   service that signs it. The video window plays it through relay.js.
//
// Ids: "ok:p:<path>" a whole programme, "ok:s:<path>" a season (or a programme
// without seasons), "ok:f:<path>.html" a film. <path> is that of the page.
"use strict";

const https = require("node:https");

const SITE = "https://www.france.tv";
const YATTA = "https://api-front.yatta.francetv.fr/standard/publish/taxonomies";
const PLAYER_API = "https://player.webservices.francetelevisions.fr/v1/videos";
const UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
const ID = "ok:";

// The pages of the ages, as the site names them
const AGES = { "3-5": "trois-cinq-ans", "6-8": "six-huit-ans", "9-12": "neuf-douze-ans" };
// The shelves of films, the only ones where a film counts: the others show episodes
const FILMS = /films/i;
// Shelves without cartoons or series: podcasts, tutorials, games, magazines…
const LEFT_OUT = /podcast|tuto|fort boyard|savoir plus|pourrait [êe]tre nous|collections|okoo-koo|joue avec|prodige|comprendre/i;
// The label of the podcasts on their cards
const PODCAST = />\s*PODCAST\s*</;
// Pages that are not for kids, or not programmes
const NOT_PROGRAMME = /^\/(collection|jeux-et-divertissements|documentaires|info|sport)\//;

const isOkoo = (id) => String(id || "").startsWith(ID);
const isWhole = (id) => String(id || "").startsWith(`${ID}p:`);
const isFilmId = (id) => String(id || "").startsWith(`${ID}f:`);
const pathOf = (id) => String(id).slice(ID.length + 2);
const wholeId = (id) => {
  if (!isOkoo(id) || isFilmId(id) || isWhole(id)) return id;
  // A season's page is under its programme's
  const path = pathOf(id).replace(/\/[^/]*saison-\d+$/, "");
  return `${ID}p:${path}`;
};

function get(url, { timeout = 15000, redirects = 5 } = {}) {
  return new Promise((resolve, reject) => {
    const req = https.get(url, { headers: { "User-Agent": UA, "Accept-Language": "fr-FR,fr;q=0.9" } }, (res) => {
      if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location && redirects > 0) {
        res.resume();
        return resolve(get(new URL(res.headers.location, url).href, { timeout, redirects: redirects - 1 }));
      }
      const chunks = [];
      res.on("data", (c) => chunks.push(c));
      res.on("end", () => resolve({ status: res.statusCode, text: Buffer.concat(chunks).toString("utf8") }));
      res.on("error", reject);
    });
    req.on("error", reject);
    req.setTimeout(timeout, () => req.destroy(new Error(`Timeout for ${url}`)));
  });
}

async function getText(url) {
  const { status, text } = await get(url);
  if (status !== 200) throw new Error(`HTTP ${status} for ${url}`);
  return text;
}

const ENTITIES = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " " };
const clean = (text) => String(text || "")
  .replace(/&#x([0-9a-f]+);/gi, (m, hex) => String.fromCodePoint(parseInt(hex, 16)))
  .replace(/&#(\d+);/g, (m, dec) => String.fromCodePoint(Number(dec)))
  .replace(/&([a-z]+);/gi, (m, name) => ENTITIES[name.toLowerCase()] ?? m)
  .replace(/\s+/g, " ")
  .trim();
const simplify = (text) => clean(text).toLowerCase().normalize("NFD").replace(/\p{M}/gu, "");

// --- Lists ------------------------------------------------------------------

// The cards of a page, by shelf: [{ shelf, cards }]
function readShelves(html) {
  return html.split(/<h2[^>]*>/).slice(1).map((part) => {
    const shelf = clean(part.split("</h2>")[0].replace(/<[^>]+>/g, ""));
    const cards = [];
    const ids = []; // of every card, even without a name: to leave them out
    for (const [card, href] of part.matchAll(/<a data-card-link="true"[^>]*href="([^"]+)"[\s\S]*?<\/a>/g)) {
      const path = href.replace(/^\/|\/$/g, "");
      ids.push(`${ID}${/\.html$/.test(path) ? "f" : "p"}:${path}`);
      if (NOT_PROGRAMME.test(href) || PODCAST.test(card)) continue;
      const title = clean((/<span>([^<]+)<\/span>/.exec(card) || [])[1]);
      const poster = (/https:\/\/medias\.france\.tv\/[^"\s]+?\/400x0\/[^"\s]+/.exec(card)
        || /https:\/\/medias\.france\.tv\/[^"\s]+/.exec(card) || [""])[0].replace(/&amp;/g, "&");
      if (!title) continue;
      if (/\.html$/.test(path)) {
        // Films only: the episodes of the shelves are in their programmes
        if (!FILMS.test(shelf)) continue;
        cards.push({ id: `${ID}f:${path}`, title, poster, series: false });
      } else {
        cards.push({ id: `${ID}p:${path}`, title, poster, series: true });
      }
    }
    return { shelf, cards, ids };
  });
}

const pageCache = new Map(); // address -> promise of its shelves, for a while
function shelvesOf(url) {
  const kept = pageCache.get(url);
  if (kept && Date.now() - kept.at < 10 * 60 * 1000) return kept.shelves;
  const shelves = getText(url).then(readShelves);
  shelves.catch(() => pageCache.delete(url));
  pageCache.set(url, { at: Date.now(), shelves });
  return shelves;
}

const agePage = (age) => (AGES[age] ? `${SITE}/enfants/${AGES[age]}/` : `${SITE}/enfants/`);

// The programmes (`series`) or the films for an age, or all those matching
// `query`. All in one page: the site has a few hundred.
async function fetchTitles({ series, age, query } = {}, page = 1) {
  if (page > 1) return { cards: [], hasMore: false };
  const pages = query || !AGES[age] ? [undefined, ...Object.keys(AGES)] : [age];
  const all = (await Promise.all(pages.map((one) => shelvesOf(agePage(one))))).flat();
  // Its Podcasts shelf is on the main page only
  const main = pages.includes(undefined) ? [] : await shelvesOf(agePage(undefined));
  const seen = new Set();
  const cards = [];
  const words = query ? simplify(query) : "";
  // A podcast or a tutorial is left out even when another shelf has it too
  const leftOut = new Set([...all, ...main].filter(({ shelf }) => LEFT_OUT.test(shelf)).flatMap(({ ids }) => ids));
  for (const { shelf, cards: found } of all) {
    if (LEFT_OUT.test(shelf)) continue;
    for (const card of found) {
      if (seen.has(card.id) || leftOut.has(card.id)) continue;
      if (query ? !simplify(card.title).includes(words) : card.series !== Boolean(series)) continue;
      seen.add(card.id);
      cards.push(card);
    }
  }
  return { cards, hasMore: false };
}

// --- Seasons and episodes ---------------------------------------------------

// Every season of a programme, as cards in order; a programme without seasons
// is its own only one
async function fetchSeasons(card) {
  const path = pathOf(wholeId(card.id));
  const name = card.title.replace(/\s*-\s*saison\s+\d+.*$/i, "");
  const html = await getText(`${SITE}/${path}/`);
  const escaped = path.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  const found = new Map();
  for (const [, part, number] of html.matchAll(new RegExp(`href="/${escaped}/([a-z0-9-]*saison-(\\d+))/?"`, "g"))) {
    if (!found.has(Number(number))) found.set(Number(number), part);
  }
  if (!found.size) return [{ id: `${ID}s:${path}`, title: name, poster: card.poster, series: true }];
  return [...found.entries()].sort((a, b) => a[0] - b[0]).map(([number, part]) => ({
    id: `${ID}s:${path}/${part}`,
    title: `${name} - Saison ${number}`,
    poster: card.poster,
    series: true,
  }));
}

// The season after `card`, or null
function seasonAfter(card, seasons) {
  const i = seasons.findIndex(({ id }) => id === card.id);
  return i >= 0 ? seasons[i + 1] || null : null;
}

// The player API, as iOS: it then gives HLS. Errors come with a message.
async function playerVideo(siId) {
  const query = new URLSearchParams({
    country_code: "FR", device_type: "mobile", os: "ios", browser: "safari", browser_version: "16",
    player_version: "1", domain: "www.france.tv", diffusion_mode: "tunnel_first",
  });
  const { text } = await get(`${PLAYER_API}/${siId}?${query}`);
  let data;
  try {
    data = JSON.parse(text);
  } catch {
    throw new Error("Réponse illisible du lecteur");
  }
  const video = data && data.video;
  if (!video || !video.url) throw new Error((data && data.message) || "Vidéo indisponible");
  if (video.drm) throw new Error("Vidéo protégée");
  return video;
}

// Whether it can be played now: replays go away, and some are not out yet
const playable = (siId) => playerVideo(siId).then(() => true, () => false);

// At most `limit` at a time
async function eachLimited(items, limit, work) {
  const results = new Array(items.length);
  let next = 0;
  const run = async () => {
    while (next < items.length) {
      const i = next++;
      results[i] = await work(items[i], i);
    }
  };
  await Promise.all(Array.from({ length: Math.min(limit, items.length) }, run));
  return results;
}

// The list of a season (or of a programme without seasons) in the Yatta API
async function listEpisodes(id) {
  const slug = pathOf(id).replace(/\//g, "_");
  const items = [];
  for (let page = 0; page < 6; page++) {
    const query = `filter=only-visible,with-no-vod,only-replay&sort=episode:asc&size=100&page=${page}`;
    const { status, text } = await get(`${YATTA}/${encodeURIComponent(slug)}/contents/?${query}`);
    if (status !== 200) break;
    const data = JSON.parse(text);
    items.push(...(data.result || []));
    if (!data.cursor || data.cursor.next == null) break;
  }
  const episodes = [];
  for (const item of items) {
    const media = (item.content_has_medias || []).map((m) => m.media).find((m) => m && m.si_id);
    if (!media || episodes.some((e) => e.siId === media.si_id)) continue;
    episodes.push({ number: Number(item.episode) || 0, title: clean(item.title), siId: media.si_id });
  }
  // Without numbers, or with the same ones (several seasons), they go in order
  const numbers = episodes.map((e) => e.number);
  if (numbers.some((n) => !n) || new Set(numbers).size !== numbers.length) {
    episodes.forEach((e, i) => { e.number = i + 1; });
  }
  return episodes.sort((a, b) => a.number - b.number);
}

// By version, as index.html wants them: one, in French. With `check`, only
// those that can be played now.
const checked = new Map(); // season id -> { at, versions }, for a while
async function fetchEpisodes(id, { check = true } = {}) {
  const kept = check && checked.get(id);
  if (kept && Date.now() - kept.at < 10 * 60 * 1000) return kept.versions;
  const episodes = await listEpisodes(id);
  const usable = check ? (await eachLimited(episodes, 20, (e) => playable(e.siId))).map((ok, i) => ok && episodes[i]).filter(Boolean) : episodes;
  const versions = usable.length ? [{ version: "vf", episodes: usable.map(({ number, title, siId }) => ({ number, title, siId })) }] : [];
  if (check) checked.set(id, { at: Date.now(), versions });
  return versions;
}

// --- Details ----------------------------------------------------------------

async function fetchDetails(card) {
  const path = pathOf(isFilmId(card.id) ? card.id : wholeId(card.id));
  const html = await getText(`${SITE}/${path}${isFilmId(card.id) ? "" : "/"}`);
  const description = clean((/<meta name="description" content="([^"]*)"/.exec(html) || [])[1]);
  return { description, year: "", length: "", minimumAge: "", genres: "", director: "", cast: "" };
}

// --- Playing ----------------------------------------------------------------

// The video id of a film's page
async function filmVideoId(path) {
  const html = (await getText(`${SITE}/${path}`)).replace(/\\"/g, '"');
  const m = /"options":\{"id":"([a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12})"/.exec(html)
    || /"id":"([a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12})"/.exec(html);
  if (!m) throw new Error("No video on the page");
  return m[1];
}

// What relay.js's openVideo takes for `film` ({ id, episode }): the
// signed HLS address. Errors have the `reason` that the video window shows.
async function findVideo(film) {
  const fail = (reason, message) => Object.assign(new Error(message), { reason });
  let siId;
  try {
    if (isFilmId(film.id)) {
      siId = await filmVideoId(pathOf(film.id));
    } else {
      const [versions] = await fetchEpisodes(film.id, { check: false }).then((v) => (v.length ? v : [{ episodes: [] }]));
      const episode = versions.episodes.find(({ number }) => number === Number(film.episode));
      if (!episode) throw fail("videoGone", `No episode ${film.episode} in ${film.id}`);
      siId = episode.siId;
    }
  } catch (err) {
    throw err.reason ? err : fail("serverDown", err.message);
  }
  let video;
  try {
    video = await playerVideo(siId);
  } catch (err) {
    throw fail("videoGone", err.message);
  }
  let master = video.url;
  const token = video.token && video.token.akamai;
  if (token) {
    const { status, text } = await get(`${token}&url=${encodeURIComponent(video.url)}`);
    if (status === 200) master = JSON.parse(text).url || master;
  }
  // French: the other tracks are audio description ("qad")
  return { player: "okoo", master, referer: `${SITE}/`, signature: [], audio: "french", isAnime: false, decrypt: true };
}

module.exports = {
  AGES: Object.keys(AGES), isOkoo, isWhole, wholeId,
  fetchTitles, fetchSeasons, seasonAfter, fetchEpisodes, fetchDetails, findVideo,
};
