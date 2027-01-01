# fs11-stream-gui

Watch movies and TV series from [fs11.site](https://fs11.site) (French Stream), and anime from
[french-manga.net](https://french-manga.net) and [anime-sama.tv](https://anime-sama.tv), on a computer or on Android TV. Both apps have their own
player: nothing else needs to be installed.

Each app has three sides, **Stream** for the films and series, **Anime** and **Children**, with colors of
their own. Click the name at the top left to choose another side in a menu; the app opens on the last one
used. The profiles are the same, but each side has its own favorites, *Watching* list, positions to
resume, and display and playback settings.

Download them from the [latest release](https://github.com/damienjacinto/fs11-stream-gui/releases/latest).

## Desktop app

Built with [Electron](https://www.electronjs.org/). Run it from the source with:

```bash
npm install
npm start
```

- **Categories**: Films, Séries, sorted by newest, top rated or most watched, and
  filtered by genre, or by country for the films. *Settings* has the order to start with
- **Anime**: a row for each source, French-Manga and Anime-Sama, sorted by newest or top
  rated and filtered by genre. *Settings* can turn one of the sources off. A click opens the seasons, the versions
  (VF/VOSTFR) and the episodes. VOSTFR starts with the French subtitles, when they are apart from the picture
- **Children**: the cartoons, series and films of [Okoo](https://www.france.tv/enfants/), the free kids' offer of
  France Télévisions: replays with no ads, that only play from France. Films and Series are filtered by age (3 to 5,
  6 to 8 or 9 to 12 years). A programme opens at the season watched last, and only the episodes that can be played
  now are listed
- **Parental code**: in the *Application* section of the settings, a 4-digit code and a lock keep the app on Children: going to
  another side, changing profile and opening the settings ask for it each time. It is the same for all the
  profiles, but only on this device. If it is forgotten, the answer to a question of yours removes it
- **Search**: type to search the site of the side on screen. For the anime, it asks both sources and shows a row for
  each; when one does not answer, the other still shows its results
- **Film and series info**: an option of *Settings* that shows 5 titles per row, and details of the
  selected one on the right
- **Click a film**, or a series and then a season, a version (VF/VOSTFR) and an episode: it plays in
  a window of its own. Several can play at once, and they go on when the main window is closed
- **In a video**: Space pauses, left and right skip 10 seconds, F is for full screen, M for the
  sound and the mouse wheel for the volume. Up or down reaches the controls with a keyboard or a remote: player, audio, subtitles, volume, favorite.
  *Player* lists the players that have the video, and switches to another one from where it is
- **Watching**: the films and series whose video you started in the last 15 days (or 5 or
  30, in *Settings*), the last one first. A series opens at the season and episode you played
  last. An unfinished film or episode can be resumed where it was stopped
- **Progress**: a bar shows how much of a film or an episode was played, and ✓ those played to the end.
  *Settings* can hide the films watched to the end from the lists and the searches (off by default)
- **Favorites**: click the star of a title, or select it and press F or hold Enter (OK). For a
  series, each season is a favorite of its own; for Anime-Sama, the whole anime is. They are listed under *Favorites*, saved with the
  settings, and *Settings* can delete them all after a confirmation
- **Play on TV**: a button of the video plays it on a TV with Chromecast, on the same network. The window
  becomes its remote: pause, position, audio, subtitles, volume. A bar at the bottom of the main window also
  has the main controls, to go on browsing meanwhile. The TV gets the video from the computer, which must stay on.
  The next episode plays on the same TV, also if it closed its player at the end of the one before
- **Keyboard / remote**: arrows move, Enter (OK) opens, Escape or Backspace goes back
- **TV mode**: larger text, full screen, and videos open full screen (remembered at next start).
  F11 or Alt+Enter switches it on or off, Escape leaves it
- **Settings**: the language (English by default, or French) and the site's domain. By default it is the one announced on
  [fstream.info](https://fstream.info/), read at each start. *Refresh* reads it again, and
  entering another domain replaces it (it is then no longer read at start). The anime side does the same
  with the domain that [french-manga.net](https://french-manga.net) leads to
- **Themes**: the *Display* section of the settings has five themes for each side: Midnight, Graphite, Slate and
  Sand for Stream; Jade, Sakura, Lavender and Sage for Anime; Honey, Peach, Sky and Candy for Children; and
  Charcoal, a gray-black, for all. Each profile has its own, and the
  windows of the videos follow it. The Android TV app has the same ones
- **Profiles**: the round button at the top right switches to another profile or adds one, and
  *Settings* changes the name or the icon of the current one, or deletes it. The 20 icons are
  drawn by `scripts/profile-icons.js`. Each has its own settings, favorites, *Watching* list and positions to resume.
  Only the domains of the sites and the data folder are shared
- **Audio**: films play in French, or in their original version if chosen in *Settings*, when they
  have it. Series follow the version chosen above the episodes
- **Players**: films and series play from Vidzy, then from Uqload, VOE or Filemoon if that fails; anime from Vidzy, then
  Luluvid, or for Anime-Sama from Vidmoly, then VOE or Uqload. The *Playback*
  section of the settings changes the order or turns one off. The *Player* section, common to all the sides, can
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

Videos play from **Vidzy**, **Uqload**, **VOE** or **Filemoon**, and the anime from **Vidzy** or **Luluvid**
on French-Manga, and **Vidmoly**, **VOE** or **Uqload** on Anime-Sama.
VOE hides the details of its video in its page, and Filemoon gives them when asked (`/api/stream`). The sites'
other players, such as dood or premium, are not supported.

### How it works

`film_api.php?id=<ID>` on the site gives the pages of the players (`ep-data.php` for the episodes,
`manga_episodes_api.php` on the anime site), and these contain the address of the video, an HLS playlist. `gui/relay.js` hands it to the player from a
local address: it adds what the servers ask for (a signature on every address for Vidzy, a `Referer`
for Uqload), chooses the best picture and the sound, and loads ahead.

Anime-Sama has no such lists: `gui/anime-sama.js` reads the seasons, the episodes and their players in its pages
(`AnimeSama.kt` in the Android TV app).

For Okoo, the pages of france.tv/enfants list the programmes, the Yatta API of France Télévisions their episodes,
and its player API gives the HLS address of each one, asked as Safari on iOS, with a service that signs it. Its
pieces are encrypted with AES-128, whose key is given with them (there is no DRM): the app's player reads them as
they are, and `gui/relay.js` deciphers them for a TV. The titles with DRM are left out.

| File | |
|------|--|
| `gui/main.js` | Main process: the windows, and the messages between them |
| `gui/index.html` | Main window: lists, search, favorites, profiles, settings |
| `gui/player.html`, `player.js` | Window of a video |
| `gui/parental.js` | Rules of the parental code, as in `Parental.kt` of the Android TV app |
| `gui/okoo.js` | The lists, seasons and episodes of Okoo, for the Children side (`Okoo.kt` in the Android TV app) |
| `gui/transmux.js` | Turns Okoo's pieces into MP4 for a TV with Chromecast, with [mux.js](https://github.com/videojs/mux.js) (`gui/vendor`) |
| `gui/anime-sama.js` | Reads the lists, seasons and episodes of Anime-Sama |
| `gui/source.js`, `relay.js`, `sound.js` | Find the video, relay it, choose its sound |
| `gui/cast.js` | Finds the TVs and controls them |
| `gui/data.js` | Data folder and settings file |
| `gui/messages.js` | Texts, in English and French |
| `gui/themes.js` | Colors of the themes, to keep the same as in `Theme.kt` of the Android TV app |
| `scripts/build.js` | Makes the app for macOS, Windows or Linux |

## Android TV app

`android/` holds a native app for Android TV and Google TV (Android 8 or newer). It finds the
videos itself and plays them with Media3. It has
the lists, the search and the episodes, and plays videos from Vidzy, then from Uqload, VOE or
Filemoon, or Luluvid for the anime, if that fails; those of Anime-Sama play from Vidmoly, then from VOE or Uqload. It has the same three sides: choose the name at the top left to go to another one, Children having the same titles of Okoo. The settings have the same parental code to keep it on Children.

The films and series can be sorted by newest, top rated or most watched, with the row above the
posters, and filtered by genre, or by country for the films. The anime and
their search have a row for each source, French-Manga and Anime-Sama; the settings can turn one off.

In a video, left and right skip 10 seconds, or more when held, and OK shows the controls, with the
audio and subtitles. An unfinished video resumes where it was left. A bar shows
how much of a film or an episode was played, and ✓ those played to the end.

*Watching* lists the films and series started in the last 15 days, or 5 or 30 as chosen in the settings. A
series opens at the season and episode played last.

The round button at the top right switches to another profile or adds one. Each has its own settings, favorites, *Watching* list and positions to
resume; only the addresses of the sites are shared.

The star next to the subtitles adds the film or season to the favorites, or removes it, and the button next to it switches to another player that has the video. The settings have the language, the theme, the audio of the films, the
default order, an option to show details of the selected title, one to hide the films watched to the end, the player to try first (for each source of anime), the automatic backup, the site address and a reset of the favorites. Favorites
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

## License

MIT

## Disclaimer

This project is for educational purposes only. Users are responsible for ensuring
they have the right to access and stream any content.