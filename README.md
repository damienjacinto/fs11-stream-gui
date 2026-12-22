# fs11-stream-gui

Watch movies and TV series from [fs11.site](https://fs11.site) (French Stream) in **VLC**, powered by a custom [Streamlink](https://streamlink.github.io/) plugin.

Inspired by [streamlink-twitch-gui](https://github.com/streamlink/streamlink-twitch-gui): a GUI/CLI layer on top of Streamlink that hands streams to your video player of choice instead of a heavy web player.

## Features

- 🎬 Resolves fs11.site movie/series pages to playable HLS streams
- 📺 Plays directly in VLC (or any player Streamlink supports)
- 🎚️ Quality selection: `360p`, `720p` (best/worst aliases supported)
- 🌍 Version selection: `default`, `vostfr`, `vff`, `vfq`
- 🔐 Handles fs11.site's signed HLS URLs automatically (token + expiry re-signing)
- 🧩 Sideloaded Streamlink plugin — no need to modify Streamlink itself

## How it works

```
fs11.site movie page
   │  newsid (from URL)
   ▼
GET /engine/ajax/film_api.php?id=<NEWSID>      ← JSON with player embeds
   │  players.vidzy.default → embed URL
   ▼
Vidzy embed page (vidzy.org)
   │  var SRC="https://u14.vidzy.org/hls/<ID>/master.m3u8?s=<TOK>&e=<EXP>"
   ▼
Signed HLS master playlist
   │  custom parser re-applies ?s=..&e=.. to every rendition & segment
   ▼
Streamlink → VLC playback
```

### Why a custom HLS stream?

The Vidzy CDN signs **every** URL with `?s=<token>&e=<expiry>` — master playlist,
renditions (`v_sd`, `v_hd`) and every `.ts` segment. Streamlink's stock HLS reader
resolves relative URIs with `urljoin()`, which **drops the query string**, causing
`403 Forbidden` on segments. The plugin therefore ships its own signing-aware stack:

- `VidzyM3U8Parser` — re-applies the signing params to every resolved URI
- `VidzyHLSStreamWorker` — signs the playlist URL before fetching
- `VidzyHLSStreamWriter` — signs segment / key / map URIs before fetching
- `VidzyHLSStream` — wires it all together

### Provider notes

| Provider | Status |
|----------|--------|
| **Vidzy** | ✅ Works — plain HTTP, signed HLS |
| uqload / dood / voe / filmoon | ⚠️ Anti-bot protected (JS challenge + age gate); video only loads in a genuine interactive browser |

The plugin tries providers in this order: `vidzy → uqload → dood → voe → filmoon`.

## Prerequisites

- **macOS / Linux / Windows**
- [Homebrew](https://brew.sh/) (macOS) or your package manager
- **Streamlink** ≥ 7.5 — `brew install streamlink`
- **VLC** — `brew install --cask vlc`
- **ffmpeg** — `brew install ffmpeg` *(required for muxed audio+video HLS)*

## Installation

Copy the plugin into your Streamlink plugins directory:

```bash
mkdir -p ~/.streamlink/plugins
cp plugins/fs11.py ~/.streamlink/plugins/fs11.py
```

> **Note:** Streamlink 8.x does **not** auto-load plugins from `~/.streamlink/plugins`.
> You must pass `--plugin-dir` explicitly (see Usage), or add it to a Streamlink config file:
>
> ```ini
> # ~/.config/streamlink/config
> plugin-dir = ~/.streamlink/plugins
> ```

## Usage

### List available streams

```bash
streamlink --plugin-dir ~/.streamlink/plugins \
  "https://fs11.site/15141140-klara-et-le-soleil.html"
```

```
Available streams: 360p (worst), 720p (best)
```

### Watch in VLC

```bash
streamlink --plugin-dir ~/.streamlink/plugins \
  "https://fs11.site/15141140-klara-et-le-soleil.html" 720p
```

Streamlink opens the stream and launches VLC automatically.

### Plugin options

| Option | Values | Description |
|--------|--------|-------------|
| `--fs11-version` | `default`, `vostfr`, `vff`, `vfq` | Audio/version variant (default: `default`) |
| `--fs11-provider` | `auto`, `vidzy`, `uqload`, `dood`, `voe`, `filmoon` | Force a specific embed provider (default: `auto`) |

Example — watch the VOSTFR (subtitled) version:

```bash
streamlink --plugin-dir ~/.streamlink/plugins \
  --fs11-version vostfr \
  "https://fs11.site/15141140-klara-et-le-soleil.html" best
```

### Using a different player

```bash
streamlink --plugin-dir ~/.streamlink/plugins \
  --player mpv \
  "https://fs11.site/15141140-klara-et-le-soleil.html" best
```

## Project structure

```
.
├── plugins/
│   └── fs11.py          # Streamlink plugin (the working extractor)
├── gui/
│   ├── index.html       # NW.js browsing GUI (scrapes listings, launches streamlink)
│   └── package.json     # NW.js app manifest
├── scripts/
│   ├── package.sh       # Build a self-contained macOS .app
│   └── setup.sh         # One-time prerequisite + plugin installer
├── package.json         # npm manifest (NW.js)
├── LICENSE              # MIT
└── README.md
```

## NW.js GUI (browsing interface)

A desktop GUI built with [NW.js](https://nwjs.io/) that lets you **browse** fs11.site
and launch streams in VLC with a single click. It scrapes the fs11.site listings
(no webview, no anti-bot issues) and hands each movie to the working Streamlink
plugin, exactly like [streamlink-twitch-gui](https://github.com/streamlink/streamlink-twitch-gui):

```bash
npm install
npx nw gui/
```

- **Categories**: Films, Séries, Top Séries
- **Search**: type to search fs11.site
- **Click a poster** → `streamlink --plugin-dir <plugins> https://fs11.site/<id> best` → VLC opens

> The GUI relies on the **Vidzy-based Streamlink plugin** for playback, which is the
> reliable path. The anti-bot protected providers (uqload/dood/voe/filmoon) are not
> used by the GUI.

## Packaging for distribution (macOS)

To share with a non-technical user, build a **double-clickable .app** that bundles
the NW.js runtime — no Node.js, npm, or terminal needed to run it:

```bash
# 1. Build the app (outputs dist/FS11 Stream GUI.app)
./scripts/package.sh

# 2. Zip it for sharing
cd dist && zip -qr 'FS11-Stream-GUI.zip' 'FS11 Stream GUI.app'
```

The recipient only needs to run the one-time setup (installs Streamlink, VLC,
ffmpeg and the plugin), then double-click the app:

```bash
./scripts/setup.sh
open "FS11 Stream GUI.app"
```

> The packaged app reads the fs11 plugin from `~/.streamlink/plugins` (installed
> by `setup.sh`), so it works independently of where the source repo lives.

## Troubleshooting

### `No plugin can handle URL`

The plugin isn't loaded. Make sure you pass `--plugin-dir`:

```bash
streamlink --plugin-dir ~/.streamlink/plugins "https://fs11.site/..." best
```

### `403 Forbidden` on segments

The signed token expired (tokens are valid ~4 hours). Re-run the command —
the plugin fetches a fresh token each time.

### `No valid FFmpeg binary was found`

Install ffmpeg: `brew install ffmpeg` (macOS) or `apt install ffmpeg` (Debian/Ubuntu).

### Stream won't play / black screen in VLC

Try a different quality:

```bash
streamlink --plugin-dir ~/.streamlink/plugins "https://fs11.site/..." 360p
```

## License

MIT

## Disclaimer

This project is for educational purposes only. Users are responsible for ensuring
they have the right to access and stream any content.