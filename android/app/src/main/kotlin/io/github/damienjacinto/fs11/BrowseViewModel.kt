package io.github.damienjacinto.fs11

import android.app.Application
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
    private val settings = application.settings
    private val orders = mutableStateMapOf<Category, Order>()
    private val genres = mutableStateMapOf<Category, Genre>()
    private var lists by mutableStateOf(Category.entries.associateWith(::newList))

    private fun newList(category: Category): TitleList {
        val order = order(category)
        val genre = genre(category)
        val label = listOfNotNull(category, genre).joinToString(" ")
        return TitleList("$label by $order", viewModelScope, currentSite) { page -> titles(category, genre, order, page) }
    }

    fun list(category: Category): TitleList = lists.getValue(category)

    /** How this list is sorted: as chosen for it, until the app is closed, or by default. */
    fun order(category: Category): Order = orders[category] ?: settings.defaultOrder

    fun sort(category: Category, order: Order) {
        orders[category] = order
        reload(category)
    }

    /** The only genre this list shows, until the app is closed, or null for all. */
    fun genre(category: Category): Genre? = genres[category]

    fun filter(category: Category, genre: Genre?) {
        if (genre == null) genres.remove(category) else genres[category] = genre
        reload(category)
    }

    private fun reload(category: Category) {
        list(category).cancel()
        lists = lists + (category to newList(category))
    }

    /** Sort every list this way, now and when the app starts. */
    fun sortByDefault(order: Order) {
        settings.choose(order)
        orders.clear()
        reloadLists()
    }

    private fun reloadLists() {
        lists.values.forEach { it.cancel() }
        lists = Category.entries.associateWith(::newList)
    }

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
        reloadLists()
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
