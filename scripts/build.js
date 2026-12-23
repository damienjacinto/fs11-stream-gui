#!/usr/bin/env node
/**
 * build.js — Cross-platform build script for the FS11 Stream GUI.
 *
 * Bundles the NW.js runtime + the app (gui/ + plugins/) into a
 * self-contained, platform-specific executable:
 *
 *   - macOS:   dist/FS11StreamGUI-macOS.app        (zip -> .app)
 *   - Windows: dist/FS11StreamGUI-win64.exe         (renamed nwjs binary)
 *   - Linux:   dist/FS11StreamGUI-linux-x64         (renamed nwjs binary)
 *
 * The app source (gui/ + plugins/) goes in an app.nw folder inside the NW.js
 * runtime (package.nw on Windows/Linux). It is not zipped: NW.js would unpack
 * it to the system's temporary folder at each start.
 *
 * The app keeps its files in fs11-data, next to the executable or .app. NW.js
 * finds it from the folder it starts in, so on macOS and Linux the executable
 * is a small script that starts NW.js from there.
 *
 * Usage:
 *   node scripts/build.js            # build for the current platform
 *   node scripts/build.js --all      # build for all platforms (CI)
 *   node scripts/build.js --version 0.3.0
 *
 * Requires the `nw` npm package (NW.js runtime) to be installed.
 */

"use strict";

const fs = require("fs");
const path = require("path");
const { execSync } = require("child_process");
const os = require("os");

const ROOT = path.resolve(__dirname, "..");
const DIST = path.join(ROOT, "dist");
const NW_PKG = path.join(ROOT, "node_modules", "nw");

// --- Parse CLI args ----------------------------------------------------------
const args = process.argv.slice(2);
const getArg = (name) => {
  const i = args.indexOf(name);
  return i !== -1 && args[i + 1] ? args[i + 1] : null;
};
const BUILD_ALL = args.includes("--all");
const PACKAGE = args.includes("--package");
const TARGET = getArg("--target"); // macos | win | linux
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

// --- Locate the NW.js runtime ------------------------------------------------
// Maps our target names to NW.js platform folder suffixes.
const TARGET_TO_NW_PLATFORM = {
  macos: "osx",
  win: "win",
  linux: "linux",
};

function findNwRuntime(target) {
  // The nw package installs a platform-specific runtime folder like
  // nwjs-v0.123.0-osx-arm64/ containing nwjs.app (macOS) or the raw binary.
  const entries = fs.readdirSync(NW_PKG).filter((e) => e.startsWith("nwjs-"));
  if (entries.length === 0) {
    throw new Error("NW.js runtime not found. Run `npm install` first.");
  }

  // When building for a specific target, look for a matching runtime folder.
  const nwPlatform = TARGET_TO_NW_PLATFORM[target];
  if (nwPlatform) {
    const match = entries.find((e) => e.toLowerCase().includes(nwPlatform));
    if (match) {
      return path.join(NW_PKG, match);
    }
    // No matching runtime installed (e.g. building win on a mac runner).
    // The CI workflow installs the correct runtime per-platform via npm,
    // so this only happens for local cross-builds — fall through to the
    // current-platform runtime with a warning.
    console.warn(`  ! No ${nwPlatform} runtime found; using current platform runtime`);
  }

  // Fall back to the current platform's runtime.
  const platform = process.platform; // darwin | win32 | linux
  const match = entries.find((e) => {
    const lower = e.toLowerCase();
    if (platform === "darwin") return lower.includes("osx");
    if (platform === "win32") return lower.includes("win");
    if (platform === "linux") return lower.includes("linux");
    return false;
  });
  const folder = match || entries[0];
  return path.join(NW_PKG, folder);
}

// --- Determine the app.nw contents ------------------------------------------
function stageApp(nwRuntimeDir) {
  // The app is packaged as app.nw: a zip of gui/ + plugins/ with a
  // package.json at the root pointing at index.html.
  const staging = fs.mkdtempSync(path.join(os.tmpdir(), "fs11-app-"));
  const appDir = path.join(staging, "app");
  fs.mkdirSync(appDir, { recursive: true });

  // Copy gui/ contents to the app root
  copyRecursive(path.join(ROOT, "gui"), appDir);
  if (RELEASE) {
    const manifest = path.join(appDir, "package.json");
    const content = JSON.parse(fs.readFileSync(manifest, "utf8"));
    fs.writeFileSync(manifest, JSON.stringify({ ...content, version: RELEASE }, null, 2) + "\n");
  }
  // Copy plugins/ into the app so the GUI can find it bundled
  copyRecursive(path.join(ROOT, "plugins"), path.join(appDir, "plugins"));

  // Ensure package.json main points at index.html (already set in gui/package.json)
  return { staging, appDir };
}

// Write a script that starts the NW.js binary `nwName` next to it, from the
// folder `appFolder` (relative to the script), or the one the app asks for when
// it restarts itself.
function writeLauncher(file, nwName, appFolder) {
  fs.writeFileSync(file, `#!/bin/sh
here=$(cd "$(dirname "$(readlink -f "$0")")" && pwd)
cd "\${FS11_START_IN:-$here/${appFolder}}" || exit 1
if [ -w . ]; then
  export BREAKPAD_DUMP_LOCATION="$PWD/fs11-data/crash"
fi
exec "$here/${nwName}" "$@"
`);
  fs.chmodSync(file, 0o755);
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

//
// `root` is an optional folder name to put everything in.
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
    // otherwise extractors (like NW.js's) treat them as files and fail.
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
    // Use lstat to avoid following symlinks (the NW.js .app bundle contains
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

// --- Build for a specific platform ------------------------------------------
function buildPlatform(target) {
  const nwRuntime = findNwRuntime(target);
  const { staging, appDir } = stageApp(nwRuntime);

  fs.mkdirSync(DIST, { recursive: true });

  if (target === "macos") {
    buildMacOS(nwRuntime, appDir, staging);
  } else if (target === "win") {
    buildWin(nwRuntime, appDir, staging);
  } else if (target === "linux") {
    buildLinux(nwRuntime, appDir, staging);
  }

  // Clean up staging
  fs.rmSync(staging, { recursive: true, force: true });
}

function buildMacOS(nwRuntime, appDir, staging) {
  // nwRuntime contains nwjs.app/
  const nwApp = path.join(nwRuntime, "nwjs.app");
  if (!fs.existsSync(nwApp)) {
    throw new Error(`macOS NW.js runtime not found at ${nwApp}`);
  }

  const outApp = path.join(DIST, "FS11StreamGUI-macOS.app");
  fs.rmSync(outApp, { recursive: true, force: true });

  // Copy the .app bundle and add our launcher
  execSync(`cp -R "${nwApp}" "${outApp}"`, { stdio: "inherit" });

  const exeDir = path.join(outApp, "Contents", "MacOS");
  writeLauncher(path.join(exeDir, "FS11StreamGUI"), "nwjs", "../../..");

  // Put the app into Resources
  copyRecursive(appDir, path.join(outApp, "Contents", "Resources", "app.nw"));

  // Update Info.plist with our name/version
  updatePlist(outApp, nwRuntime.includes("arm64") ? "arm64" : "x86_64");

  // Neither the bundle nor the NW.js framework in it has a valid signature any
  // more. Downloaded, it would be reported as damaged, and macOS would end
  // the videos (streamlink) when the app is closed.
  if (process.platform === "darwin") {
    execSync(`codesign --force --deep --sign - "${outApp}"`, { stdio: "inherit" });
  } else {
    console.warn("  ! Not signed (needs macOS): videos will stop when the app is closed");
  }

  console.log(`✓ Built macOS app: ${outApp}`);
}

function updatePlist(appPath, arch) {
  const plistPath = path.join(appPath, "Contents", "Info.plist");
  if (!fs.existsSync(plistPath)) return;
  let plist = fs.readFileSync(plistPath, "utf8");
  plist = plist.replace(/<key>CFBundleName<\/key>\s*<string>[^<]*<\/string>/,
    `<key>CFBundleName</key>\n    <string>FS11 Stream GUI</string>`);
  plist = plist.replace(/<key>CFBundleDisplayName<\/key>\s*<string>[^<]*<\/string>/,
    `<key>CFBundleDisplayName</key>\n    <string>FS11 Stream GUI</string>`);
  plist = plist.replace(/<key>CFBundleExecutable<\/key>\s*<string>[^<]*<\/string>/,
    `<key>CFBundleExecutable</key>\n    <string>FS11StreamGUI</string>\n    ` +
    // The executable is a script: say which processor the app is for
    `<key>LSArchitecturePriority</key>\n    <array><string>${arch}</string></array>`);
  plist = plist.replace(/<key>CFBundleShortVersionString<\/key>\s*<string>[^<]*<\/string>/,
    `<key>CFBundleShortVersionString</key>\n    <string>${VERSION}</string>`);
  plist = plist.replace(/<key>CFBundleVersion<\/key>\s*<string>[^<]*<\/string>/,
    `<key>CFBundleVersion</key>\n    <string>${VERSION}</string>`);
  fs.writeFileSync(plistPath, plist);
}

function buildWin(nwRuntime, appDir, staging) {
  // Windows runtime: nw.exe at the root of nwRuntime.
  // IMPORTANT: nw.exe depends on the DLLs in the runtime folder
  // (nw_elf.dll, chrome_elf.dll, ffmpeg.dll, ...), so the ENTIRE runtime
  // must be distributed together — not just the exe.
  const nwExe = path.join(nwRuntime, "nw.exe");
  if (!fs.existsSync(nwExe)) {
    throw new Error(`Windows NW.js runtime not found at ${nwExe}`);
  }

  // Stage the whole runtime into a dist folder, renaming the exe
  const winDir = path.join(DIST, "win64");
  fs.rmSync(winDir, { recursive: true, force: true });
  copyRecursive(nwRuntime, winDir);

  // Rename nw.exe -> FS11StreamGUI.exe
  const renamedExe = path.join(winDir, "FS11StreamGUI.exe");
  fs.renameSync(path.join(winDir, "nw.exe"), renamedExe);

  // Put the app in package.nw next to the exe.
  // NOTE: on Windows/Linux NW.js looks for "package.nw" (NOT "app.nw",
  // which is only used inside the macOS .app bundle).
  copyRecursive(appDir, path.join(winDir, "package.nw"));

  console.log(`✓ Built Windows runtime: ${winDir}`);
  console.log(`  (distribute the whole ${path.basename(winDir)} folder)`);
}

function buildLinux(nwRuntime, appDir, staging) {
  // Linux runtime: nw executable at the root of nwRuntime.
  // IMPORTANT: the nw binary depends on the shared libraries (.so files)
  // in the runtime folder, so the ENTIRE runtime must be distributed
  // together — not just the binary.
  const nwExe = path.join(nwRuntime, "nw");
  if (!fs.existsSync(nwExe)) {
    throw new Error(`Linux NW.js runtime not found at ${nwExe}`);
  }

  // Stage the whole runtime into a dist folder, renaming the binary
  const linuxDir = path.join(DIST, "linux-x64");
  fs.rmSync(linuxDir, { recursive: true, force: true });
  copyRecursive(nwRuntime, linuxDir);

  fs.chmodSync(path.join(linuxDir, "nw"), 0o755);
  writeLauncher(path.join(linuxDir, "FS11StreamGUI"), "nw", ".");

  // Put the app in package.nw next to the executable.
  // NOTE: on Windows/Linux NW.js looks for "package.nw" (NOT "app.nw",
  // which is only used inside the macOS .app bundle).
  copyRecursive(appDir, path.join(linuxDir, "package.nw"));

  console.log(`✓ Built Linux runtime: ${linuxDir}`);
  console.log(`  (distribute the whole ${path.basename(linuxDir)} folder)`);
}

// --- Package the build output into a distributable archive -------------------
// Creates a single archive per platform containing the executable and app.nw.
// Uses the pure-Node zipDir() so it works on macOS, Windows, and Linux.
function packageTarget(target) {
  fs.mkdirSync(DIST, { recursive: true });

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
    // Zip the whole Windows runtime folder (exe + all DLLs + app.nw)
    const winDir = path.join(DIST, "win64");
    if (!fs.existsSync(winDir)) {
      throw new Error("Windows runtime folder not found (run build first)");
    }
    const out = path.join(DIST, "FS11StreamGUI-win64.zip");
    zipDir(winDir, out);
    console.log(`✓ Packaged Windows: ${out}`);
  } else if (target === "linux") {
    // Zip the whole Linux runtime folder (binary + all .so files + app.nw)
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
function main() {
  console.log(`FS11 Stream GUI build v${VERSION}`);
  console.log(`Platform: ${process.platform} (${process.arch})`);

  let targets;
  if (BUILD_ALL) {
    targets = ["macos", "win", "linux"];
  } else if (TARGET) {
    targets = [TARGET];
  } else {
    targets = [currentTarget()];
  }

  for (const target of targets) {
    console.log(`\n--- Building ${target} ---`);
    try {
      buildPlatform(target);
      if (PACKAGE) {
        packageTarget(target);
      }
    } catch (err) {
      console.error(`✗ Failed to build ${target}: ${err.message}`);
      if (!BUILD_ALL) process.exit(1);
    }
  }

  console.log(`\n✓ Build complete. Artifacts in ${DIST}`);
}

function currentTarget() {
  if (process.platform === "darwin") return "macos";
  if (process.platform === "win32") return "win";
  if (process.platform === "linux") return "linux";
  throw new Error(`Unsupported platform: ${process.platform}`);
}

main();