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
const NEXT_AFTER = 10; // seconds to cancel the next episode
const NEXT_TIMEOUT = 15000; // ms to find it
const NAMES = { okoo: "Okoo", vidzy: "Vidzy", vidmoly: "Vidmoly", uqload: "Uqload", luluvid: "Luluvid", voe: "VOE", filmoon: "Filemoon" };

let film; // { title, language, order, from, isTv, isFavorite … }
let source = null; // the video being played, and its player
let left = []; // the players to try after it
let position = 0; // the last one known, to start again from there
let isReady = false; // whether the video is where it was asked to be
let isStarted = false; // whether a picture was ever shown
let startedAt = 0; // when this source showed its first one, or 0
let startTimer;
let sound = 0;
let available = []; // the players that have the video, to switch to another one
let subtitle = -1;
let hasChosenSubtitle = false; // whether the user did
let length = 0; // of the video, in seconds
// The TV that plays the video instead of this window, or null:
// { id, name, isPaused, isPlaying, at, volume, isMuted, hasPlayed, isRetry }
let tv = null;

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
  unload();
  const found = await window.app.open(players);
  if (!found) return;
  if (found.error) {
    fail(found.error);
    return;
  }
  source = found;
  available = [...new Set([...available, ...found.players])].filter((player) => film.order.includes(player));
  left = players.slice(players.indexOf(found.player) + 1);
  showSource();
  load();
}

function unload() {
  video.removeAttribute("src");
  video.load();
}

function load({ isPaused = false } = {}) {
  const { sounds, url } = source;
  isReady = false;
  if (tv?.isClosed) {
    // It closed its player at the end of the episode before: open it again for this one
    goToTv(tv.id, tv.name, { wasPaused: isPaused });
    return;
  }
  if (tv) {
    loadOnTv(isPaused);
  } else {
    video.src = sounds.length ? sounds[sound].url : url;
    if (!isPaused) video.play().catch(() => {}); // told by the "error" event
  }
  // A server can also keep the player waiting without any error
  clearTimeout(startTimer);
  startTimer = setTimeout(giveUp, left.length ? START_TIMEOUT : LAST_START_TIMEOUT);
}

function giveUp() {
  if (!source) return;
  if (tv && !tv.hasPlayed) {
    retryTv();
    return;
  }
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
  unload();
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
  if (!isReady || !length) return;
  saved = position;
  window.app.tell("position", { position, length });
}

const isPaused = () => (tv ? tv.isPaused : video.paused);
const canSeek = () => Boolean(source && length);
function goTo(seconds) {
  if (!canSeek()) return;
  position = Math.min(Math.max(0, seconds), length - 1); // also if it needs a new link to get there
  if (!tv) {
    video.currentTime = position;
    return;
  }
  tv.at = Date.now();
  window.app.controlTv("goTo", position);
  showPosition();
}
const jump = (seconds) => {
  goTo((tv ? position : video.currentTime) + seconds);
  wake();
};
const togglePlay = () => {
  if (!source) return;
  if (tv) window.app.controlTv(tv.isPaused ? "play" : "pause");
  else if (video.paused) video.play().catch(() => {});
  else video.pause();
};
const toggleMute = () => {
  if (tv) window.app.controlTv("muted", !tv.isMuted);
  else video.muted = !video.muted;
};
const toggleFull = () => window.app.window("fullscreen");

function showTime(seconds) {
  $("time").textContent = `${format(seconds)} / ${format(length)}`;
}

function setLength(seconds) {
  length = seconds;
  seek.max = Math.floor(seconds);
}

// Where the video is, on screen, and saved from time to time
function showPosition() {
  if (saved === null) saved = position;
  if (Math.abs(position - saved) >= SAVE_EVERY) savePosition();
  if (isSeeking) return;
  seek.value = Math.floor(position);
  showTime(position);
}

// The video shows, here or on the TV
function played() {
  clearTimeout(startTimer);
  show(tv ? t("onTv", { name: tv.name }) : "");
  isReady = true;
  if (!startedAt) startedAt = Date.now();
  if (isStarted) return;
  isStarted = true;
  window.app.tell("started", { player: source.player });
  if (film.from && !tv) {
    const text = t("resuming", { time: format(position) });
    show(text);
    setTimeout(() => { if ($("text").textContent === text) show(""); }, 2500);
  }
}

function finished() {
  if (!source) return; // already told
  position = length;
  savePosition();
  window.app.tell("finished");
  if (film.episode) waitForNext();
  else window.app.window("close");
}

// --- The next episode --------------------------------------------------------
let isEnding = false; // from the end of an episode until the next one, or the end
let nextTimer;

// The main window looks for it, and answers with "next"
function waitForNext() {
  isEnding = true;
  isReady = false;
  source = null; // the controls have nothing to control
  clearTimeout(startTimer);
  $("tvs").hidden = true;
  nextTimer = setTimeout(endSeries, NEXT_TIMEOUT);
}

function endSeries() {
  clearInterval(nextTimer);
  window.app.window("close");
}

window.app.onNext((title) => {
  if (!isEnding) return;
  clearTimeout(nextTimer);
  if (!title) {
    endSeries();
    return;
  }
  const end = Date.now() + NEXT_AFTER * 1000;
  const count = () => {
    const seconds = Math.ceil((end - Date.now()) / 1000);
    if (seconds > 0) $("next-time").textContent = t("nextIn", { seconds });
    else playNext();
  };
  show("");
  $("next-name").textContent = title;
  $("next").hidden = false;
  $("next-play").focus();
  nextTimer = setInterval(count, 250);
  count();
  wake();
});

function playNext() {
  clearInterval(nextTimer);
  $("next").hidden = true;
  show(t("loading"));
  window.app.tell("next"); // answered with "film"
}
$("next-play").addEventListener("click", playNext);
$("next-cancel").addEventListener("click", endSeries);

window.app.onFilm((next) => {
  film = { ...film, ...next };
  isEnding = false;
  isStarted = false;
  saved = null;
  position = film.from;
  length = 0;
  seek.max = 0;
  available = []; // another video
  showFilm();
  open(film.order);
});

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
  video.currentTime = position;
});
video.addEventListener("durationchange", () => {
  if (Number.isFinite(video.duration)) setLength(video.duration);
});
video.addEventListener("playing", () => {
  if (source && !tv && !video.seeking) played();
});
video.addEventListener("timeupdate", () => {
  if (tv || !isReady || video.seeking) return;
  position = video.currentTime;
  showPosition();
});
video.addEventListener("waiting", () => { if (source && !tv) show(t("loading")); });
video.addEventListener("seeked", () => {
  if (!source || tv || !video.paused) return;
  // Nothing says that it plays when it was asked to wait
  clearTimeout(startTimer);
  isReady = true;
  if (!isLeavingTv) show("");
  showPosition();
});
video.addEventListener("error", () => {
  if (source && !tv) giveUp();
});
video.addEventListener("ended", finished);
window.addEventListener("pagehide", savePosition);

// --- Controls ----------------------------------------------------------------
function showPlaying(isPlaying) {
  $("play").textContent = isPlaying ? "❚❚" : "▶";
}
function showVolume({ volume, isMuted }) {
  $("mute").classList.toggle("off", isMuted || !volume);
  $("volume").value = isMuted ? 0 : volume;
}
const showOwnVolume = () => showVolume({ volume: video.volume, isMuted: video.muted });

video.addEventListener("play", () => {
  isLeavingTv = false;
  showPlaying(true);
});
video.addEventListener("pause", () => {
  if (tv) return;
  showPlaying(false);
  savePosition();
  wake();
});
video.addEventListener("volumechange", () => { if (!tv) showOwnVolume(); });
// A TV gets the last one asked for, a few times per second at most
const TV_VOLUME_EVERY = 200; // ms
let volumeTimer = null;
function setVolume(volume) {
  if (!tv) {
    video.volume = volume;
    video.muted = false;
    return;
  }
  if (tv.isMuted) window.app.controlTv("muted", false);
  Object.assign(tv, { volume, isMuted: false });
  showVolume(tv);
  volumeTimer ??= setTimeout(() => {
    volumeTimer = null;
    if (tv) window.app.controlTv("volume", tv.volume);
  }, TV_VOLUME_EVERY);
}
$("volume").addEventListener("input", () => setVolume(Number($("volume").value)));
$("volume").addEventListener("change", () => $("volume").blur());

// The wheel: up is louder, whichever way the system scrolls. A notch of a mouse
// counts for at least 2 %, while a trackpad sends many small moves.
let lastWheel = 0;
document.addEventListener("wheel", (e) => {
  if (e.ctrlKey || !e.deltaY || !$("tvs").hidden) return;
  const isNotch = e.timeStamp - lastWheel > 50;
  lastWheel = e.timeStamp;
  const size = Math.min(Math.max(Math.abs(e.deltaY) / 2000, isNotch ? 0.02 : 0), 0.05);
  const isUp = (e.deltaY < 0) !== film.isScrollInverted;
  const { volume, isMuted } = tv || { volume: video.volume, isMuted: video.muted };
  if (isMuted && !isUp) return;
  setVolume(Math.min(Math.max(0, (isMuted ? 0 : volume) + (isUp ? size : -size)), 1));
  wake();
});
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
    if (tv || !$("tvs").hidden || video.paused || !source || isSeeking) return;
    document.activeElement.blur();
    document.body.classList.add("idle");
  }, 3000);
}
document.addEventListener("mousemove", wake);
document.addEventListener("focusin", wake);

// Up and down reach the controls and leave them, for a remote; left and right
// then move between them. Otherwise, they skip through the video.
const openPanel = () => [$("next"), $("tvs")].find((el) => !el.hidden);
const focusable = () => [...(openPanel() || $("controls")).querySelectorAll("button, select, #volume")]
  .filter((el) => !el.hidden);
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
    ArrowUp: () => leaveOrReach(inControls, -1),
    ArrowDown: () => leaveOrReach(inControls, 1),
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

function leaveOrReach(inControls, step) {
  if (openPanel()) moveFocus(step); // a list
  else if (inControls) document.activeElement.blur();
  else $("play").focus();
}

// Out of the next episode, of the list of TVs or of the controls, then of the video in TV mode or of full screen otherwise
function goBack() {
  if (!$("next").hidden) endSeries();
  else if (!$("tvs").hidden) closeTvs();
  else if (focusable().includes(document.activeElement)) document.activeElement.blur();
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

// Filled from here: with a <track>, the video would wait for all of its lines,
// and they only come as it plays.
const lines = video.addTextTrack("subtitles");
let loadingLines = null; // to stop it

function showSubtitle() {
  loadingLines?.abort();
  loadingLines = null;
  lines.mode = "showing"; // or it does not tell its lines
  for (const line of [...lines.cues]) lines.removeCue(line);
  if (subtitle < 0) return;
  loadingLines = new AbortController();
  loadLines(source.subtitles[subtitle].url, loadingLines.signal).catch(() => {}); // stopped
}

async function loadLines(url, signal) {
  const { body } = await fetch(url, { signal });
  let text = "";
  for await (const chunk of body.pipeThrough(new TextDecoderStream())) {
    const blocks = (text + chunk).split("\n\n");
    text = blocks.pop(); // not complete yet
    if (signal.aborted) return;
    for (const block of blocks) addLine(block);
  }
}

function addLine(block) {
  const [, start, end, settings, text] = /^([\d:.]+)[ \t]+-->[ \t]+([\d:.]+)(.*)\n([^]+)/m.exec(block) || [];
  if (!text) return;
  const seconds = (time) => time.split(":").reduce((sum, part) => sum * 60 + Number(part), 0);
  const line = new VTTCue(seconds(start), seconds(end), text);
  for (const [, name, value] of settings.matchAll(/(line|position|size|align):(\S+)/g)) {
    const [place] = value.split(",");
    try {
      if (name === "line") line.snapToLines = !place.endsWith("%");
      line[name] = name === "align" ? place : parseFloat(place);
    } catch {
      // not a place that the browser knows
    }
  }
  lines.addCue(line);
}

// What this source has. The choices made with the one before are kept if it has them too.
function showSource() {
  const { player, quality, sounds, subtitles, firstSubtitle } = source;
  const chosen = (select) => select.selectedOptions[0] && select.selectedOptions[0].text;
  const [soundName, subtitleName] = [chosen($("sound")), chosen($("subtitles"))];
  const [soundNames, subtitleNames] = [numbered(sounds), numbered(subtitles)];
  const first = Math.max(0, sounds.findIndex(({ isFirst }) => isFirst));
  sound = soundNames.includes(soundName) ? soundNames.indexOf(soundName) : first;
  subtitle = hasChosenSubtitle ? subtitleNames.indexOf(subtitleName) : firstSubtitle;
  fill($("sound"), soundNames.map((name, i) => [i, name]), sound);
  fill($("subtitles"), [[-1, t("noSubtitles")], ...subtitleNames.map((name, i) => [i, name])], subtitle);
  showSubtitle();
  fill($("player"), available.map((name) => [name, NAMES[name] || name]), player);
  $("player").hidden = !available.length; // also with one, to see which plays it
  $("details").textContent = [NAMES[player], quality].filter(Boolean).join(" · ");
}

// Another player, from where the video is: the others stay behind it if it does not work
$("player").addEventListener("change", () => {
  const player = $("player").value;
  $("player").blur();
  if (source && player === source.player) return;
  show(t("loading"));
  open([player, ...film.order.filter((other) => other !== player)]);
});

$("sound").addEventListener("change", () => {
  sound = Number($("sound").value);
  $("sound").blur();
  if (!source) return;
  show(t("loading"));
  load({ isPaused: Boolean(tv) && tv.isPaused });
});
$("subtitles").addEventListener("change", () => {
  subtitle = Number($("subtitles").value);
  hasChosenSubtitle = true;
  $("subtitles").blur();
  if (!source) return;
  showSubtitle();
  if (tv) window.app.controlTv("subtitle", subtitle);
});

// --- On a TV -----------------------------------------------------------------
// The TV gets the video from this computer, and this window becomes its remote.
const REFRESH_EVERY = 10000; // ms
let isLeavingTv = false; // back here, waiting to play again, with its message on screen
let search = 0; // the number of the last one

async function searchTvs() {
  const current = ++search;
  $("tvs").hidden = false;
  $("tv-list").textContent = "";
  $("tv-note").textContent = t("searchingTvs");
  $("tv-cancel").focus();
  const found = await window.app.findTvs();
  if (current !== search || $("tvs").hidden) return;
  $("tv-note").textContent = found.length ? "" : t("noTv");
  for (const { id, name } of found) {
    const button = document.createElement("button");
    button.textContent = name;
    button.addEventListener("click", () => {
      closeTvs();
      goToTv(id, name);
    });
    $("tv-list").append(button);
  }
  if (found.length) $("tv-list").firstChild.focus();
}

function closeTvs() {
  $("tvs").hidden = true;
  $("tv").focus();
}

function showTv() {
  $("tv").classList.toggle("active", Boolean(tv));
  $("tv").title = t(tv ? "stopTv" : "playOnTv");
  $("tv").setAttribute("aria-label", $("tv").title);
}

async function goToTv(id, name, { isRetry = false, wasPaused = video.paused } = {}) {
  if (!source) return;
  savePosition();
  const current = {
    id, name, isPaused: wasPaused, isPlaying: false, at: 0, volume: 1, isMuted: false, hasPlayed: false, isRetry,
  };
  tv = current;
  isLeavingTv = false;
  clearTimeout(startTimer);
  unload();
  isReady = false;
  showTv();
  show(t("openingTv", { name }));
  const isOpen = await window.app.openTv(id);
  if (tv !== current || current.isOver) return; // left meanwhile
  if (!isOpen) retryTv();
  else if (source) load({ isPaused: wasPaused });
}

// The TV did not show the video. One that was asleep can close it while it wakes
// up, so try twice. Then, it is more likely the network than the video, which plays here.
async function retryTv() {
  const failed = tv;
  const { id, name, isPaused, isRetry } = failed;
  if (isRetry) {
    leaveTv({ message: t("tvFailed", { name }) });
    return;
  }
  failed.isRetry = true; // not twice for the same failure
  failed.isOver = true;
  clearTimeout(startTimer);
  window.app.controlTv("close");
  await new Promise((resolve) => setTimeout(resolve, 2000));
  if (tv === failed) goToTv(id, name, { isRetry: true, wasPaused: isPaused });
}

async function loadOnTv(isPaused) {
  const [current, from] = [tv, source];
  tv.isPlaying = false;
  const isLoaded = await window.app.loadOnTv({ sound, subtitle, position, isPaused });
  if (!isLoaded && tv === current && !tv.isOver && source === from) giveUp();
}

// Play here again, from the same position
function leaveTv({ message = "", isPaused = true } = {}) {
  if (!tv) return;
  savePosition();
  const { isClosed } = tv;
  tv = null;
  if (!isClosed) window.app.controlTv("close");
  showTv();
  showOwnVolume();
  showPlaying(!isPaused);
  isLeavingTv = Boolean(message);
  show(message || t("loading"));
  if (source) load({ isPaused });
  wake();
}

$("tv").addEventListener("click", () => {
  if (tv) leaveTv({ isPaused: tv.isPaused });
  else if (source) searchTvs();
});
$("tv-again").addEventListener("click", searchTvs);
$("tv-cancel").addEventListener("click", closeTvs);

const TV_EVENTS = {
  status({ state, reason, position: at, length: seconds }) {
    if (isEnding) return; // still about the episode that finished
    if (state === "IDLE") {
      if (reason === "FINISHED") finished();
      else if (reason === "ERROR") giveUp();
      else if (reason === "CANCELLED") leaveTv({ message: t("tvStopped", { name: tv.name }) }); // with its remote
      return;
    }
    if (seconds) setLength(seconds);
    tv.isPlaying = state === "PLAYING";
    if (state === "PLAYING" || state === "PAUSED") {
      const wasPaused = tv.isPaused;
      tv.isPaused = state === "PAUSED";
      tv.hasPlayed = true;
      tv.at = Date.now();
      position = at;
      played();
      showPosition();
      if (tv.isPaused && !wasPaused) savePosition();
    } else {
      show(t("loading"));
    }
    showPlaying(!tv.isPaused);
  },
  volume({ level, isMuted }) {
    if (volumeTimer) return; // about to change
    Object.assign(tv, { volume: level, isMuted });
    showVolume(tv);
  },
  end({ isLost }) {
    if (isEnding) {
      // Many TVs close their player when the video is over: the next episode opens it again,
      // or plays here if it cannot
      tv.isClosed = true;
      return;
    }
    if (tv.hasPlayed) leaveTv({ message: t(isLost ? "tvLost" : "tvStopped", { name: tv.name }) });
    else retryTv();
  },
};
window.app.onTv((name, details) => { if (tv && !tv.isOver) TV_EVENTS[name](details); });

// The TV only tells what changes: count the time in between
setInterval(() => {
  if (!tv || !isReady || !tv.isPlaying) return;
  const now = Date.now();
  position = Math.min(position + (now - tv.at) / 1000, length);
  tv.at = now;
  showPosition();
}, 500);
setInterval(() => { if (tv && isReady) window.app.controlTv("refresh"); }, REFRESH_EVERY);

// The main window has controls for it too
const TELL_EVERY = 250; // ms
let told = "null";
function tellTv() {
  const state = tv && {
    name: tv.name,
    position,
    length,
    isReady,
    isPaused: tv.isPaused,
    volume: tv.volume,
    isMuted: tv.isMuted,
    next: $("next").hidden ? null : { title: $("next-name").textContent, time: $("next-time").textContent },
  };
  const text = JSON.stringify(state);
  if (text === told) return;
  told = text;
  window.app.tell("tv", state);
}
setInterval(tellTv, TELL_EVERY);

const REMOTE_ACTIONS = {
  toggle: togglePlay,
  jump,
  goTo,
  volume: setVolume,
  mute: toggleMute,
  next: () => { if (!$("next").hidden) playNext(); },
};
window.app.onRemote((action, value) => {
  if (!tv) return; // back here meanwhile
  REMOTE_ACTIONS[action](value);
  tellTv();
});

function showFilm() {
  document.title = film.title;
  $("name").textContent = film.title;
  showFavorite(film.isFavorite);
  showTime(position);
}

// --- Start -------------------------------------------------------------------
(async () => {
  film = await window.app.film();
  applyTheme(film.theme, film.side);
  position = film.from;
  document.documentElement.lang = film.language;
  document.documentElement.classList.toggle("tv", film.isTv);
  for (const el of document.querySelectorAll("[data-i18n]")) el.textContent = t(el.dataset.i18n);
  for (const el of document.querySelectorAll("[data-i18n-label]")) {
    el.title = t(el.dataset.i18nLabel);
    el.setAttribute("aria-label", el.title);
  }
  window.app.onFavorite(showFavorite);
  showFilm();
  showTv();
  show(t("loading"));
  wake();
  open(film.order);
})();
