#!/usr/bin/env node
/**
 * build.js — Build script for the FS11 Stream GUI.
 *
 * Bundles the Electron runtime and the app (gui/) into a self-contained app for
 * the platform it runs on:
 *
 *   - macOS:   dist/FS11StreamGUI-macOS.app
 *   - Windows: dist/win64/FS11StreamGUI.exe, with the files it needs
 *   - Linux:   dist/linux-x64/FS11StreamGUI, with the files it needs
 *
 * The app itself goes in the resources/app folder of the runtime. It keeps its
 * files in fs11-data, next to the executable or .app.
 *
 * Usage:
 *   node scripts/build.js            # build
 *   node scripts/build.js --package  # and make the zip to distribute
 *   node scripts/build.js --version 0.3.0
 */

"use strict";

const fs = require("fs");
const path = require("path");
const { execFileSync } = require("child_process");

const ROOT = path.resolve(__dirname, "..");
const DIST = path.join(ROOT, "dist");
const ELECTRON = path.join(ROOT, "node_modules", "electron");

// --- Parse CLI args ----------------------------------------------------------
const args = process.argv.slice(2);
const getArg = (name) => {
  const i = args.indexOf(name);
  return i !== -1 && args[i + 1] ? args[i + 1] : null;
};
const PACKAGE = args.includes("--package");
// Set by the release workflow; the app shows it in its settings
const RELEASE = getArg("--version") || process.env.FS11_VERSION || null;
const VERSION = RELEASE || readVersion();

function readVersion() {
  try {
    return JSON.parse(fs.readFileSync(path.join(ROOT, "package.json"), "utf8")).version;
  } catch {
    return "0.0.0";
  }
}

// The Electron runtime for this platform, downloaded the first time
function findRuntime() {
  if (!fs.existsSync(ELECTRON)) throw new Error("Electron not found. Run `npm install` first.");
  execFileSync(process.execPath, [path.join(ELECTRON, "install.js")], { stdio: "inherit" });
  return path.join(ELECTRON, "dist");
}

// Put the app in the `resources` folder of the runtime, in place of Electron's own
function addApp(resources) {
  fs.rmSync(path.join(resources, "default_app.asar"), { force: true });
  const appDir = path.join(resources, "app");
  copyRecursive(path.join(ROOT, "gui"), appDir);
  if (!RELEASE) return;
  const manifest = path.join(appDir, "package.json");
  const content = JSON.parse(fs.readFileSync(manifest, "utf8"));
  fs.writeFileSync(manifest, JSON.stringify({ ...content, version: RELEASE }, null, 2) + "\n");
}

function copyRecursive(src, dest) {
  fs.mkdirSync(dest, { recursive: true });
  for (const entry of fs.readdirSync(src, { withFileTypes: true })) {
    const s = path.join(src, entry.name);
    const d = path.join(dest, entry.name);
    if (entry.isDirectory()) {
      copyRecursive(s, d);
    } else {
      fs.copyFileSync(s, d);
    }
  }
}

// Zip the contents of `dir`. `root` is an optional folder name to put everything in.
function zipDir(dir, outFile, root = "") {
  // Pure-Node zip implementation (no external `zip` binary needed).
  // Works identically on macOS, Windows, and Linux.
  const zlib = require("zlib");
  const entries = [];
  if (root) {
    entries.push({ relPath: root, absPath: dir, isDir: true, isSymlink: false, mode: fs.lstatSync(dir).mode });
  }
  collectEntries(dir, root, entries);

  const chunks = [];
  const centralDir = [];
  let offset = 0;

  for (const { relPath, absPath, isDir, isSymlink, mode } of entries) {
    // ZIP spec: directory entries MUST have a trailing "/" in their name,
    // otherwise extractors treat them as files and fail.
    const entryName = isDir ? `${relPath}/` : relPath;
    const nameBuf = Buffer.from(entryName, "utf8");
    const header = Buffer.alloc(30);
    header.writeUInt32LE(0x04034b50, 0); // local file header signature
    header.writeUInt16LE(20, 4); // version needed
    header.writeUInt16LE(0, 6); // flags
    header.writeUInt16LE(isDir || isSymlink ? 0 : 8, 8); // compression: store (0) or deflate (8)
    header.writeUInt16LE(0, 10); // mod time
    header.writeUInt16LE(0x0021, 12); // mod date: 1980-01-01 (0 is not a valid DOS date)
    // CRC, compressed size, uncompressed size are set per-file below
    header.writeUInt16LE(nameBuf.length, 26); // name length
    header.writeUInt16LE(0, 28); // extra length

    let data;
    let crc;
    let uncompressedSize;
    if (isDir) {
      data = Buffer.alloc(0);
      crc = 0;
      uncompressedSize = 0;
    } else if (isSymlink) {
      // Store the symlink target as the file content (zip symlink convention)
      const target = fs.readlinkSync(absPath);
      data = Buffer.from(target, "utf8");
      crc = crc32(data);
      uncompressedSize = data.length;
    } else {
      const content = fs.readFileSync(absPath);
      data = zlib.deflateRawSync(content);
      crc = crc32(content);
      uncompressedSize = content.length;
    }

    // Patch CRC and sizes into the header
    header.writeUInt32LE(crc, 14);
    header.writeUInt32LE(data.length, 18);
    header.writeUInt32LE(uncompressedSize, 22);

    chunks.push(header, nameBuf, data);

    // Central directory entry
    const cdHeader = Buffer.alloc(46);
    cdHeader.writeUInt32LE(0x02014b50, 0); // central dir header signature
    cdHeader.writeUInt16LE((3 << 8) | 20, 4); // made on Unix (3), so that the file modes are used
    cdHeader.writeUInt16LE(20, 6); // version needed
    cdHeader.writeUInt16LE(0, 8); // flags
    cdHeader.writeUInt16LE(isDir || isSymlink ? 0 : 8, 10); // compression
    cdHeader.writeUInt16LE(0, 12); // mod time
    cdHeader.writeUInt16LE(0x0021, 14); // mod date: 1980-01-01
    cdHeader.writeUInt32LE(crc, 16);
    cdHeader.writeUInt32LE(data.length, 20);
    cdHeader.writeUInt32LE(uncompressedSize, 24);
    cdHeader.writeUInt16LE(nameBuf.length, 28);
    cdHeader.writeUInt16LE(0, 30); // extra length
    cdHeader.writeUInt16LE(0, 32); // comment length
    cdHeader.writeUInt16LE(0, 34); // disk number start
    cdHeader.writeUInt16LE(0, 36); // internal attrs
    // External attrs: Unix mode (file type, permissions), then the DOS folder
    // flag. Without the mode, executables and symlinks do not work once unzipped.
    cdHeader.writeUInt32LE(((mode << 16) | (isDir ? 0x10 : 0)) >>> 0, 38);
    cdHeader.writeUInt32LE(offset, 42); // relative offset of local header

    centralDir.push(cdHeader, nameBuf);
    offset += header.length + nameBuf.length + data.length;
  }

  const centralDirBuf = Buffer.concat(centralDir);
  const endRecord = Buffer.alloc(22);
  endRecord.writeUInt32LE(0x06054b50, 0); // end of central dir signature
  endRecord.writeUInt16LE(0, 4); // disk number
  endRecord.writeUInt16LE(0, 6); // disk with central dir
  endRecord.writeUInt16LE(entries.length, 8); // entries on this disk
  endRecord.writeUInt16LE(entries.length, 10); // total entries
  endRecord.writeUInt32LE(centralDirBuf.length, 12);
  endRecord.writeUInt32LE(offset, 16);
  endRecord.writeUInt16LE(0, 20); // comment length

  fs.writeFileSync(outFile, Buffer.concat([...chunks, centralDirBuf, endRecord]));
  return outFile;
}

function collectEntries(dir, prefix, out) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const relPath = prefix ? `${prefix}/${entry.name}` : entry.name;
    const absPath = path.join(dir, entry.name);
    // Use lstat to avoid following symlinks (the .app bundle contains
    // symlinks like Versions/Current which would otherwise be read as dirs).
    const st = fs.lstatSync(absPath);
    const isDir = st.isDirectory();
    const isSymlink = st.isSymbolicLink();
    out.push({ relPath, absPath, isDir, isSymlink, mode: st.mode });
    if (isDir) {
      collectEntries(absPath, relPath, out);
    }
  }
}

// CRC-32 implementation (for zip entries)
function crc32(buf) {
  let crc = 0xffffffff;
  for (let i = 0; i < buf.length; i++) {
    crc ^= buf[i];
    for (let j = 0; j < 8; j++) {
      crc = (crc >>> 1) ^ (0xedb88320 & -(crc & 1));
    }
  }
  return (crc ^ 0xffffffff) >>> 0;
}

// --- Build -------------------------------------------------------------------
function buildMacOS(runtime) {
  const outApp = path.join(DIST, "FS11StreamGUI-macOS.app");
  fs.rmSync(outApp, { recursive: true, force: true });
  execFileSync("cp", ["-R", path.join(runtime, "Electron.app"), outApp], { stdio: "inherit" });
  const contents = path.join(outApp, "Contents");
  fs.renameSync(path.join(contents, "MacOS", "Electron"), path.join(contents, "MacOS", "FS11StreamGUI"));
  addApp(path.join(contents, "Resources"));
  updatePlist(path.join(contents, "Info.plist"));
  // The signature is no longer valid: downloaded, the app would be reported as damaged
  execFileSync("codesign", ["--force", "--deep", "--sign", "-", outApp], { stdio: "inherit" });
  console.log(`✓ Built macOS app: ${outApp}`);
}

function updatePlist(file) {
  let plist = fs.readFileSync(file, "utf8");
  const values = {
    CFBundleName: "FS11 Stream GUI",
    CFBundleDisplayName: "FS11 Stream GUI",
    CFBundleExecutable: "FS11StreamGUI",
    CFBundleIdentifier: "io.github.damienjacinto.fs11-stream-gui",
    CFBundleShortVersionString: VERSION,
    CFBundleVersion: VERSION,
  };
  for (const [key, value] of Object.entries(values)) {
    const entry = new RegExp(`(<key>${key}</key>\\s*<string>)[^<]*`);
    if (!entry.test(plist)) throw new Error(`${key} not found in ${file}`);
    plist = plist.replace(entry, (match, start) => start + value);
  }
  // What macOS tells the user before the app can look for TVs
  plist = plist.replace("<dict>", `<dict>
	<key>NSLocalNetworkUsageDescription</key>
	<string>To find the TVs of your home network and play videos on them.</string>`);
  fs.writeFileSync(file, plist);
}

// The executable needs the files around it, so the whole folder is distributed
function buildWin(runtime) {
  const outDir = path.join(DIST, "win64");
  fs.rmSync(outDir, { recursive: true, force: true });
  copyRecursive(runtime, outDir);
  fs.renameSync(path.join(outDir, "electron.exe"), path.join(outDir, "FS11StreamGUI.exe"));
  addApp(path.join(outDir, "resources"));
  console.log(`✓ Built Windows app: ${outDir}`);
}

function buildLinux(runtime) {
  const outDir = path.join(DIST, "linux-x64");
  fs.rmSync(outDir, { recursive: true, force: true });
  copyRecursive(runtime, outDir);
  fs.renameSync(path.join(outDir, "electron"), path.join(outDir, "FS11StreamGUI"));
  addApp(path.join(outDir, "resources"));
  console.log(`✓ Built Linux app: ${outDir}`);
}

// --- Package the build output into a distributable archive -------------------
function packageTarget(target) {
  if (target === "macos") {
    // The .app bundle is already built; zip the whole bundle.
    const appBundle = path.join(DIST, "FS11StreamGUI-macOS.app");
    if (!fs.existsSync(appBundle)) {
      throw new Error(`macOS app bundle not found at ${appBundle}`);
    }
    const out = path.join(DIST, "FS11StreamGUI-macOS.zip");
    zipDir(appBundle, out, path.basename(appBundle));
    console.log(`✓ Packaged macOS: ${out}`);
  } else if (target === "win") {
    // Zip the whole Windows runtime folder (exe + all DLLs + app)
    const winDir = path.join(DIST, "win64");
    if (!fs.existsSync(winDir)) {
      throw new Error("Windows runtime folder not found (run build first)");
    }
    const out = path.join(DIST, "FS11StreamGUI-win64.zip");
    zipDir(winDir, out);
    console.log(`✓ Packaged Windows: ${out}`);
  } else if (target === "linux") {
    // Zip the whole Linux runtime folder (binary + all .so files + app)
    const linuxDir = path.join(DIST, "linux-x64");
    if (!fs.existsSync(linuxDir)) {
      throw new Error("Linux runtime folder not found (run build first)");
    }
    const out = path.join(DIST, "FS11StreamGUI-linux-x64.zip");
    zipDir(linuxDir, out);
    console.log(`✓ Packaged Linux: ${out}`);
  }
}

// --- Main ---------------------------------------------------------------------
const TARGETS = { darwin: "macos", win32: "win", linux: "linux" };
const BUILDERS = { macos: buildMacOS, win: buildWin, linux: buildLinux };

const target = TARGETS[process.platform];
if (!target) throw new Error(`Unsupported platform: ${process.platform}`);
console.log(`FS11 Stream GUI build v${VERSION} for ${target} (${process.arch})`);
fs.mkdirSync(DIST, { recursive: true });
BUILDERS[target](findRuntime());
if (PACKAGE) packageTarget(target);
