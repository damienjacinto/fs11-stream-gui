package io.github.damienjacinto.fs11

import android.app.Application
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class BrowseViewModel(application: Application) : AndroidViewModel(application) {
    private val currentSite = application.currentSite
    private var lists by mutableStateOf(newLists())

    private fun newLists() = Category.entries.associateWith { category ->
        TitleList(category.name, viewModelScope, currentSite) { page -> titles(category, page) }
    }

    fun list(category: Category): TitleList = lists.getValue(category)

    val query = TextFieldState()

    /** Null until there is something to search for. */
    var results by mutableStateOf<TitleList?>(null)
        private set
    private var searched = ""

    init {
        // Search once the user stops typing
        viewModelScope.launch {
            snapshotFlow { query.text.toString() }.collectLatest {
                delay(TYPING_PAUSE)
                search()
            }
        }
    }

    /** Search for [query] now. */
    fun search() {
        val wanted = query.text.trim().toString()
        if (wanted == searched) return
        searched = wanted
        results?.cancel()
        results = if (wanted.length < MIN_LENGTH) null else {
            TitleList("Search", viewModelScope, currentSite) { page -> search(wanted, page) }.also { it.loadMore() }
        }
    }

    /** Start over: the site is at another address. */
    fun reload() {
        lists.values.forEach { it.cancel() }
        lists = newLists()
        results?.cancel()
        results = null
        searched = ""
        search()
    }

    private companion object {
        const val TYPING_PAUSE = 500L // ms
        const val MIN_LENGTH = 2 // the site finds nothing for less
    }
}
