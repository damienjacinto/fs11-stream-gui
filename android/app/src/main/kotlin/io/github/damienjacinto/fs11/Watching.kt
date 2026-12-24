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

/** A film or season, and when a video of it was last started. */
data class Watched(val title: Title, val at: Long)

/** The films and seasons that the user started to watch, the last one first. */
class Watching(private val settings: SharedPreferences) {
    private var watched by mutableStateOf(readWatched(settings.getString(KEY, null)))

    /** Those started in the last [days]. */
    fun titles(days: Int, now: Long = System.currentTimeMillis()): List<Title> =
        watched.since(days, now).map { it.title }

    fun add(title: Title, now: Long = System.currentTimeMillis()) {
        Log.i(TAG, "Watching: ${title.id}")
        watched = watched.with(title, now)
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
internal fun List<Watched>.with(title: Title, now: Long) =
    listOf(Watched(title, now)) + filter { it.title.id != title.id }.since(Watching.DAYS.max(), now)

internal fun writeWatched(watched: List<Watched>): String =
    JSONArray(watched.map { it.title.toJson().put("at", it.at) }).toString()

internal fun readWatched(text: String?): List<Watched> = try {
    val saved = JSONArray(text ?: "[]")
    (0 until saved.length()).map { saved.getJSONObject(it) }.map { Watched(it.toTitle(), it.getLong("at")) }
} catch (e: JSONException) {
    Log.e(TAG, "Watched titles not read", e)
    emptyList()
}
