// The titles of the Children side. They are made up, until this side has a site:
// nothing here can be played. The Android TV app has the same ones, in Examples.kt.
"use strict";

const PREFIX = "ex:";
const PER_PAGE = 18;
const GENRES = ["adventure", "comedy", "fantasy", "scienceFiction"];
const GENRE_NAMES = { adventure: "Aventure", comedy: "Comédie", fantasy: "Fantastique", scienceFiction: "Science-fiction" };

// By picture (those of the profiles): a film, a series and its number of seasons
const EXAMPLES = [
  ["fox", "Filou et la forêt de verre", "Filou le renardeau", 3],
  ["panda", "Bao cherche la lune", "Bao et compagnie", 2],
  ["robot", "Boulon, robot presque parfait", "Boulon répare tout", 2],
  ["astronaut", "Mila sur la planète molle", "Mila des étoiles", 3],
  ["cat", "Moustache prend le large", "Moustache mène l'enquête", 1],
  ["ninja", "Le Petit Ninja étourdi", "L'École des petits ninjas", 2],
  ["alien", "Zoup a raté son bus", "Zoup, voisin de l'espace", 1],
  ["ghost", "Le Fantôme qui avait peur du noir", "Bouh et ses amis", 2],
  ["monster", "Gribouille sous le lit", "Gribouille et les monstres polis", 1],
  ["unicorn", "Perle et l'arc-en-ciel perdu", "Les Galops de Perle", 2],
  ["dinosaur", "Dino Dodo se réveille", "Dino Dodo", 3],
  ["shark", "Croquette, requin végétarien", "Croquette au fond de l'eau", 1],
  ["owl", "La Nuit blanche de madame Hulotte", "Hulotte raconte", 2],
  ["penguin", "Glaçon part au soleil", "Glaçon et la banquise", 1],
  ["lion", "Le Lion qui chuchotait", "La Savane de Léo Miel", 2],
  ["pirate", "Capitaine Biscotte", "Les Pirates du bac à sable", 3],
  ["wizard", "Abracadabric et le chapeau trop grand", "Abracadabric", 1],
  ["popcorn", "Pop s'envole", "Pop fait son cinéma", 1],
  ["frog", "Rainette et le nénuphar volant", "La Mare aux secrets", 2],
  ["octopus", "Huit bras pour un gâteau", "Tentaculine en cuisine", 1],
];

const isExample = (id) => /^ex:[a-z]+(\/\d+)?$/.test(id) && EXAMPLES.some(([icon]) => icon === iconOf(id));
const iconOf = (id) => id.slice(PREFIX.length).split("/")[0];
const posterOf = (id) => `icons/${iconOf(id)}.svg`;
const indexOf = (id) => EXAMPLES.findIndex(([icon]) => icon === iconOf(id));
const genresOf = (index) => [GENRES[index % 4], GENRES[(index + 1 + (index % 3)) % 4]].filter((genre, i, all) => all.indexOf(genre) === i);

const makeFilm = ([icon, title]) => ({ id: PREFIX + icon, title, poster: posterOf(PREFIX + icon), series: false });
const makeSeason = ([icon, , title], number) => {
  const id = `${PREFIX}${icon}/${number}`;
  return { id, title: `${title} - Saison ${number}`, poster: posterOf(id), series: true };
};
const FILMS = EXAMPLES.map(makeFilm);
// As the lists of the other sides: one entry for each season, the last one first
const SEASONS = [3, 2, 1].flatMap((number) => EXAMPLES.filter(([, , , count]) => count >= number).map((example) => makeSeason(example, number)));

// Always the same ones, but not in the same order
const ORDERS = { newest: 1, topRated: 7, mostWatched: 11 };
const simplify = (text) => text.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase();

// A page of a list, as { cards, hasMore }: of films or series, or what a search finds
function fetchTitles({ series, order = "newest", genre, query }, page) {
  const all = query ? [...FILMS, ...SEASONS].filter(({ title }) => simplify(title).includes(simplify(query))) : series ? SEASONS : FILMS;
  const found = all.map((card, i) => [card, (i * ORDERS[order]) % 37])
    .filter(([{ id }]) => !genre || genresOf(indexOf(id)).includes(genre))
    .sort((a, b) => a[1] - b[1])
    .map(([card]) => ({ ...card }));
  return { cards: found.slice((page - 1) * PER_PAGE, page * PER_PAGE), hasMore: found.length > page * PER_PAGE };
}

function fetchSeasons({ id }) {
  const example = EXAMPLES[indexOf(id)];
  return Array.from({ length: example[3] }, (_, i) => makeSeason(example, i + 1));
}

// By version, as those of the other sides
function fetchEpisodes(id) {
  const names = ["Le Grand Départ", "La Cabane secrète", "Un ami de plus", "Le Goûter mystère", "Tempête en vue", "La Course folle", "Le Trésor", "La Fête"];
  const shift = Number(id.split("/")[1]) + indexOf(id);
  return [{ version: "vf", episodes: names.map((_, i) => ({ number: i + 1, title: names[(i + shift) % names.length] })) }];
}

function fetchDetails({ id }) {
  const index = indexOf(id);
  return {
    description: "Exemple : ce dessin animé n'existe pas. Il montre à quoi ressemble ce côté de l'application.",
    year: String(2016 + (index % 10)),
    length: id.includes("/") ? "" : `1h ${10 + index}min`,
    minimumAge: ["3", "6"][index % 2],
    genres: genresOf(index).map((genre) => GENRE_NAMES[genre]).join(", "),
    director: "",
    cast: "",
  };
}

module.exports = { GENRES, isExample, posterOf, fetchTitles, fetchSeasons, fetchEpisodes, fetchDetails };
