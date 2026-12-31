// Anime-Sama, the other source of anime. Its catalogue has whole anime, and the
// page of each one its seasons. Their ids are the addresses of their pages:
// "as:frieren" for an anime, and "as:frieren/saison1" for one of its seasons.
// `read` is always given: it resolves to the text of an address.
"use strict";

const ORIGIN = "https://anime-sama.tv/";
const LINK = `${ORIGIN}api/lien.php?`;
const ID = "as:";
// Those of its players that can be played, in the default order
const PLAYERS = ["vidmoly", "voe", "uqload"];
const VERSIONS = ["vf", "vostfr"];
const ORDERS = { newest: "ajout", topRated: "note" };

const isOfAnimeSama = (id) => id.startsWith(ID);
const isWhole = (id) => isOfAnimeSama(id) && !id.includes("/");
const wholeId = (id) => (isOfAnimeSama(id) ? id.split("/")[0] : id);
const isValidId = (id) => /^as:[a-z0-9][a-z0-9-]*(\/[a-z0-9][a-z0-9_-]*)?$/.test(id);
const pageOf = (id) => `${ORIGIN}catalogue/${wholeId(id).slice(ID.length)}/`;

const ENTITIES = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " " };
function clean(text) {
  return text.replace(/&(?:#(\d+)|#x([\da-f]+)|(\w+));/gi, (match, decimal, hexadecimal, name) => {
    if (name) return ENTITIES[name] ?? match;
    const code = decimal ? Number(decimal) : parseInt(hexadecimal, 16);
    return code <= 0x10ffff ? String.fromCodePoint(code) : match;
  }).replace(/\s+/g, " ").trim();
}

const addressIn = (match) => (match && /^https:\/\//.test(match[1]) ? match[1] : "");

// --- Its catalogue -----------------------------------------------------------
// `choice` has the genre by its name there, and the order or a query
async function fetchTitles({ order, genre, query }, page, read) {
  const address = new URL("catalogue/", ORIGIN);
  address.searchParams.set("type[]", "Anime");
  if (order) address.searchParams.set("tri", ORDERS[order]);
  if (genre) address.searchParams.set("genre[]", genre);
  if (query) address.searchParams.set("search", query);
  if (page > 1) address.searchParams.set("page", page);
  const html = await read(address.href);
  const cards = new Map();
  for (const [, name, title, image] of html.matchAll(/data-url="\/catalogue\/([a-z0-9][a-z0-9-]*)\/" data-cat="oeuvre" data-nom="([^"]*)" data-img="([^"]*)"/g)) {
    const id = ID + name;
    if (!cards.has(id)) cards.set(id, { id, title: clean(title), poster: image.startsWith("https://") ? image : "", series: true });
  }
  return { cards: [...cards.values()], hasMore: [...html.matchAll(/[?&;]page=(\d+)/g)].some((m) => Number(m[1]) > page) };
}

// --- The page of an anime ----------------------------------------------------
// Its lines. New anime have the seasons 2 to 10 of a model in a comment over
// several lines, which starts at the beginning of one: not in the middle, where
// "image" and a star can follow a slash.
function linesWithoutComments(html) {
  const lines = [];
  let end = null; // of the comment it is in
  for (const line of html.split("\n")) {
    if (end) {
      if (line.includes(end)) end = null;
      continue;
    }
    const rest = line.replace(/\/\*.*?\*\/|<!--.*?-->|^\s*\/\/.*/g, "");
    const start = rest.trimStart();
    end = start.startsWith("/*") ? "*/" : start.startsWith("<!--") ? "-->" : null;
    if (!end) lines.push(rest);
  }
  return lines;
}

// The lists only have a wide image
const posterIn = (html) => addressIn(/<div class="oe-affiche">\s*<img src="([^"]+)"/.exec(html))
  || addressIn(/<meta property="og:image" content="([^"]+)"/.exec(html));

// Those shown on the page, in its order. `part` is what follows the name of the
// anime in the title.
async function fetchSeasons(card, read) {
  const html = await read(pageOf(card.id));
  const name = clean((/<h1[^>]*>([^<]*)<\/h1>/.exec(html) || [])[1] || "") || card.title;
  const poster = posterIn(html);
  const seasons = [];
  for (const line of linesWithoutComments(html)) {
    const found = /^\s*panneauAnime\("([^"]+)",\s*"([a-z0-9][a-z0-9_-]*)\/[a-z0-9]+"\)/.exec(line);
    if (!found) continue;
    const id = `${wholeId(card.id)}/${found[2]}`;
    if (seasons.some((season) => season.id === id)) continue;
    const label = clean(found[1]);
    const part = label.replace(/\s*\[[^\]]*\]$/, "") || label; // "Saga 2 Alabasta [Episode 62 à 143]"
    seasons.push({ id, title: `${name} - ${part}`, poster, series: true, part });
  }
  return seasons;
}

// A season can be in several parts, one after the other. The others, such as the
// films, have nothing next.
const seasonNumber = ({ id }) => Number((/\/saison(\d+)(?:-\d+)?$/.exec(id) || [])[1] || 0);
function seasonAfter(card, all) {
  const seasons = all.filter(seasonNumber);
  const index = seasons.findIndex(({ id }) => id === card.id);
  const next = index < 0 ? null : seasons[index + 1];
  return next && [0, 1].includes(seasonNumber(next) - seasonNumber(card)) ? next : null;
}

// As the details of the titles of the other sites
async function fetchDetails(card, read) {
  const html = await read(pageOf(card.id));
  const [, synopsis = ""] = /<p id="synopsisText"[^>]*>(.*?)<\/p>/s.exec(html) || [];
  const [, genres = ""] = /<div class="oe-genres">(.*?)<\/div>/s.exec(html) || [];
  const [, year = ""] = /<p class="oe-meta">\s*(\d{4})/.exec(html) || [];
  return {
    description: clean(synopsis.replace(/<[^>]*>/g, " ")),
    year,
    genres: [...genres.matchAll(/>([^<>]+)</g)].map((m) => clean(m[1])).filter(Boolean).join(", "),
    poster: posterIn(html),
  };
}

// --- The page of a season ----------------------------------------------------
// What a script of the page gives to a variable, or null
function scriptValue(html, name) {
  const found = new RegExp(`var ${name}\\s*=\\s*`).exec(html);
  if (!found) return null;
  const start = found.index + found[0].length;
  let depth = 0;
  for (const token of html.slice(start).matchAll(/"(?:[^"\\]|\\.)*"|[[\]{}]/g)) {
    if (/^[[{]/.test(token[0])) depth++;
    else if (/^[\]}]/.test(token[0])) depth--;
    if (depth > 0) continue;
    try {
      return JSON.parse(html.slice(start, start + token.index + token[0].length));
    } catch {
      return null;
    }
  }
  return null;
}

// What the site calls each of the `count` episodes: a season can go on from the
// numbers of the one before, and special ones have names. Its page writes them
// with creerListe(62, 143), newSP("12.5") and finirListe(1), which goes on to the
// last one.
function readLabels(html, count) {
  let labels = [];
  let named = 0;
  const add = (first, last) => {
    for (let number = first; number <= last; number++) labels.push(String(number));
  };
  for (const [, name, list] of linesWithoutComments(html).join("\n").matchAll(/\b(resetListe|creerListe|newSPF?|finirListe)\(\s*([^)]*?)\s*\)/g)) {
    const values = list.split(",").map((value) => value.trim().replace(/^["']+|["']+$/g, ""));
    const [first, last] = values.map((value) => (/^\d+$/.test(value) ? Number(value) : NaN));
    if (name === "resetListe") {
      labels = [];
      named = 0;
    } else if (name === "creerListe") {
      if (last - first < count) add(first, last);
    } else if (name === "finirListe") {
      if (first >= 0) add(first, count - named);
    } else {
      labels.push(clean(values[0]));
      named++;
    }
  }
  return labels;
}

// Each player has a list of the episodes, eps1, eps2…: with "lien:" and a number,
// whose player is in another list, or directly the address.
function readEpisodes(html) {
  const links = scriptValue(html, "epsMeta") || {}; // number: [host, 1 if deleted]
  const hosts = scriptValue(html, "lecteursInfos") || {}; // host: { nom, mort }
  const token = encodeURIComponent(scriptValue(html, "epsJeton") || "");
  const playerOf = (host) => {
    const parts = host.split(".");
    const name = parts.map((part, i) => parts.slice(i).join(".")).find((end) => Object.hasOwn(hosts, end));
    const player = name && String(hosts[name].nom).toLowerCase();
    return PLAYERS.includes(player) && !hosts[name].mort ? player : null;
  };
  const found = new Map(); // by number: { player: address }
  let count = 0;
  for (const [, text] of html.matchAll(/var eps\d+\s*=\s*(\[[^\]]*\])/g)) {
    let list;
    try {
      list = JSON.parse(text.replace(/,\s*\]$/, "]"));
    } catch {
      continue;
    }
    count = Math.max(count, list.length);
    list.forEach((address, i) => {
      const number = (/^lien:(\d+)$/.exec(address) || [])[1];
      const [host, isDeleted] = number ? links[number] || [] : [URL.canParse(address) && new URL(address).hostname];
      const player = host && !isDeleted && playerOf(host);
      if (!player) return;
      if (!found.has(i + 1)) found.set(i + 1, {});
      found.get(i + 1)[player] ||= number ? `${LINK}j=${token}&l=${number}` : address;
    });
  }
  const labels = readLabels(html, count);
  return [...found].sort(([a], [b]) => a - b).map(([number, embeds]) => {
    const label = labels[number - 1];
    return { number, title: "", embeds, ...(label && label !== String(number) && { label }) };
  });
}

// [{ version, episodes: [{ number, title, label, embeds }] }]. Each version has a
// page, which says which others there are.
async function fetchEpisodes(id, read) {
  const page = (version) => read(`${ORIGIN}catalogue/${id.slice(ID.length)}/${version}/`);
  let first = "vostfr";
  let html;
  try {
    html = await page(first);
  } catch {
    first = "vf"; // a few only have it
    html = await page(first);
  }
  const others = first === "vf" ? [] : scriptValue(html, "languesDispo") || [];
  const versions = await Promise.all(VERSIONS.map(async (version) => ({
    version,
    episodes: version === first ? readEpisodes(html) : others.includes(version) ? readEpisodes(await page(version)) : [],
  })));
  return versions.filter(({ episodes }) => episodes.length);
}

// The page of a player: the site only gives its address when asked for it
async function embedPage(embed, read) {
  if (!embed.startsWith(LINK)) return embed;
  const { u: address, erreur: error } = JSON.parse(await read(embed));
  if (!/^https:\/\//.test(address || "")) throw new Error(`No address from Anime-Sama: ${error}`);
  return address;
}

module.exports = {
  ORIGIN, PLAYERS, isOfAnimeSama, isWhole, wholeId, isValidId,
  fetchTitles, fetchSeasons, seasonAfter, fetchDetails, fetchEpisodes, embedPage,
};
