package io.github.damienjacinto.fs11

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistParserFactory
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist.Rendition
import androidx.media3.exoplayer.hls.playlist.HlsPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParserFactory
import androidx.media3.exoplayer.upstream.ParsingLoadable

/**
 * Makes the player's menus show the names of the tracks, like "French
 * (Canadien)". They only do so for tracks without a language: with one, a video
 * with three kinds of French has "French" three times.
 *
 * As the player then cannot tell the languages, this also makes [audio] the
 * default. The anime have the subtitles apart from the picture, off or with any
 * language as the default: with [ownSubtitles], they are French for the original
 * version, and off otherwise.
 */
@UnstableApi
class TrackNames(private val audio: Audio, private val ownSubtitles: Boolean) : HlsPlaylistParserFactory {
    private val factory = DefaultHlsPlaylistParserFactory()

    override fun createPlaylistParser() = ParsingLoadable.Parser<HlsPlaylist> { uri, input ->
        val playlist = factory.createPlaylistParser().parse(uri, input)
        if (playlist is HlsMultivariantPlaylist) withNames(playlist) else playlist
    }

    override fun createPlaylistParser(main: HlsMultivariantPlaylist, previous: HlsMediaPlaylist?) =
        factory.createPlaylistParser(main, previous)

    private fun withNames(playlist: HlsMultivariantPlaylist) = with(playlist) {
        HlsMultivariantPlaylist(
            baseUri, tags, variants, videos, withNames(withDefault(audios)), withNames(if (ownSubtitles) withFrench(subtitles) else subtitles), closedCaptions,
            muxedAudioFormat, muxedCaptionFormats, hasIndependentSegments, variableDefinitions,
            sessionKeyDrmInitData, contentSteeringInfo,
        )
    }

    private fun withDefault(tracks: List<Rendition>): List<Rendition> {
        val described = tracks.map {
            AudioTrack(it.name, it.format.language, it.format.selectionFlags and C.SELECTION_FLAG_DEFAULT != 0)
        }
        // Each quality can have its own group, with the same names
        val chosen = chooseTrack(described, audio)?.let { described[it].name } ?: return tracks
        return tracks.map { it.asDefault(it.name == chosen) }
    }

    private fun withFrench(subtitles: List<Rendition>): List<Rendition> {
        val all = subtitles.filter { it.format.language?.startsWith("fr") == true && audio == Audio.ORIGINAL }
        val french = all.find { !it.isForced } ?: all.firstOrNull()
        return subtitles.map { it.asDefault(it == french) }
    }

    /** Only for some of the lines. */
    private val Rendition.isForced
        get() = format.selectionFlags and C.SELECTION_FLAG_FORCED != 0 || name.contains("forced", ignoreCase = true)

    private fun Rendition.asDefault(isDefault: Boolean): Rendition {
        val others = format.selectionFlags and C.SELECTION_FLAG_DEFAULT.inv()
        val flags = if (isDefault) others or C.SELECTION_FLAG_DEFAULT else others
        return Rendition(url, format.buildUpon().setSelectionFlags(flags).build(), groupId, name, stableRenditionId)
    }

    private fun withNames(tracks: List<Rendition>): List<Rendition> =
        tracks.zip(numberDuplicates(tracks.map { it.name })) { track, name ->
            if (name.isBlank()) return@zip track
            // The names by language must go too, or have to include this one
            val format = track.format.buildUpon().setLanguage(null).setLabels(emptyList()).setLabel(name).build()
            Rendition(track.url, format, track.groupId, track.name, track.stableRenditionId)
        }
}

/** Tells apart names used several times: "English", "English (2)"… */
internal fun numberDuplicates(names: List<String>): List<String> {
    val seen = mutableMapOf<String, Int>()
    return names.map { name ->
        val count = seen.merge(name, 1, Int::plus)
        if (count == 1 || name.isBlank()) name else "$name ($count)"
    }
}
