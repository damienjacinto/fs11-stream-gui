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
 * The app source (gui/ + plugins/) is packaged as app.nw inside the
 * NW.js runtime, and the executable is renamed per platform.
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
const TARGET = getArg("--target"); // macos | win | linux
const VERSION = getArg("--version") || readVersion();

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
  // Copy plugins/ into the app so the GUI can find it bundled
  copyRecursive(path.join(ROOT, "plugins"), path.join(appDir, "plugins"));

  // Ensure package.json main points at index.html (already set in gui/package.json)
  return { staging, appDir };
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

function zipDir(dir, outFile) {
  // Use the system zip utility (available on macOS/Linux; Windows runners
  // have 7z or tar). Fall back to node archiver if needed.
  try {
    execSync(`cd "${dir}" && zip -qr "${outFile}" .`, { stdio: "inherit" });
  } catch {
    // Fallback: use tar (works on Linux runners; Windows has tar too)
    execSync(`tar -czf "${outFile}.tar.gz" -C "${dir}" .`, { stdio: "inherit" });
    return `${outFile}.tar.gz`;
  }
  return outFile;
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

  // Copy the .app bundle and rename the executable
  execSync(`cp -R "${nwApp}" "${outApp}"`, { stdio: "inherit" });

  const exeDir = path.join(outApp, "Contents", "MacOS");
  const oldExe = path.join(exeDir, "nwjs");
  const newExe = path.join(exeDir, "FS11StreamGUI");
  if (fs.existsSync(oldExe)) {
    fs.renameSync(oldExe, newExe);
  }
  fs.chmodSync(newExe, 0o755);

  // Package app.nw into Resources
  const appNw = path.join(outApp, "Contents", "Resources", "app.nw");
  zipDir(appDir, appNw);

  // Update Info.plist with our name/version
  updatePlist(outApp);

  console.log(`✓ Built macOS app: ${outApp}`);
}

function updatePlist(appPath) {
  const plistPath = path.join(appPath, "Contents", "Info.plist");
  if (!fs.existsSync(plistPath)) return;
  let plist = fs.readFileSync(plistPath, "utf8");
  plist = plist.replace(/<key>CFBundleName<\/key>\s*<string>[^<]*<\/string>/,
    `<key>CFBundleName</key>\n    <string>FS11 Stream GUI</string>`);
  plist = plist.replace(/<key>CFBundleDisplayName<\/key>\s*<string>[^<]*<\/string>/,
    `<key>CFBundleDisplayName</key>\n    <string>FS11 Stream GUI</string>`);
  plist = plist.replace(/<key>CFBundleExecutable<\/key>\s*<string>[^<]*<\/string>/,
    `<key>CFBundleExecutable</key>\n    <string>FS11StreamGUI</string>`);
  plist = plist.replace(/<key>CFBundleShortVersionString<\/key>\s*<string>[^<]*<\/string>/,
    `<key>CFBundleShortVersionString</key>\n    <string>${VERSION}</string>`);
  plist = plist.replace(/<key>CFBundleVersion<\/key>\s*<string>[^<]*<\/string>/,
    `<key>CFBundleVersion</key>\n    <string>${VERSION}</string>`);
  fs.writeFileSync(plistPath, plist);
}

function buildWin(nwRuntime, appDir, staging) {
  // Windows runtime: nwjs.exe at the root of nwRuntime
  const nwExe = path.join(nwRuntime, "nwjs.exe");
  if (!fs.existsSync(nwExe)) {
    throw new Error(`Windows NW.js runtime not found at ${nwExe}`);
  }

  const outExe = path.join(DIST, "FS11StreamGUI-win64.exe");
  fs.copyFileSync(nwExe, outExe);

  // Package app.nw next to the exe (NW.js looks for app.nw in the same dir)
  const appNw = path.join(DIST, "app.nw");
  zipDir(appDir, appNw);

  console.log(`✓ Built Windows exe: ${outExe}`);
  console.log(`  (distribute both FS11StreamGUI-win64.exe and app.nw together)`);
}

function buildLinux(nwRuntime, appDir, staging) {
  // Linux runtime: nwjs executable at the root of nwRuntime
  const nwExe = path.join(nwRuntime, "nwjs");
  if (!fs.existsSync(nwExe)) {
    throw new Error(`Linux NW.js runtime not found at ${nwExe}`);
  }

  const outExe = path.join(DIST, "FS11StreamGUI-linux-x64");
  fs.copyFileSync(nwExe, outExe);
  fs.chmodSync(outExe, 0o755);

  // Package app.nw next to the exe
  const appNw = path.join(DIST, "app.nw");
  zipDir(appDir, appNw);

  console.log(`✓ Built Linux executable: ${outExe}`);
  console.log(`  (distribute both FS11StreamGUI-linux-x64 and app.nw together)`);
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