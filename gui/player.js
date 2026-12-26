// The window of a video: see main.js for the film it gets.
"use strict";
const $ = (id) => document.getElementById(id);
const video = $("video");
const seek = $("seek");

const SKIP = 10; // seconds
const START_TIMEOUT = 15000; // ms to show a picture before trying another player
const LAST_START_TIMEOUT = 30000; // nothing else to try, so wait longer
const WORKED = 30000; // ms, long enough to trust a player again after an error
const SAVE_EVERY = 10; // seconds
const NAMES = { vidzy: "Vidzy", uqload: "Uqload" };

let film; // { title, language, order, from, isTv, isFavorite … }
let source = null; // the video being played, and its player
let left = []; // the players to try after it
let position = 0; // the last one known, to start again from there
let isReady = false; // whether the video is where it was asked to be
let isStarted = false; // whether a picture was ever shown
let startedAt = 0; // when this source showed its first one, or 0
let startTimer;
let sound = 0;
let subtitle = -1;

function t(key, values = {}) {
  const text = MESSAGES[film.language][key] || MESSAGES.en[key] || key;
  return text.replace(/\{(\w+)\}/g, (match, name) => (name in values ? String(values[name]) : match));
}

function format(seconds) {
  const two = (n) => String(Math.floor(n)).padStart(2, "0");
  return `${Math.floor(seconds / 3600)}:${two((seconds / 60) % 60)}:${two(seconds % 60)}`;
}

function show(text, canRetry = false) {
  $("text").textContent = text;
  $("retry").hidden = !canRetry;
  if (canRetry) $("retry").focus();
}

// --- Finding the video -------------------------------------------------------
// Play with the first of `players` that has the video, from `position`
async function open(players) {
  source = null;
  startedAt = 0;
  isReady = false;
  clearTimeout(startTimer);
  video.removeAttribute("src");
  video.load();
  const found = await window.app.open(players);
  if (!found) return;
  if (found.error) {
    fail(found.error);
    return;
  }
  source = found;
  left = players.slice(players.indexOf(found.player) + 1);
  showSource();
  load();
}

function load() {
  const { sounds, url } = source;
  isReady = false;
  video.src = sounds.length ? sounds[sound].url : url;
  video.play().catch(() => {}); // told by the "error" event
  // A server can also keep the player waiting without any error
  clearTimeout(startTimer);
  startTimer = setTimeout(giveUp, left.length ? START_TIMEOUT : LAST_START_TIMEOUT);
}

function giveUp() {
  if (!source) return;
  const { player } = source;
  // Links expire, after 4 hours on Vidzy: get another one from the same player
  if (startedAt && Date.now() - startedAt > WORKED) {
    show(t("loading"));
    open([player, ...left]);
  } else if (left.length) {
    show(t("tryingPlayer", { failed: NAMES[player], next: NAMES[left[0]] }));
    open(left);
  } else {
    fail("noSource");
  }
}

function fail(reason) {
  clearTimeout(startTimer);
  source = null;
  video.removeAttribute("src");
  video.load();
  show(t(reason), true);
  window.app.tell("failed", { reason });
  wake();
}

$("retry").addEventListener("click", () => {
  show(t("loading"));
  open(film.order);
});

// --- Playing -----------------------------------------------------------------
let saved = null; // the last position told
function savePosition() {
  if (!isReady || !video.duration) return;
  saved = position;
  window.app.tell("position", { position, length: video.duration });
}

const canSeek = () => Boolean(source && video.duration);
function goTo(seconds) {
  if (!canSeek()) return;
  position = Math.min(Math.max(0, seconds), video.duration - 1); // also if it needs a new link to get there
  video.currentTime = position;
}
const jump = (seconds) => {
  goTo(video.currentTime + seconds);
  wake();
};
const togglePlay = () => {
  if (!source) return;
  if (video.paused) video.play().catch(() => {});
  else video.pause();
};
const toggleMute = () => { video.muted = !video.muted; };
const toggleFull = () => window.app.window("fullscreen");

function showTime(seconds = video.currentTime) {
  $("time").textContent = `${format(seconds)} / ${format(video.duration || 0)}`;
}

let isSeeking = false; // with the bar
seek.addEventListener("input", () => {
  isSeeking = true;
  showTime(Number(seek.value));
  wake();
});
seek.addEventListener("change", () => {
  isSeeking = false;
  goTo(Number(seek.value));
  seek.blur(); // the keys are for the video
});

video.addEventListener("loadedmetadata", () => {
  if (position) video.currentTime = position;
});
video.addEventListener("durationchange", () => {
  if (Number.isFinite(video.duration)) seek.max = Math.floor(video.duration);
});
video.addEventListener("playing", () => {
  if (!source || video.seeking) return;
  clearTimeout(startTimer);
  show("");
  isReady = true;
  if (!startedAt) startedAt = Date.now();
  if (isStarted) return;
  isStarted = true;
  window.app.tell("started", { player: source.player });
});
video.addEventListener("timeupdate", () => {
  if (!isReady || video.seeking) return;
  position = video.currentTime;
  if (saved === null) saved = position;
  if (Math.abs(position - saved) >= SAVE_EVERY) savePosition();
  if (isSeeking) return;
  seek.value = Math.floor(position);
  showTime();
});
video.addEventListener("waiting", () => { if (source) show(t("loading")); });
video.addEventListener("seeked", () => { if (isReady && video.paused) show(""); });
video.addEventListener("error", () => {
  if (source) giveUp();
});
video.addEventListener("ended", () => {
  position = video.duration;
  savePosition();
  window.app.tell("finished");
  window.app.window("close");
});
window.addEventListener("pagehide", savePosition);

// --- Controls ----------------------------------------------------------------
video.addEventListener("play", () => { $("play").textContent = "❚❚"; });
video.addEventListener("pause", () => {
  $("play").textContent = "▶";
  savePosition();
  wake();
});
video.addEventListener("volumechange", () => {
  $("mute").classList.toggle("off", video.muted || !video.volume);
  $("volume").value = video.muted ? 0 : video.volume;
});
$("volume").addEventListener("input", () => {
  video.volume = Number($("volume").value);
  video.muted = false;
});
$("volume").addEventListener("change", () => $("volume").blur());
video.addEventListener("click", togglePlay);
video.addEventListener("dblclick", toggleFull);
$("play").addEventListener("click", togglePlay);
$("back").addEventListener("click", () => jump(-SKIP));
$("forward").addEventListener("click", () => jump(SKIP));
$("mute").addEventListener("click", toggleMute);
$("full").addEventListener("click", toggleFull);
$("favorite").addEventListener("click", () => window.app.tell("favorite"));

function showFavorite(isFavorite) {
  const label = t(isFavorite ? "removeFavorite" : "addFavorite");
  $("favorite").textContent = isFavorite ? "★" : "☆";
  $("favorite").classList.toggle("active", isFavorite);
  $("favorite").setAttribute("aria-pressed", String(isFavorite));
  $("favorite").title = label;
  $("favorite").setAttribute("aria-label", label);
}

// The controls hide while the video plays
let idleTimer;
function wake() {
  document.body.classList.remove("idle");
  clearTimeout(idleTimer);
  idleTimer = setTimeout(() => {
    if (video.paused || !source || isSeeking) return;
    document.activeElement.blur();
    document.body.classList.add("idle");
  }, 3000);
}
document.addEventListener("mousemove", wake);
document.addEventListener("focusin", wake);

// Up and down reach the controls and leave them, for a remote; left and right
// then move between them. Otherwise, they skip through the video.
const focusable = () => [...document.querySelectorAll(".row button, .row select, #volume")].filter((el) => !el.hidden);
function moveFocus(step) {
  const list = focusable();
  const at = list.indexOf(document.activeElement);
  list[Math.min(Math.max(0, at + step), list.length - 1)].focus();
}

document.addEventListener("keydown", (e) => {
  if (e.metaKey || e.ctrlKey) return;
  const { activeElement: el } = document;
  const inControls = focusable().includes(el);
  const actions = {
    " ": () => { if (el.tagName === "BUTTON") el.click(); else togglePlay(); },
    Enter: () => {
      if (e.altKey) toggleFull();
      else if (el.tagName === "BUTTON") el.click();
      else if (el.tagName === "SELECT") el.showPicker();
      else togglePlay();
    },
    ArrowLeft: () => (inControls ? moveFocus(-1) : jump(-SKIP)),
    ArrowRight: () => (inControls ? moveFocus(1) : jump(SKIP)),
    ArrowUp: () => { if (inControls) el.blur(); else $("play").focus(); },
    ArrowDown: () => { if (inControls) el.blur(); else $("play").focus(); },
    f: toggleFull,
    F11: toggleFull,
    m: toggleMute,
    Escape: goBack,
    Backspace: goBack,
    BrowserBack: goBack,
    GoBack: goBack,
  };
  const action = actions[e.key.length === 1 ? e.key.toLowerCase() : e.key];
  if (!action || e.target === $("retry") && e.key === "Enter") return;
  e.preventDefault();
  if (e.repeat && !e.key.startsWith("Arrow")) return;
  action();
  wake();
});

// Out of the controls, then of the video in TV mode or of full screen otherwise
function goBack() {
  if (focusable().includes(document.activeElement)) document.activeElement.blur();
  else window.app.window(film.isTv ? "close" : "leave-fullscreen");
}

// --- Sound and subtitles -----------------------------------------------------
// The names, with a number when several are the same
function numbered(tracks) {
  const seen = {};
  return tracks.map(({ name }) => {
    seen[name] = (seen[name] || 0) + 1;
    return seen[name] === 1 ? name : `${name} (${seen[name]})`;
  });
}

function fill(select, names, chosen) {
  select.textContent = "";
  for (const [value, name] of names) select.add(new Option(name, value, value === chosen, value === chosen));
  select.hidden = names.length < 2;
}

function showSubtitle() {
  [...video.textTracks].forEach((track, i) => { track.mode = i === subtitle ? "showing" : "disabled"; });
}

// What this source has. The choices made with the one before are kept if it has them too.
function showSource() {
  const { player, quality, sounds, subtitles } = source;
  const chosen = (select) => select.selectedOptions[0] && select.selectedOptions[0].text;
  const [soundName, subtitleName] = [chosen($("sound")), chosen($("subtitles"))];
  const [soundNames, subtitleNames] = [numbered(sounds), numbered(subtitles)];
  const first = Math.max(0, sounds.findIndex(({ isFirst }) => isFirst));
  sound = soundNames.includes(soundName) ? soundNames.indexOf(soundName) : first;
  subtitle = subtitleNames.indexOf(subtitleName);
  fill($("sound"), soundNames.map((name, i) => [i, name]), sound);
  fill($("subtitles"), [[-1, t("noSubtitles")], ...subtitleNames.map((name, i) => [i, name])], subtitle);
  for (const track of video.querySelectorAll("track")) track.remove();
  subtitles.forEach(({ language, url }, i) => {
    const track = document.createElement("track");
    Object.assign(track, { kind: "subtitles", label: subtitleNames[i], srclang: language || "", src: url });
    video.append(track);
  });
  showSubtitle();
  $("details").textContent = [NAMES[player], quality].filter(Boolean).join(" · ");
}

$("sound").addEventListener("change", () => {
  sound = Number($("sound").value);
  $("sound").blur();
  if (!source) return;
  show(t("loading"));
  load();
});
$("subtitles").addEventListener("change", () => {
  subtitle = Number($("subtitles").value);
  $("subtitles").blur();
  showSubtitle();
});

// --- Start -------------------------------------------------------------------
(async () => {
  film = await window.app.film();
  position = film.from;
  document.documentElement.lang = film.language;
  document.documentElement.classList.toggle("tv", film.isTv);
  document.title = film.title;
  $("name").textContent = film.title;
  for (const el of document.querySelectorAll("[data-i18n]")) el.textContent = t(el.dataset.i18n);
  for (const el of document.querySelectorAll("[data-i18n-label]")) {
    el.title = t(el.dataset.i18nLabel);
    el.setAttribute("aria-label", el.title);
  }
  showFavorite(film.isFavorite);
  window.app.onFavorite(showFavorite);
  showTime(position);
  show(t("loading"));
  wake();
  open(film.order);
})();
