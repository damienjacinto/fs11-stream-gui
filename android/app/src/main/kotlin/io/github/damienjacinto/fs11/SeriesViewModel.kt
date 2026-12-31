package io.github.damienjacinto.fs11

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SeriesViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application

    /** The season on screen. */
    var season by mutableStateOf<Title?>(null)
        private set

    /** All the seasons of the series, once known. */
    var seasons by mutableStateOf(emptyList<Title>())
        private set

    /** The episodes of [season] by version, or null while they load. */
    var episodes by mutableStateOf<Map<Version, List<Episode>>?>(null)
        private set
    var failed by mutableStateOf(false)
        private set

    /** The version chosen, kept from season to season. */
    var version by mutableStateOf(Version.VF)

    /** The season and the number of the episode started from here. */
    var played: Pair<Title, Int>? = null

    /** Changes to show the screen afresh, on the last episode watched. */
    var visit by mutableIntStateOf(0)
    private var loading: Job? = null

    fun open(title: Title) {
        season = title
        episodes = null
        failed = false
        loading?.cancel()
        if (title.isWholeAnime) {
            loading = viewModelScope.launch { openFirstSeason(title) }
            return
        }
        loading = viewModelScope.launch {
            try {
                val site = app.catalogOf(title).get()
                val found = withContext(Dispatchers.IO) { site.episodes(title.id) }
                Log.i(TAG, "Series ${title.id}: ${found.map { (version, list) -> "$version=${list.size}" }}")
                episodes = found
            } catch (e: IOException) {
                Log.e(TAG, "Series ${title.id}: no episodes", e)
                failed = true
            }
        }
        if (seasons.isEmpty()) loadSeasons(title)
    }

    private suspend fun openFirstSeason(anime: Title) {
        try {
            val site = app.catalogOf(anime).get()
            seasons = withContext(Dispatchers.IO) { site.seasons(anime) }
            Log.i(TAG, "Anime ${anime.id}: ${seasons.size} seasons")
        } catch (e: IOException) {
            Log.e(TAG, "Anime ${anime.id}: no seasons", e)
            failed = true
            return
        }
        val first = seasons.firstOrNull()
        if (first == null) episodes = emptyMap() else open(first)
    }

    fun retry() {
        val title = season ?: return
        viewModelScope.launch {
            app.catalogOf(title).forget()
            open(title)
        }
    }

    // The other seasons are a bonus: the episodes neither wait for them nor need them
    private fun loadSeasons(title: Title) {
        viewModelScope.launch {
            try {
                val site = app.catalogOf(title).get()
                seasons = withContext(Dispatchers.IO) { site.seasons(title) }
                Log.i(TAG, "Series ${title.id}: ${seasons.size} seasons")
            } catch (e: IOException) {
                Log.e(TAG, "Series ${title.id}: no seasons", e)
            }
        }
    }
}
