// The data folder: everything the app writes goes to one DATA_NAME folder, with
// its settings, its logs and the browser's own files. It is next to the app,
// unless the user chose another place, which is then recorded in the default
// folder's settings.
"use strict";
const fs = require("node:fs");
const path = require("node:path");

const DATA_NAME = "fs11-data";

// Create the data folder in `parent` and check it can be written to.
// Returns its path; throws if that is not possible.
function prepareDataDir(parent) {
  return prepare(path.join(parent, DATA_NAME));
}

function prepare(dir) {
  fs.mkdirSync(path.join(dir, "logs"), { recursive: true });
  const probe = path.join(dir, `.write-test-${process.pid}`);
  fs.writeFileSync(probe, "");
  fs.unlinkSync(probe);
  return dir;
}

// `messages` gets what to log: [level, text]
function readSettings(dir, messages = []) {
  try {
    const data = JSON.parse(fs.readFileSync(path.join(dir, "settings.json"), "utf8"));
    return data && typeof data === "object" ? data : {};
  } catch (err) {
    if (err.code !== "ENOENT") messages.push(["ERROR", `Cannot read settings in ${dir}: ${err.message}`]);
    return {};
  }
}

function writeSettings(dir, data) {
  const file = path.join(dir, "settings.json");
  fs.writeFileSync(`${file}.tmp`, JSON.stringify(data, null, 2) + "\n");
  fs.renameSync(`${file}.tmp`, file); // never leaves a half-written file
}

function sameDir(a, b) {
  try {
    return fs.realpathSync.native(a) === fs.realpathSync.native(b);
  } catch {
    return false;
  }
}

// Where the data is, for an app in `appFolder`, or in `spareDir` if that folder
// is read-only. `problem` is what to tell the user: arguments for t(), or null.
function findDataDir(appFolder, spareDir) {
  const messages = [];
  let problem = null;
  let defaultDataDir;
  try {
    defaultDataDir = prepareDataDir(appFolder);
  } catch (err) {
    defaultDataDir = prepare(spareDir);
    problem = ["folderReadOnly", { folder: appFolder, used: defaultDataDir }];
    messages.push(["ERROR", `App folder not writable: ${err.message}`]);
  }
  // Folder chosen by the user to hold DATA_NAME, or "" for the default
  const customFolder = String(readSettings(defaultDataDir, messages).dataFolder || "");
  let dataDir = defaultDataDir;
  if (customFolder) {
    try {
      dataDir = prepareDataDir(customFolder);
    } catch (err) {
      problem = ["folderMissing", { folder: customFolder }];
      messages.push(["ERROR", `Data folder not usable: ${err.message}`]);
    }
  }
  return { defaultDataDir, customFolder, dataDir, problem, messages };
}

module.exports = { prepareDataDir, readSettings, writeSettings, sameDir, findDataDir };
