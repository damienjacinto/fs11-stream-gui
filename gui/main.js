// The main process: opens the window of the app (index.html) and one more for
// each video (player.html), and passes messages between them.
"use strict";
const { app, BrowserWindow, clipboard, dialog, ipcMain, Menu, screen, shell } = require("electron");
const path = require("node:path");
const manifest = require("./package.json");
const { findDataDir } = require("./data.js");
const { findVideo } = require("./source.js");
const { openVideo } = require("./relay.js");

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
let isQuitting = false;
const players = new Map(); // { film, window, video } by the id of the page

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
    backgroundColor: "#000000",
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      autoplayPolicy: "no-user-gesture-required",
      backgroundThrottling: false,
    },
  });
  keepOnPage(window);
  const { id } = window.webContents;
  players.set(id, { film, window, video: null });
  window.on("closed", () => {
    players.get(id).video?.close();
    players.delete(id);
    tellMain("player", film.key, "closed");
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
ipcMain.on("show-player", (event, key) => {
  const window = playerWithKey(key)?.window;
  if (window?.isMinimized()) window.restore();
  window?.focus();
});
ipcMain.on("favorite", (event, key, isFavorite) => playerWithKey(key)?.window.webContents.send("favorite", isFavorite));

// --- From the window of a video ----------------------------------------------
ipcMain.handle("film", (event) => players.get(event.sender.id).film);

// Find the video again, with the first of the players `order` that has it
ipcMain.handle("open", async (event, order) => {
  const entry = players.get(event.sender.id);
  entry.video?.close();
  entry.video = null;
  try {
    const video = await findVideo({ ...entry.film, order }, (found) => openVideo(found, log), log);
    if (players.get(event.sender.id) !== entry) { // closed meanwhile
      video.close();
      return null;
    }
    entry.video = video;
    const { player, url, sounds, subtitles, quality } = video;
    return { player, url, sounds, subtitles, quality };
  } catch (err) {
    log("ERROR", `${entry.film.key}: ${err.message}`);
    return { error: err.reason || "serverDown" };
  }
});
ipcMain.on("event", (event, name, details) => {
  const entry = players.get(event.sender.id);
  if (entry) tellMain("player", entry.film.key, name, details);
});
ipcMain.on("window", (event, action) => {
  const window = players.get(event.sender.id)?.window;
  if (action === "close") window?.close();
  else if (action === "fullscreen") window?.setFullScreen(!window.isFullScreen());
  else if (action === "leave-fullscreen") window?.setFullScreen(false);
});

// --- Start -------------------------------------------------------------------
if (app.requestSingleInstanceLock()) {
  app.on("second-instance", showMain);
  app.on("activate", showMain);
  app.on("before-quit", () => { isQuitting = true; });
  app.on("window-all-closed", () => app.quit());
  // The Mac needs a menu for the shortcuts of the text boxes
  Menu.setApplicationMenu(process.platform === "darwin"
    ? Menu.buildFromTemplate([{ role: "appMenu" }, { role: "editMenu" }, { role: "windowMenu" }])
    : null);
  app.whenReady().then(openMain);
} else {
  app.quit();
}
