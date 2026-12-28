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
    private val currentSite = application.currentSite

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
        loading = viewModelScope.launch {
            try {
                val site = currentSite.get()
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

    fun retry() {
        val title = season ?: return
        viewModelScope.launch {
            currentSite.forget()
            open(title)
        }
    }

    // The other seasons are a bonus: the episodes neither wait for them nor need them
    private fun loadSeasons(title: Title) {
        viewModelScope.launch {
            try {
                val site = currentSite.get()
                seasons = withContext(Dispatchers.IO) { site.seasons(title) }
                Log.i(TAG, "Series ${title.id}: ${seasons.size} seasons")
            } catch (e: IOException) {
                Log.e(TAG, "Series ${title.id}: no seasons", e)
            }
        }
    }
}
