package io.github.damienjacinto.fs11

/** The sound to start a video with, if it has it. */
enum class Audio(val label: Int) {
    FRENCH(R.string.audio_french),
    ORIGINAL(R.string.audio_original),
}

/** What the playlist of a video says about one of its sound tracks. */
data class AudioTrack(val name: String, val language: String?, val isDefault: Boolean)

// The names are like "VF", "VFF : French", "French (Canadien)", "VO" or "[Original]"
private val ORIGINAL_NAME = Regex("""\b(VO|original)\b""", RegexOption.IGNORE_CASE)
private val FRENCH_NAME = Regex("""\b(VF[FQI]?|french|fran[cç]ais)\b""", RegexOption.IGNORE_CASE)
private val NO_LANGUAGE = setOf(null, "", "und", "mul", "mis", "zxx")

/** The index of the track to play, or null for the one that the site plays by default. */
internal fun chooseTrack(tracks: List<AudioTrack>, audio: Audio): Int? {
    fun isFrench(track: AudioTrack) =
        if (track.language in NO_LANGUAGE) FRENCH_NAME in track.name else track.language?.substringBefore('-') in FRENCH_CODES

    fun find(matches: (AudioTrack) -> Boolean): Int? {
        val found = tracks.indices.filter { matches(tracks[it]) }
        return found.firstOrNull { tracks[it].isDefault } ?: found.firstOrNull()
    }

    return when (audio) {
        Audio.FRENCH -> find(::isFrench)
        // A track without a name or language could be anything
        Audio.ORIGINAL -> find { ORIGINAL_NAME in it.name } ?: find { it.language !in NO_LANGUAGE && !isFrench(it) }
    }
}

private val FRENCH_CODES = setOf("fr", "fre", "fra")
