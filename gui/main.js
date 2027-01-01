// The main process: opens the window of the app (index.html) and one more for
// each video (player.html), and passes messages between them.
"use strict";
const { app, BrowserWindow, clipboard, dialog, ipcMain, Menu, powerSaveBlocker, screen, shell, systemPreferences } = require("electron");
const path = require("node:path");
const manifest = require("./package.json");
const { findDataDir } = require("./data.js");
const { findVideo } = require("./source.js");
const { openVideo } = require("./relay.js");
const { findDevices, CastSession } = require("./cast.js");
const okoo = require("./okoo.js");

// The folder that contains the app: the one of the .app on macOS, or the root of
// the repository when run from the source
const APP_FOLDER = (() => {
  if (!app.isPackaged) return path.dirname(__dirname);
  const bundle = /^(.*?\.app)\//.exec(process.execPath);
  return path.dirname(bundle ? bundle[1] : process.execPath);
})();

// For an app in a read-only folder: where the versions made with NW.js, up to
// 0.3.28, put their data in that case
const SPARE_DIR = process.platform === "win32" && process.env.LOCALAPPDATA
  ? path.join(process.env.LOCALAPPDATA, manifest.name, "User Data")
  : path.join(app.getPath("appData"), manifest.name);

const data = findDataDir(APP_FOLDER, SPARE_DIR);
app.setPath("userData", path.join(data.dataDir, "browser"));

let mainWindow = null;
let isHidden = false; // closed by the user while a video goes on
let isPutAway = false; // minimized by us while a video plays
let isQuitting = false;
const players = new Map(); // { film, window, video, tv } by the id of the page

function tellMain(...message) {
  if (mainWindow && !mainWindow.isDestroyed()) mainWindow.webContents.send(...message);
}

const log = (level, text) => tellMain("log", level, text);

// Neither page has a reason to go or to open anything else
function keepOnPage(window) {
  window.webContents.setWindowOpenHandler(() => ({ action: "deny" }));
  window.webContents.on("will-navigate", (event) => event.preventDefault());
}

function openMain() {
  mainWindow = new BrowserWindow({
    title: "FS11 Stream GUI",
    width: 1280,
    height: 800,
    show: false,
    backgroundColor: "#1a1a2e",
    // It reads the site and writes the files itself; everything it shows is its own page
    webPreferences: { nodeIntegration: true, contextIsolation: false, sandbox: false },
  });
  keepOnPage(mainWindow);
  mainWindow.once("ready-to-show", () => mainWindow.show());
  // It saves where the films are: keep it until the last video is closed
  mainWindow.on("close", (event) => {
    if (isQuitting || !players.size) return;
    event.preventDefault();
    isHidden = true;
    if (mainWindow.isFullScreen()) {
      mainWindow.once("leave-full-screen", () => { if (isHidden) mainWindow.hide(); });
      mainWindow.setFullScreen(false);
    } else {
      mainWindow.hide();
    }
  });
  mainWindow.on("restore", () => { isPutAway = false; });
  mainWindow.on("closed", () => app.quit());
  mainWindow.loadFile(path.join(__dirname, "index.html"));
}

function showMain() {
  if (!mainWindow) return;
  isHidden = false;
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.show();
  mainWindow.focus();
}

// While a video plays, for those who chose so. A window in full screen has its
// own space, or is the one of a TV.
function putMainAway() {
  if (isHidden || mainWindow.isMinimized() || mainWindow.isFullScreen()) return;
  isPutAway = true;
  mainWindow.minimize();
}

// After the last video, unless the user moved it since
function bringMainBack() {
  if (isPutAway && !isHidden && !isQuitting && mainWindow.isMinimized()) mainWindow.restore();
  isPutAway = false;
}

function openPlayer(film) {
  const area = screen.getDisplayMatching(mainWindow.getBounds()).workArea;
  const width = Math.min(1100, Math.round(area.width * 0.75));
  const height = Math.min(Math.round((width * 9) / 16) + 28, area.height);
  // Each one a little lower than the one before, back at the top after 6
  const offset = (players.size % 6) * 36;
  const window = new BrowserWindow({
    title: film.title,
    width,
    height,
    x: Math.min(area.x + 40 + offset, area.x + area.width - width),
    y: Math.min(area.y + 20 + offset, area.y + area.height - height),
    minWidth: 480,
    minHeight: 270,
    fullscreen: film.isTv,
    alwaysOnTop: film.isOnTop,
    backgroundColor: "#000000",
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      autoplayPolicy: "no-user-gesture-required",
      backgroundThrottling: false,
    },
  });
  keepOnPage(window);
  const { id } = window.webContents;
  players.set(id, { film, window, video: null, tv: null });
  window.on("closed", () => {
    const { film: current, video, tv } = players.get(id);
    tv?.session.close();
    video?.close();
    players.delete(id);
    tellMain("player", current.key, "closed");
    if (!players.size) bringMainBack();
    // Time for the main window to save what it was told
    if (isHidden && !players.size) setTimeout(() => { if (isHidden && !players.size) app.quit(); }, 500);
  });
  window.loadFile(path.join(__dirname, "player.html"));
}

const playerWithKey = (key) => [...players.values()].find(({ film }) => film.key === key);

// --- From the main window ----------------------------------------------------
ipcMain.on("startup", (event) => {
  event.returnValue = { ...data, appFolder: APP_FOLDER, version: manifest.version || "" };
});
ipcMain.on("fullscreen", (event, on) => mainWindow.setFullScreen(on));
ipcMain.on("open-folder", (event, folder) => shell.openPath(folder));
ipcMain.on("copy", (event, text) => clipboard.writeText(text));
ipcMain.on("restart", () => {
  app.relaunch();
  app.quit();
});
ipcMain.handle("choose-folder", async () => {
  const { filePaths } = await dialog.showOpenDialog(mainWindow, { properties: ["openDirectory", "createDirectory"] });
  return filePaths[0] || "";
});
ipcMain.on("play", (event, film) => openPlayer(film));
ipcMain.on("on-top", (event, on) => {
  for (const { window } of players.values()) window.setAlwaysOnTop(on);
});
ipcMain.on("show-player", (event, key) => {
  const window = playerWithKey(key)?.window;
  if (window?.isMinimized()) window.restore();
  window?.focus();
});
// The controls of the main window, for a video on a TV
ipcMain.on("remote", (event, key, action, value) => playerWithKey(key)?.window.webContents.send("remote", action, value));
ipcMain.on("close-player", (event, key) => playerWithKey(key)?.window.close());
ipcMain.on("favorite", (event, key, isFavorite) => playerWithKey(key)?.window.webContents.send("favorite", isFavorite));

// What follows the episode that just finished, or "" if nothing does
ipcMain.on("next", (event, key, title) => playerWithKey(key)?.window.webContents.send("next", title));
// Go on to it in the same window; `changes` are to the film it has
ipcMain.on("play-next", (event, key, changes) => {
  const entry = playerWithKey(key);
  if (!entry) return;
  entry.film = { ...entry.film, ...changes };
  entry.window.setTitle(entry.film.title);
  entry.window.webContents.send("film", entry.film);
});

// --- From the window of a video ----------------------------------------------
ipcMain.handle("film", (event) => ({
  ...players.get(event.sender.id).film,
  // The "natural" scrolling of macOS, where the page follows the fingers
  isScrollInverted: process.platform === "darwin" && systemPreferences.getUserDefault("com.apple.swipescrolldirection", "boolean"),
}));

// Find the video again, with the first of the players `order` that has it
ipcMain.handle("open", async (event, order) => {
  const entry = players.get(event.sender.id);
  entry.video?.close();
  entry.video = null;
  try {
    // The Children side's videos come from france.tv
    const video = okoo.isOkoo(entry.film.id)
      ? await openVideo(await okoo.findVideo(entry.film), log)
      : await findVideo({ ...entry.film, order }, (found) => openVideo(found, log), log);
    if (players.get(event.sender.id) !== entry) { // closed meanwhile
      video.close();
      return null;
    }
    entry.video = video;
    const { player, url, sounds, subtitles, firstSubtitle, quality } = video;
    return { player, players: video.players || [player], url, sounds, subtitles, firstSubtitle, quality };
  } catch (err) {
    log("ERROR", `${entry.film.key}: ${err.message}`);
    return { error: err.reason || "serverDown" };
  }
});
ipcMain.on("event", (event, name, details) => {
  const entry = players.get(event.sender.id);
  if (!entry) return;
  tellMain("player", entry.film.key, name, details);
  if (name === "started" && entry.film.isAlone) putMainAway();
});
ipcMain.on("window", (event, action) => {
  const window = players.get(event.sender.id)?.window;
  if (action === "close") window?.close();
  else if (action === "fullscreen") window?.setFullScreen(!window.isFullScreen());
  else if (action === "leave-fullscreen") window?.setFullScreen(false);
});

// --- On a TV ---------------------------------------------------------------------
let devices = []; // the last ones found
const sessions = new Set(); // the TVs in use

ipcMain.handle("find-tvs", async () => {
  devices = await findDevices();
  log("INFO", `TVs found: ${devices.length}`);
  return devices.map(({ id, name }) => ({ id, name }));
});

// Resolves to whether the TV is ready for the video
ipcMain.handle("open-tv", async (event, deviceId) => {
  const entry = players.get(event.sender.id);
  const device = devices.find(({ id }) => id === deviceId);
  if (!device) return false;
  // Another of our videos there leaves it to this one
  for (const { tv } of players.values()) if (tv?.device.host === device.host) tv.session.end();
  const session = new CastSession(device);
  const tv = { device, session, ip: null };
  entry.tv = tv;
  sessions.add(session);
  // The TV gets the video from this computer, which must not go to sleep
  const blocker = powerSaveBlocker.start("prevent-app-suspension");
  const tell = (name, details) => {
    if (entry.tv === tv && !entry.window.isDestroyed()) entry.window.webContents.send("tv", name, details);
  };
  session.on("status", (status) => tell("status", status));
  session.on("volume", (volume) => tell("volume", volume));
  session.on("end", ({ error, reason }) => {
    log(error ? "ERROR" : "INFO", `TV: ${error ? error.message : reason}`);
    sessions.delete(session);
    powerSaveBlocker.stop(blocker);
    tell("end", { isLost: Boolean(error) });
    if (entry.tv === tv) {
      entry.tv = null;
      entry.video?.unshare();
    }
  });
  try {
    tv.ip = await session.open();
    return true;
  } catch (err) {
    log("ERROR", `TV: ${err.message}`);
    session.end(err);
    return false;
  }
});

// `sound` and `subtitle` are indexes in those of the video. Resolves to whether it worked.
ipcMain.handle("load-on-tv", async (event, { sound, subtitle, position, isPaused }) => {
  const { film, video, tv } = players.get(event.sender.id);
  if (!video || !tv) return false;
  try {
    const { sounds, subtitles, isMp4 } = await video.share(tv.ip, tv.device.host);
    await tv.session.load({
      url: sounds[sound],
      title: film.title,
      position,
      isPaused,
      isMp4,
      subtitle,
      subtitles: video.subtitles.map((track, i) => ({ ...track, url: subtitles[i] })),
    });
    log("INFO", `TV: playing with ${video.player}`);
    return true;
  } catch (err) {
    log("ERROR", `TV: ${err.message}`);
    return false;
  }
});

ipcMain.on("control-tv", (event, action, value) => {
  const session = players.get(event.sender.id)?.tv?.session;
  const actions = {
    play: () => session.play(),
    pause: () => session.pause(),
    goTo: () => session.goTo(value),
    refresh: () => session.refresh(),
    subtitle: () => session.showSubtitle(value),
    volume: () => session.setVolume(value),
    muted: () => session.setMuted(value),
    close: () => session.close(),
  };
  if (session) actions[action]().catch((err) => log("ERROR", `TV, ${action}: ${err.message}`));
});

// --- Start -------------------------------------------------------------------
if (app.requestSingleInstanceLock()) {
  app.on("second-instance", showMain);
  app.on("activate", showMain);
  app.on("before-quit", (event) => {
    isQuitting = true;
    if (!sessions.size) return;
    // Stop the videos on the TVs first
    event.preventDefault();
    const closed = Promise.all([...sessions].map((session) => session.close()));
    const tooLong = new Promise((resolve) => setTimeout(resolve, 2000));
    Promise.race([closed, tooLong]).then(() => {
      sessions.clear();
      app.quit();
    });
  });
  app.on("window-all-closed", () => app.quit());
  // The Mac needs a menu for the shortcuts of the text boxes
  Menu.setApplicationMenu(process.platform === "darwin"
    ? Menu.buildFromTemplate([{ role: "appMenu" }, { role: "editMenu" }, { role: "windowMenu" }])
    : null);
  app.whenReady().then(openMain);
} else {
  app.quit();
}
