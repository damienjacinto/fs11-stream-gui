#!/usr/bin/env bash
#
# setup.sh — One-time setup for the Streamlink plugin, not needed by the app.
#
# Installs the required prerequisites (Homebrew packages + the fs11
# Streamlink plugin) to play streams in VLC from the command line.
#
# Run once:
#   ./scripts/setup.sh
#
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

echo "==> fs11 Streamlink plugin setup"

# --- Check / install Homebrew -------------------------------------------------
if ! command -v brew >/dev/null 2>&1; then
  echo "!! Homebrew is required. Install it from https://brew.sh then re-run." >&2
  exit 1
fi

# --- Install prerequisites ----------------------------------------------------
for pkg in streamlink vlc ffmpeg; do
  if brew list "$pkg" >/dev/null 2>&1; then
    echo "  ✓ $pkg already installed"
  else
    echo "  → installing $pkg ..."
    brew install "$pkg"
  fi
done

# --- Install the fs11 Streamlink plugin --------------------------------------
PLUGIN_SRC="$ROOT_DIR/plugins/fs11.py"
PLUGIN_DST="$HOME/.streamlink/plugins/fs11.py"

if [ ! -f "$PLUGIN_SRC" ]; then
  echo "!! Plugin source not found: $PLUGIN_SRC" >&2
  exit 1
fi

mkdir -p "$HOME/.streamlink/plugins"
cp "$PLUGIN_SRC" "$PLUGIN_DST"
echo "  ✓ fs11 plugin installed to $PLUGIN_DST"

echo ""
echo "==> Setup complete."