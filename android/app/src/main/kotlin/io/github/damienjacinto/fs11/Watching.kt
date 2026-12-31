package io.github.damienjacinto.fs11

import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException

private const val DAY = 24 * 60 * 60_000L // ms

/**
 * A film or season, when a video of it was last started, and for a season which
 * episode, with its [label] if it has one.
 */
data class Watched(val title: Title, val at: Long, val version: Version? = null, val episode: Int? = null, val label: String? = null)

/** The films and series that the user started to watch, the last one first. A series is at its last season. */
class Watching(private val settings: SharedPreferences) {
    private var watched by mutableStateOf(readWatched(settings.getString(KEY, null)))

    /** Those started in the last [days]. */
    fun titles(days: Int, now: Long = System.currentTimeMillis()): List<Title> =
        watched.since(days, now).map { it.title }

    /** What was last watched of this film or season, if it is the last season watched. */
    operator fun get(title: Title): Watched? = watched.find { it.title.id == title.id }

    /** The season to go on with instead of [title], or itself. */
    fun current(title: Title): Title = watched.find { it.title.seriesKey == title.seriesKey }?.title ?: title

    /** [version], [episode] and its [label] are only for a season. */
    fun add(title: Title, version: Version? = null, episode: Int? = null, label: String? = null) {
        Log.i(TAG, "Watching: ${title.id}" + if (episode != null) " episode $episode" else "")
        watched = watched.with(Watched(title, System.currentTimeMillis(), version, episode, label))
        settings.edit { putString(KEY, writeWatched(watched)) }
    }

    companion object {
        /** The choices of the settings. */
        val DAYS = listOf(5, 15, 30)
        const val DEFAULT_DAYS = 15
        private const val KEY = "watching"
    }
}

internal fun List<Watched>.since(days: Int, now: Long) = filter { now - it.at < days * DAY }

/** Kept for the longest choice of the settings, so that choosing a longer time brings titles back. */
internal fun List<Watched>.with(new: Watched) =
    listOf(new) + filter { it.title.seriesKey != new.title.seriesKey }.since(Watching.DAYS.max(), new.at)

internal fun writeWatched(watched: List<Watched>): String =
    JSONArray(
        // Those that are null are left out
        watched.map {
            it.title.toJson().put("at", it.at).putOpt("version", it.version?.id).putOpt("episode", it.episode).putOpt("label", it.label)
        },
    ).toString()

internal fun readWatched(text: String?): List<Watched> = try {
    val saved = JSONArray(text ?: "[]")
    (0 until saved.length()).map { saved.getJSONObject(it) }.map { json ->
        val version = Version.entries.find { it.id == json.optString("version") }
        Watched(json.toTitle(), json.getLong("at"), version, json.optInt("episode").takeIf { it > 0 }, json.optString("label").ifEmpty { null })
    }.distinctBy { it.title.seriesKey } // the first versions kept each season
} catch (e: JSONException) {
    Log.e(TAG, "Watched titles not read", e)
    emptyList()
}
