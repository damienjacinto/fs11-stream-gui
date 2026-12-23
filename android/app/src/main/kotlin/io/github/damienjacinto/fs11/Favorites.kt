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

    operator fun contains(title: Title) = titles.any { it.id == title.id }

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

internal fun writeTitles(titles: List<Title>): String = JSONArray(
    titles.map { title ->
        JSONObject()
            .put("id", title.id)
            .put("name", title.name)
            .put("poster", title.poster.orEmpty())
            .put("series", title.isSeries)
    },
).toString()

internal fun readTitles(text: String?): List<Title> = try {
    val saved = JSONArray(text ?: "[]")
    (0 until saved.length()).map { index ->
        val title = saved.getJSONObject(index)
        val poster = title.optString("poster").ifEmpty { null }
        Title(title.getString("id"), title.optString("name"), poster, title.optBoolean("series"))
    }
} catch (e: JSONException) {
    Log.e(TAG, "Favorites not read", e)
    emptyList()
}
