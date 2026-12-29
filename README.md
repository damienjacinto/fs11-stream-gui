# fs11-stream-gui

Watch movies and TV series from [fs11.site](https://fs11.site) (French Stream), and anime from
[french-manga.net](https://french-manga.net), on a computer or on Android TV. Both apps have their own
player: nothing else needs to be installed.

Each app has two sides, **FS11 Stream** for the films and series and **FS11 Anime**, with colors of
their own. Click the name of the app, at the top left, to go to the other side; it opens on the last one
used. The profiles are the same, but each side has its own favorites, *Watching* list, positions to
resume, and display and playback settings.

Download them from the [latest release](https://github.com/damienjacinto/fs11-stream-gui/releases/latest).

## Desktop app

Built with [Electron](https://www.electronjs.org/). Run it from the source with:

```bash
npm install
npm start
```

- **Categories**: Films, Séries, sorted by newest, top rated, most watched or name, and
  filtered by genre, or by country for the films. *Settings* has the order to start with
- **Anime**: one list, sorted the same ways and filtered by genre. A click opens the seasons, the versions
  (VF/VOSTFR) and the episodes. VOSTFR starts with the French subtitles, when they are apart from the picture
- **Search**: type to search the site of the side on screen
- **Film and series info**: an option of *Settings* that shows 5 titles per row, and details of the
  selected one on the right
- **Click a film**, or a series and then a season, a version (VF/VOSTFR) and an episode: it plays in
  a window of its own. Several can play at once, and they go on when the main window is closed
- **In a video**: Space pauses, left and right skip 10 seconds, F is for full screen, M for the
  sound and the mouse wheel for the volume. Up or down reaches the controls with a keyboard or a remote: audio, subtitles, volume, favorite
- **Watching**: the films and series whose video you started in the last 15 days (or 5 or
  30, in *Settings*), the last one first. A series opens at the season and episode you played
  last. An unfinished film or episode can be resumed where it was stopped
- **Progress**: a bar shows how much of a film or an episode was played, and ✓ those played to the end
- **Favorites**: click the star of a title, or select it and press F or hold Enter (OK). For a
  series, each season is a favorite of its own. They are listed under *Favorites*, saved with the
  settings, and *Settings* can delete them all after a confirmation
- **Play on TV**: a button of the video plays it on a TV with Chromecast, on the same network. The window
  becomes its remote: pause, position, audio, subtitles, volume. The TV gets the video from the
  computer, which must stay on
- **Keyboard / remote**: arrows move, Enter (OK) opens, Escape or Backspace goes back
- **TV mode**: larger text, full screen, and videos open full screen (remembered at next start).
  F11 or Alt+Enter switches it on or off, Escape leaves it
- **Settings**: the language (English by default, or French) and the site's domain. By default it is the one announced on
  [fstream.info](https://fstream.info/), read at each start. *Refresh* reads it again, and
  entering another domain replaces it (it is then no longer read at start). The anime side does the same
  with the domain that [french-manga.net](https://french-manga.net) leads to
- **Profiles**: the round button at the top right switches to another profile or adds one, and
  *Settings* changes the name or the icon of the current one, or deletes it. The 20 icons are
  drawn by `scripts/profile-icons.js`. Each has its own settings, favorites, *Watching* list and positions to resume.
  Only the domains of the sites and the data folder are shared
- **Audio**: films play in French, or in their original version if chosen in *Settings*, when they
  have it. Series follow the version chosen above the episodes
- **Players**: videos play from Vidzy, then from Uqload, or Luluvid for the anime, if that fails. The *Playback*
  section of the settings changes the order or turns one off. The *Player* section, common to both sides, can
  keep the video windows above all the others, and minimize the app while a video plays
- **Next episode**: at the end of an episode, a message offers the next one, or the first of the next
  season, and plays it after 10 seconds unless cancelled. The Android TV app does the same
- **Files**: settings, logs and the browser's own files are all in one `fs11-data` folder next to
  the app (at the root of the repo when run from source). *Settings* can put that folder
  somewhere else; the app then restarts, and only that choice stays in the default one
- **Logs**: the *Logs* section of the settings shows the app's log as it is written, with an
  errors-only filter and a copy button
- **Translations**: every text is in `gui/messages.js`; a language is one more block there
- **Slow servers**: videos are loaded several minutes ahead. If a server does not answer, the app
  asks again, tries the other player, then says what went wrong

Videos play from **Vidzy** or **Uqload**, and the anime from **Vidzy** or **Luluvid**. The other players
(dood/voe/filmoon, and vidara for a few anime) are protected against bots or hide the address of the video.

### How it works

`film_api.php?id=<ID>` on the site gives the pages of the players (`ep-data.php` for the episodes,
`manga_episodes_api.php` on the anime site), and these contain the address of the video, an HLS playlist. `gui/relay.js` hands it to the player from a
local address: it adds what the servers ask for (a signature on every address for Vidzy, a `Referer`
for Uqload), chooses the best picture and the sound, and loads ahead.

| File | |
|------|--|
| `gui/main.js` | Main process: the windows, and the messages between them |
| `gui/index.html` | Main window: lists, search, favorites, profiles, settings |
| `gui/player.html`, `player.js` | Window of a video |
| `gui/source.js`, `relay.js`, `sound.js` | Find the video, relay it, choose its sound |
| `gui/cast.js` | Finds the TVs and controls them |
| `gui/data.js` | Data folder and settings file |
| `gui/messages.js` | Texts, in English and French |
| `scripts/build.js` | Makes the app for macOS, Windows or Linux |
| `plugins/fs11.py` | Streamlink plugin, not used by the app |

## Android TV app

`android/` holds a native app for Android TV and Google TV (Android 8 or newer). It finds the
videos itself and plays them with Media3. It has
the lists, the search and the episodes, and plays videos from Vidzy, then from Uqload, or Luluvid for the
anime, if that fails. It has the same two sides: choose the name of the app, at the top left, to go to the other one.

The films and series can be sorted by newest, top rated, most watched or name, with the row above the
posters, and filtered by genre, or by country for the films.

In a video, left and right skip 10 seconds, or more when held, and OK shows the controls, with the
audio and subtitles. An unfinished video resumes where it was left. A bar shows
how much of a film or an episode was played, and ✓ those played to the end.

*Watching* lists the films and series started in the last 15 days, or 5 or 30 as chosen in the settings. A
series opens at the season and episode played last.

The round button at the top right switches to another profile or adds one. Each has its own settings, favorites, *Watching* list and positions to
resume; only the addresses of the sites are shared.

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

The project builds self-contained apps for macOS, Windows and Linux.

### Build locally

```bash
npm install
node scripts/build.js
```

This makes, in `dist/`, `FS11StreamGUI-macOS.app` on macOS, or a `win64` or `linux-x64` folder with
`FS11StreamGUI` in it, to distribute whole. Each one is built on its own system. Add `--package` for a zip.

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

## Troubleshooting

### The app does not start on Linux, with a message about the sandbox

Some distributions, such as Ubuntu 24.04, need this once, in the folder of the app:

```bash
sudo chown root chrome-sandbox && sudo chmod 4755 chrome-sandbox
```

## Streamlink plugin

`plugins/fs11.py` is a separate tool, that the apps do not use: it plays the site's videos from the
command line, with [Streamlink](https://streamlink.github.io/) and VLC.

### Prerequisites

- **macOS / Linux / Windows**
- [Homebrew](https://brew.sh/) (macOS) or your package manager
- **Streamlink** ≥ 7.5 — `brew install streamlink`
- **VLC** — `brew install --cask vlc`
- **ffmpeg** — `brew install ffmpeg` *(required for muxed audio+video HLS)*

### Installation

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

### Usage

#### List available streams

```bash
streamlink --plugin-dir ~/.streamlink/plugins \
  "https://fs11.site/15141140-klara-et-le-soleil.html"
```

```
Available streams: 360p (worst), 720p (best)
```

#### Watch in VLC

```bash
streamlink --plugin-dir ~/.streamlink/plugins \
  "https://fs11.site/15141140-klara-et-le-soleil.html" 720p
```

Streamlink opens the stream and launches VLC automatically.

#### Plugin options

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

#### Using a different player

```bash
streamlink --plugin-dir ~/.streamlink/plugins \
  --player mpv \
  "https://fs11.site/15141140-klara-et-le-soleil.html" best
```

### Troubleshooting the plugin

#### `No plugin can handle URL`

The plugin isn't loaded. Make sure you pass `--plugin-dir`:

```bash
streamlink --plugin-dir ~/.streamlink/plugins "https://fs11.site/..." best
```

#### `403 Forbidden` on segments

The signed token expired (tokens are valid ~4 hours). Re-run the command —
the plugin fetches a fresh token each time.

#### `No valid FFmpeg binary was found`

Install ffmpeg: `brew install ffmpeg` (macOS) or `apt install ffmpeg` (Debian/Ubuntu).

#### Stream won't play / black screen in VLC

Try a different quality:

```bash
streamlink --plugin-dir ~/.streamlink/plugins "https://fs11.site/..." 360p
```

## License

MIT

## Disclaimer

This project is for educational purposes only. Users are responsible for ensuring
they have the right to access and stream any content.