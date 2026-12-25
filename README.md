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
| **uqload** | ✅ Works, used when vidzy fails |
| dood / voe / filmoon | ⚠️ Protected against bots or hide the video address; not played |

The plugin tries `vidzy`, then `uqload`. `--fs11-provider uqload,vidzy` changes the order.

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
| `--fs11-version` | films: `default`, `vostfr`, `vff`, `vfq`; series: `default`, `vf`, `vostfr`, `vo` | Audio/version variant (default: `default`) |
| `--fs11-audio` | `french`, `original` | Sound to play if the video has it (default: the one in the language of the system) |
| `--fs11-episode` | episode number | Episode to play, for series (default: first available) |
| `--fs11-provider` | `auto`, or a list such as `vidzy,uqload` | Providers to try, in order (default: `auto`, all of them) |

Example — watch the VOSTFR (subtitled) version:

```bash
streamlink --plugin-dir ~/.streamlink/plugins \
  --fs11-version vostfr \
  "https://fs11.site/15141140-klara-et-le-soleil.html" best
```

Example — watch episode 3 of a series season in VOSTFR:

```bash
streamlink --plugin-dir ~/.streamlink/plugins \
  --fs11-version vostfr --fs11-episode 3 \
  "https://fs11.site/15141697" best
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
│   ├── messages.js      # Texts of the GUI, in English and French
│   └── package.json     # NW.js app manifest
├── scripts/
│   ├── build.js         # Cross-platform build script (macOS/Windows/Linux)
│   ├── package.sh       # Legacy macOS .app builder
│   └── setup.sh         # One-time prerequisite + plugin installer
├── .github/workflows/
│   └── release.yml      # GitHub Actions: build + release on version tags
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

- **Categories**: Films, Séries, sorted by newest, top rated, most watched or name, and
  filtered by genre, or by country for the films. *Settings* has the order to start with
- **Search**: type to search fs11.site
- **Film and series info**: an option of *Settings* that shows 5 titles per row, and details of the
  selected one on the right
- **Click a film** → `streamlink --plugin-dir <plugins> fs11://<domain>/<id> best` → VLC opens
- **Click a series** → pick a season, a version (VF/VOSTFR) and an episode → VLC opens
- **Watching**: the films and series whose video you started in the last 15 days (or 5 or
  30, in *Settings*), the last one first. A series opens at the season and episode you played
  last. An unfinished film can be resumed where it was stopped, if the app stayed open while it
  played in VLC
- **Favorites**: click the star of a title, or select it and press F or hold Enter (OK). For a
  series, each season is a favorite of its own. They are listed under *Favorites*, saved with the
  settings, and *Settings* can delete them all after a confirmation
- **Keyboard / remote**: arrows move, Enter (OK) opens, Escape or Backspace goes back
- **TV mode**: larger text, full screen, and VLC opens full screen (remembered at next start).
  F11 or Alt+Enter switches it on or off, Escape leaves it
- **Settings**: the language (English by default, or French) and the site's domain. By default it is the one announced on
  [fstream.info](https://fstream.info/), read at each start. *Refresh* reads it again, and
  entering another domain replaces it (it is then no longer read at start)
- **Profiles**: the round button at the top right switches to another profile or adds one, and
  *Settings* changes the name or the icon of the current one, or deletes it. The 20 icons are
  drawn by `scripts/profile-icons.js`. Each has its own settings, favorites, *Watching* list and positions to resume.
  Only the site's domain and the data folder are shared
- **Audio**: films play in French, or in their original version if chosen in *Settings*, when they
  have it. Series follow the version chosen above the episodes
- **Players**: videos play from Vidzy, then from Uqload if that fails. The *Playback* section of the
  settings changes the order or turns one off
- **Files**: settings, logs and the browser profile are all in one `fs11-data` folder next to
  the app (at the root of the repo when run from source). *Settings* can put that folder
  somewhere else; the app then restarts, and only that choice stays in the default one
- **Logs**: the *Logs* section of the settings shows the app's log as it is written, with an
  errors-only filter and a copy button
- **Translations**: every text is in `gui/messages.js`; a language is one more block there
- **Video server not answering**: the app retries twice, then says what went wrong

> The GUI plays videos through the Streamlink plugin, from **Vidzy** or **Uqload**. The other
> providers (dood/voe/filmoon) are not used.

## Android TV app

`android/` holds a native app for Android TV and Google TV (Android 8 or newer). It needs neither
Streamlink nor VLC: it finds the video itself and plays it with Media3. It has
the lists, the search and the episodes, and plays videos from Vidzy, then from Uqload if that fails.

The films and series can be sorted by newest, top rated, most watched or name, with the row above the
posters, and filtered by genre, or by country for the films.

In a video, left and right skip 10 seconds, or more when held, and OK shows the controls, with the
audio and subtitles. An unfinished video resumes where it was left.

*Watching* lists the films and series started in the last 15 days, or 5 or 30 as chosen in the settings. A
series opens at the season and episode played last.

The round button at the top right switches to another profile or adds one. Each has its own settings, favorites, *Watching* list and positions to
resume; only the site address is shared.

The star next to the subtitles adds the film or season to the favorites, or removes it. The settings have the language, the audio of the films, the
default order, an option to show details of the selected title, the player to try first, the automatic backup, the site address and a reset of the favorites. Favorites
and settings are separate from the desktop app's.

To install it, copy `FS11Stream-AndroidTV.apk` from the
[latest release](https://github.com/damienjacinto/fs11-stream-gui/releases/latest) to the TV and open
it there, or send it from a computer once network debugging is on in the TV's developer options:

```bash
adb connect TV_ADDRESS
adb install -r FS11Stream-AndroidTV.apk
```

To work on it, open the `android` folder in Android Studio, or build and install it from there with:

```bash
./gradlew installDebug
adb shell am start -n io.github.damienjacinto.fs11/.MainActivity
```

## Building & releasing

The project builds **self-contained executables** for macOS, Windows, and Linux
using a cross-platform Node.js build script. The fs11 Streamlink plugin is
**bundled inside the app**, so users only need Streamlink + VLC + ffmpeg installed.

### Build locally (current platform)

```bash
npm install
node scripts/build.js
```

Outputs to `dist/`:
- **macOS**: `FS11StreamGUI-macOS.app` (double-clickable, bundles the NW.js runtime)
- **Windows**: `FS11StreamGUI-win64.exe` + `app.nw` (distribute both together)
- **Linux**: `FS11StreamGUI-linux-x64` + `app.nw` (distribute both together)

### Build for a specific target

```bash
node scripts/build.js --target macos    # or win, linux
node scripts/build.js --all             # all three (only works if runtimes are installed)
```

### Automated releases (GitHub Actions)

Push a version tag to trigger a cross-platform build + GitHub Release:

```bash
git tag v0.3.0
git push origin v0.3.0
```

The [release workflow](.github/workflows/release.yml) builds on macOS, Windows,
and Linux runners in parallel, packages each artifact, and attaches them to a
GitHub Release. Users download the asset for their platform.

It also builds the Android TV app, with the tag as its version, if the repository has a key to sign
it. Create this key once, on your computer, with the [GitHub CLI](https://cli.github.com) signed in:

```bash
bash scripts/android-key.sh
```

Keep a copy of the key and its password: without them, the app can no longer be updated, only
uninstalled and installed again.

> **Note:** The `nw` npm package installs the NW.js runtime for the host platform,
> so each CI runner automatically gets the correct runtime. Local cross-builds
> (e.g. building Windows on macOS) require the target runtime to be installed.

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