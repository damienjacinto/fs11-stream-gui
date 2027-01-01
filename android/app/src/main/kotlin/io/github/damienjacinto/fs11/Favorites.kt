package io.github.damienjacinto.fs11

import android.content.SharedPreferences
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The films and seasons that the user keeps, the last added first. */
class Favorites(private val settings: SharedPreferences) {
    var titles by mutableStateOf(readTitles(settings.getString(KEY, null)))
        private set

    /** A whole anime or programme is there with any of its seasons. */
    operator fun contains(title: Title) = titles.any { it.id == title.id || (title.isWhole && it.seriesKey == title.id) }

    fun toggle(title: Title) {
        val others = titles.filter { it.id != title.id }
        val added = others.size == titles.size
        Log.i(TAG, "Favorite ${if (added) "added" else "removed"}: ${title.id}")
        save(if (added) listOf(title) + others else others)
    }

    fun clear() {
        Log.i(TAG, "Favorites reset: ${titles.size} removed")
        save(emptyList())
    }

    private fun save(new: List<Title>) {
        titles = new
        settings.edit { putString(KEY, writeTitles(new)) }
    }

    private companion object {
        const val KEY = "favorites"
    }
}

internal fun Title.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("poster", poster.orEmpty())
    .put("series", isSeries)
    .putOpt("part", part)

internal fun JSONObject.toTitle() =
    Title(
        getString("id"), optString("name"), optString("poster").ifEmpty { null }, optBoolean("series"),
        part = optString("part").ifEmpty { null },
    )

internal fun writeTitles(titles: List<Title>): String = JSONArray(titles.map { it.toJson() }).toString()

internal fun readTitles(text: String?): List<Title> = try {
    val saved = JSONArray(text ?: "[]")
    (0 until saved.length()).map { saved.getJSONObject(it).toTitle() }
} catch (e: JSONException) {
    Log.e(TAG, "Favorites not read", e)
    emptyList()
}
