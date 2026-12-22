#!/usr/bin/env bash
#
# package.sh — Build a self-contained macOS .app for the FS11 Stream GUI.
#
# The result is a double-clickable "FS11 Stream GUI.app" that bundles the
# NW.js runtime and the app, so the end user does NOT need Node.js, npm,
# or a terminal to run it. They only need Streamlink + VLC + ffmpeg
# installed (run scripts/setup.sh once for that).
#
# Usage:
#   ./scripts/package.sh
#
# Output:
#   dist/FS11 Stream GUI.app
#
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APP_NAME="FS11 Stream GUI"
DIST_DIR="$ROOT_DIR/dist"
APP_BUNDLE="$DIST_DIR/$APP_NAME.app"

echo "==> Packaging $APP_NAME"

# --- Locate the NW.js runtime -------------------------------------------------
NW_BIN="$(cd "$ROOT_DIR" && npx nw --version 2>/dev/null | tail -1 || true)"
NW_APP="$ROOT_DIR/node_modules/nw/nwjs-v0.123.0-osx-arm64/nwjs.app"

if [ ! -d "$NW_APP" ]; then
  echo "!! NW.js runtime not found. Run 'npm install' first." >&2
  exit 1
fi

# --- Build the .app bundle ----------------------------------------------------
rm -rf "$APP_BUNDLE"
mkdir -p "$APP_BUNDLE/Contents/MacOS"
mkdir -p "$APP_BUNDLE/Contents/Resources"

# Copy the NW.js runtime into the bundle
cp -R "$NW_APP/Contents/Frameworks" "$APP_BUNDLE/Contents/Frameworks"
cp -R "$NW_APP/Contents/Resources" "$APP_BUNDLE/Contents/Resources"
cp "$NW_APP/Contents/MacOS/nwjs" "$APP_BUNDLE/Contents/MacOS/FS11StreamGUI"

# Package the app source as app.nw (this is what NW.js loads, and it fixes
# the "Cannot open app.nw" error seen when running via `npx nw gui/`)
APP_STAGING="$(mktemp -d)"
cp -R "$ROOT_DIR/gui" "$APP_STAGING/app"
# Remove the nested package.json "main" pointing at index.html is fine;
# NW.js expects package.json at the root of app.nw
( cd "$APP_STAGING/app" && zip -qr "$APP_BUNDLE/Contents/Resources/app.nw" . )
rm -rf "$APP_STAGING"

# Info.plist
cat > "$APP_BUNDLE/Contents/Info.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>CFBundleName</key>
    <string>$APP_NAME</string>
    <key>CFBundleDisplayName</key>
    <string>$APP_NAME</string>
    <key>CFBundleIdentifier</key>
    <string>com.fs11.streamgui</string>
    <key>CFBundleVersion</key>
    <string>0.2.0</string>
    <key>CFBundleShortVersionString</key>
    <string>0.2.0</string>
    <key>CFBundleExecutable</key>
    <string>FS11StreamGUI</string>
    <key>CFBundlePackageType</key>
    <string>APPL</string>
    <key>LSMinimumSystemVersion</key>
    <string>10.13</string>
    <key>NSHighResolutionCapable</key>
    <true/>
</dict>
</plist>
EOF

# Make the executable runnable
chmod +x "$APP_BUNDLE/Contents/MacOS/FS11StreamGUI"

echo "==> Built: $APP_BUNDLE"
echo ""
echo "To run:  open \"$APP_BUNDLE\""
echo "To zip:  cd dist && zip -qr 'FS11-Stream-GUI.zip' 'FS11 Stream GUI.app'"