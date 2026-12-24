"""
Streamlink plugin for fs11.site (French Stream).

fs11.site is a French movie/TV-series site. Its movie pages load players
through a JSON API:

    GET https://fs11.site/engine/ajax/film_api.php?id=<NEWSID>

which returns embed URLs per provider (vidzy, uqload, dood, voe, filmoon)
and per version (default / vostfr / vff / vfq).

Series pages (one per season) have no players there. Their episodes come from:

    GET https://fs11.site/ep-data.php?id=<NEWSID>

which returns embed URLs per version (vf / vostfr / vo), episode number and
provider.

The **Vidzy** embeds are plain, accessible pages containing the signed HLS
master playlist directly:

    var SRC="https://u14.vidzy.org/hls/<ID>/master.m3u8?s=<TOK>&e=<EXP>";

The master playlist and every rendition/segment are *signed*: they require
the ``?s=<TOK>&e=<EXP>`` query params, otherwise the CDN returns 403.
Streamlink's built-in HLS reader drops those params when resolving relative
URIs, so this plugin installs a custom M3U8 parser / HLS stream that
re-applies the signing params to every URL it produces.

Install (Streamlink 8.x does not auto-load ~/.streamlink/plugins):
    mkdir -p ~/.streamlink/plugins
    cp plugins/fs11.py ~/.streamlink/plugins/fs11.py

Usage:
    streamlink --plugin-dir <dir> "https://fs11.site/15141140-x.html" best
    streamlink --plugin-dir <dir> "https://fs11.site/15141140" best   # bare newsid

    streamlink --plugin-dir <dir> --fs11-episode 3 "https://fs11.site/15141697" best

The site changes domain now and then (the current one is on https://fstream.info).
fs<NUMBER>.<TLD> domains are recognised; for any other one, use the fs11 scheme:
    streamlink --plugin-dir <dir> "fs11://other-domain.example/15141697" best

Plugin options:
    --fs11-version   films: default|vostfr|vff|vfq, series: default|vf|vostfr|vo
    --fs11-episode   episode number, for series (default: first available)
    --fs11-provider  auto, or the providers to try, in order: vidzy,uqload

Only vidzy and uqload can be played: the others are protected against bots or
hide their video address.
"""

from __future__ import annotations

import json
import re
import string
from typing import ClassVar
from urllib.parse import parse_qsl, urlparse

from streamlink.exceptions import NoStreamsError, StreamError
from streamlink.plugin import Plugin, PluginError, pluginargument, pluginmatcher
from streamlink.stream.hls import (
    HLSPlaylist,
    HLSStream,
    HLSStreamWorker,
    HLSStreamWriter,
    M3U8Parser,
)
from streamlink.utils.url import update_qsd


# Query params that carry the CDN signature (token + expiry)
SIGN_PARAMS = ("s", "e")


@pluginmatcher(
    re.compile(
        r"(?:https?://(?:\w+\.)?fs\d+\.[a-z]+|fs11://(?:[a-z0-9-]+\.)+[a-z0-9-]+)/"
        r"(?:(?P<id>\d+)-[^/]+\.html"  # full slug page: 15141140-klara-et-le-soleil.html
        r"|index\.php\?newsid=(?P<id2>\d+)"  # newsid link: index.php?newsid=15141140
        r"|(?P<id3>\d+))"  # bare newsid: 15141140
        r"(?:[/?&].*)?$",
        re.IGNORECASE,
    ),
)
@pluginargument(
    "version",
    metavar="VERSION",
    default="default",
    help="Player version to use. Films: default, vostfr, vff (VFQ), vfq (VFF). Series: default, vf, vostfr, vo.",
)
@pluginargument(
    "episode",
    type=int,
    metavar="NUMBER",
    help="Episode number to play, for series. Default: the first available episode.",
)
@pluginargument(
    "provider",
    metavar="PROVIDER",
    default="auto",
    help="Embed providers to try, in order and separated by commas (vidzy, uqload). Default: auto, all of them.",
)
@pluginargument(
    "audio",
    choices=["french", "original"],
    help="Sound to play if the video has it. Default: the one in the language of the system.",
)
class Fs11(Plugin):
    """fs11.site film or series page: resolve the Vidzy HLS stream."""

    API_PATH = "/engine/ajax/film_api.php"
    EPISODES_PATH = "/ep-data.php"

    # Series version preference order for "default"
    SERIES_VERSIONS: ClassVar[list[str]] = ["vf", "vostfr", "vo"]

    # Provider preference order for "auto" (dood/voe/filmoon cannot be played,
    # see _resolve_provider)
    PROVIDER_ORDER: ClassVar[list[str]] = ["vidzy", "uqload", "dood", "voe", "filmoon"]

    # Vidzy embed page: var SRC="https:\/\/...\/master.m3u8?s=TOK&e=EXP";
    VIDZY_SRC_RE = re.compile(
        r"""SRC\s*=\s*"(https?:\\/\\/[^"]+?master\.m3u8[^"]*)"|\bSRC\s*=\s*"(https?://[^"]+?master\.m3u8[^"]*)\"""",
        re.IGNORECASE,
    )

    @property
    def _site(self) -> str:
        """Origin of the site, on whichever domain the given URL uses."""
        return f"https://{urlparse(self.url).netloc}"

    # Uqload embed page: a script packed as }('code',base,count,'words'.split('|')
    PACKED_RE = re.compile(r"}\('(.*?)',(\d+),\d+,'(.*?)'\.split\('\|'\)", re.DOTALL)
    UQLOAD_SRC_RE = re.compile(r"""file:\s*"(https?://[^"]+?\.m3u8[^"]*)\"""")

    def _get_streams(self):
        # The matcher captures the newsid under one of several group names
        # depending on the URL form (slug page, newsid link, or bare id).
        newsid = (
            self.match["id"]
            or self.match["id2"]
            or self.match["id3"]
        )
        version = (self.options.get("version") or "default").lower()
        audio = self.options.get("audio")
        if audio and not self.session.options.get("hls-audio-select"):
            # Read by AudioPlaylist
            self.session.set_option("hls-audio-select", [AUDIO_CODES[audio]])
        provider_pref = (self.options.get("provider") or "auto").lower()

        # 1. Fetch the player API; series have no players there
        players = self._fetch_json(self.API_PATH, newsid).get("players") or {}
        if not players:
            players = self._get_episode_players(newsid, version)
        else:
            if self.options.get("episode") is not None:
                self.logger.warning("Ignoring --fs11-episode: this title is a film")
            if audio == "original" and version == "default":
                # Some players have it as another video; the others as a sound track, or not at all
                version = "vostfr"

        self.logger.debug(f"Players available: {list(players.keys())}")

        # 2. Order providers by preference
        if provider_pref == "auto":
            order = [p for p in self.PROVIDER_ORDER if p in players]
            order += [p for p in players if p not in order]
        else:
            wanted = [p.strip() for p in provider_pref.split(",")]
            order = [p for p in wanted if p in players]

        # 3. Try each provider until one yields a stream
        for provider in order:
            entries = players[provider] or {}
            embed_url = entries.get(version) or entries.get("default")
            if not embed_url:
                continue

            self.logger.info(f"Trying {provider} ({version}): {embed_url}")
            try:
                streams = self._resolve_provider(provider, embed_url)
            except Exception as err:  # noqa: BLE001
                self.logger.error(f"{provider} failed: {err}")
                continue
            if streams:
                self.logger.info(f"Resolved streams via {provider}: {list(streams.keys())}")
                if self.options.get("episode") is None:
                    self._log_duration(streams)
                return streams

        self.logger.error("No playable stream found on any provider")
        return None

    def _log_duration(self, streams: dict):
        """Log how long the video is: the GUI needs it to know if a film was finished."""
        try:
            stream = streams.get("best") or list(streams.values())[-1]
            stream = getattr(stream, "substreams", [stream])[0]  # the picture, without the sound
            args = {k: v for k, v in stream.args.items() if k != "url"}
            playlist = self.session.http.get(stream.url, timeout=5, **args).text
            seconds = sum(float(s) for s in re.findall(r"^#EXTINF:([\d.]+)", playlist, re.MULTILINE))
            self.logger.info(f"Duration: {seconds:.0f} s")
        except Exception as err:  # noqa: BLE001
            self.logger.debug(f"Duration not known: {err}")

    def _fetch_json(self, path: str, newsid: str) -> dict:
        name = path.rsplit("/", 1)[-1]
        try:
            res = self.session.http.get(
                f"{self._site}{path}",
                params={"id": newsid},
                headers={
                    "Referer": f"{self._site}/{newsid}",
                    "X-Requested-With": "XMLHttpRequest",
                },
                exception=PluginError,
            )
            data = json.loads(res.text)
        except Exception as err:  # noqa: BLE001
            raise PluginError(f"Failed to fetch {name}: {err}") from err
        # PHP encodes an empty object as []
        return data if isinstance(data, dict) else {}

    def _get_episode_players(self, newsid: str, version: str) -> dict:
        """Return one episode's players, in the same shape as film_api.php."""
        data = self._fetch_json(self.EPISODES_PATH, newsid)
        available = {v: data[v] for v in self.SERIES_VERSIONS if data.get(v)}
        if not available:
            raise PluginError("No players found: this title has no film or episode links yet")

        if version == "default":
            versions = list(available)
        elif version in available:
            versions = [version]
        else:
            raise PluginError(f"Version {version!r} not available for this series (available: {', '.join(available)})")

        episode = self.options.get("episode")
        if episode is None:
            episode = min(int(number) for number in available[versions[0]])
            self.logger.info(f"No --fs11-episode given, using episode {episode}")

        for name in versions:
            embeds = available[name].get(str(episode))
            if embeds:
                self.logger.info(f"Series episode {episode} ({name})")
                return {provider: {"default": url} for provider, url in embeds.items()}

        numbers = sorted({int(number) for name in versions for number in available[name]})
        raise PluginError(f"Episode {episode} not available (available: {', '.join(map(str, numbers))})")

    def _resolve_provider(self, provider: str, embed_url: str):
        """Resolve a provider embed URL to a Streamlink stream."""
        if provider == "vidzy":
            return self._resolve_vidzy(embed_url)
        if provider == "uqload":
            return self._resolve_uqload(embed_url)

        # Other providers (dood/voe/filmoon) are anti-bot protected or hide
        # the video address. Return None so that the next one is tried.
        self.logger.debug(f"Skipping {provider} (anti-bot protected)")
        return None

    def _resolve_vidzy(self, embed_url: str):
        """Extract the signed HLS master playlist from a Vidzy embed page."""
        res = self.session.http.get(
            embed_url,
            headers={"Referer": f"{self._site}/"},
            exception=PluginError,
        )
        html = res.text

        m = self.VIDZY_SRC_RE.search(html)
        if not m:
            self.logger.debug("No SRC= master.m3u8 found in Vidzy embed")
            return None

        # The URL is JSON-escaped inside the page (https:\/\/...)
        src = (m.group(1) or m.group(2) or "").replace("\\/", "/")
        self.logger.info(f"Vidzy HLS master: {src}")

        # Hand the signed master playlist to a signing-aware HLS stream.
        # The custom parser re-applies ?s=..&e=.. to every rendition,
        # segment and key URL so the CDN doesn't return 403.
        try:
            return VidzyHLSStream.parse_variant_playlist(self.session, src)
        except NoStreamsError:
            self.logger.debug("Variant parse failed")
            return None

    def _resolve_uqload(self, embed_url: str):
        """Extract the HLS master playlist from a Uqload embed page."""
        html = self.session.http.get(
            embed_url,
            headers={"Referer": f"{self._site}/"},
            exception=PluginError,
        ).text
        for packed in self.PACKED_RE.finditer(html):
            m = self.UQLOAD_SRC_RE.search(self._unpack(packed[1], int(packed[2]), packed[3].split("|")))
            if m:
                self.logger.info(f"Uqload HLS master: {m[1]}")
                return AudioHLSStream.parse_variant_playlist(self.session, m[1], headers={"Referer": embed_url})
        self.logger.debug("No m3u8 found in Uqload embed")
        return None

    @staticmethod
    def _unpack(code: str, base: int, words: list[str]) -> str:
        """Put back the words of a packed script: each is replaced by its index in the given base."""
        digits = string.digits + string.ascii_lowercase + string.ascii_uppercase

        def word(match):
            index = 0
            for char in match[0]:
                digit = digits.find(char)
                if not 0 <= digit < base:
                    return match[0]
                index = index * base + digit
            return (words[index] if index < len(words) else "") or match[0]

        return re.sub(r"\b\w+\b", word, code)


AUDIO_CODES = {"french": "fs11-french", "original": "fs11-original"}

# The names are like "VF", "VFF : French", "French (Canadien)", "VO" or "[Original]"
ORIGINAL_NAME_RE = re.compile(r"\b(VO|original)\b", re.IGNORECASE)
FRENCH_NAME_RE = re.compile(r"\b(VF[FQI]?|french|fran[cç]ais)\b", re.IGNORECASE)
FRENCH_CODES = {"fr", "fre", "fra"}
NO_LANGUAGE = {"", "und", "mul", "mis", "zxx"}


def choose_audio(tracks: list, audio: str):
    """The sound track to play, or None if the video does not have the one asked for."""

    def language(track) -> str:
        return (track.language or "").lower().split("-")[0]

    def is_french(track) -> bool:
        if language(track) in NO_LANGUAGE:
            return bool(FRENCH_NAME_RE.search(track.name or ""))
        return language(track) in FRENCH_CODES

    if audio == "french":
        found = [track for track in tracks if is_french(track)]
    else:
        found = [track for track in tracks if ORIGINAL_NAME_RE.search(track.name or "")]
        # A track without a name or language could be anything
        found = found or [track for track in tracks if language(track) not in NO_LANGUAGE and not is_french(track)]
    return next((track for track in found if track.default), found[0] if found else None)


class AudioPlaylist(HLSPlaylist):
    """Playlist of one quality, that selects the sound asked for with --fs11-audio."""

    def get_external_audio(self, *, codes, **kwargs):
        audio = next((name for name, code in AUDIO_CODES.items() if code in codes), None)
        if not audio:
            return super().get_external_audio(codes=codes, **kwargs)
        tracks = [media for media in self.media if media.type == "AUDIO"]
        chosen = choose_audio(tracks, audio) or next((track for track in tracks if track.default), None)
        chosen = chosen or (tracks[0] if tracks else None)
        # Without an address, it is in the same file as the picture
        return [chosen] if chosen and chosen.uri else []


class AudioM3U8Parser(M3U8Parser):
    __playlist__ = AudioPlaylist


class AudioHLSStream(HLSStream):
    __parser__ = AudioM3U8Parser


class VidzyM3U8Parser(AudioM3U8Parser):
    """M3U8 parser that re-applies the master playlist's signing params.

    The master playlist URL carries ``?s=<TOK>&e=<EXP>``. Streamlink's stock
    parser resolves relative URIs with ``urljoin()``, which drops the query
    string, so every rendition/segment/key ends up unsigned -> 403. This
    subclass captures the signing params from the base URI and re-appends
    them to every resolved URI.
    """

    _sign_params: dict[str, str] = {}

    def __init__(self, base_uri=None):
        super().__init__(base_uri)
        # Capture the signing params from the master playlist URL
        if base_uri:
            query = dict(parse_qsl(urlparse(base_uri).query))
            self._sign_params = {k: v for k, v in query.items() if k in SIGN_PARAMS}

    def uri(self, uri: str) -> str:
        resolved = super().uri(uri)
        if self._sign_params and resolved and "://" in resolved:
            # Only sign http(s) URLs that don't already carry the params
            if not any(f"{k}=" in resolved for k in SIGN_PARAMS):
                resolved = update_qsd(resolved, self._sign_params)
        return resolved


class VidzyHLSStreamWorker(HLSStreamWorker):
    """Worker that signs the playlist URL before fetching it."""

    def _fetch_playlist(self):
        # Ensure the playlist URL itself is signed
        url = self.stream.url
        if getattr(self.stream, "_sign_params", None) and "://" in url:
            if not any(f"{k}=" in url for k in SIGN_PARAMS):
                url = update_qsd(url, self.stream._sign_params)

        res = self.session.http.get(
            url,
            exception=StreamError,
            retries=self.reload_attempts,
            **self.reader.request_params,
        )
        res.encoding = "utf-8"
        return res


class VidzyHLSStreamWriter(HLSStreamWriter):
    """Writer that signs segment / key / map URIs before fetching."""

    def _fetch(self, url: str, **request_params):
        if getattr(self.stream, "_sign_params", None) and "://" in url:
            if not any(f"{k}=" in url for k in SIGN_PARAMS):
                url = update_qsd(url, self.stream._sign_params)
        return super()._fetch(url, **request_params)


class VidzyHLSStream(HLSStream):
    """HLS stream for signed (vidzy) playlists.

    Uses a custom parser/worker/writer that re-apply the master playlist's
    ``?s=..&e=..`` signing params to every URL, preventing 403s from the CDN.
    """

    __parser__ = VidzyM3U8Parser

    def __init__(self, session, url, **kwargs):
        super().__init__(session, url, **kwargs)
        query = dict(parse_qsl(urlparse(url).query))
        self._sign_params = {k: v for k, v in query.items() if k in SIGN_PARAMS}

    def open(self):
        from streamlink.stream.hls import HLSStreamReader

        class _Reader(HLSStreamReader):
            __worker__ = VidzyHLSStreamWorker
            __writer__ = VidzyHLSStreamWriter

        reader = _Reader(self, name=self.name)
        reader.open()
        return reader


__plugin__ = Fs11