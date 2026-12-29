package io.github.damienjacinto.fs11

import android.app.Application
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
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
    private val app = application as Fs11App
    private val currentSite get() = app.currentSite // of this side
    private val settings get() = app.settings // of the current profile
    private val orders = mutableStateMapOf<Category, Order>()
    private val filters = mutableStateMapOf<Category, Filter>()
    private val listsOrder = mutableMapOf<Boolean, Order>() // the default one when those of each side were made
    private val categories get() = Category.entries.filter { it.isAnime == app.isAnime }
    private var shownSide: Boolean? = null
    private var lists by mutableStateOf(emptyMap<Category, TitleList>())

    private fun newList(category: Category): TitleList {
        val order = order(category)
        val filter = filter(category)
        val label = listOfNotNull(category, filter).joinToString(" ")
        return TitleList("$label by $order", viewModelScope, currentSite) { page -> titles(category, filter, order, page) }
    }

    fun list(category: Category): TitleList = lists.getValue(category)

    /** How this list is sorted: as chosen for it, until the app is closed, or by default. */
    fun order(category: Category): Order = orders[category] ?: settings.defaultOrder

    fun sort(category: Category, order: Order) {
        orders[category] = order
        reload(category)
    }

    /** The only genre or country this list shows, until the app is closed, or null for all. */
    fun filter(category: Category): Filter? = filters[category]

    fun filter(category: Category, filter: Filter?) {
        if (filter == null) filters.remove(category) else filters[category] = filter
        reload(category)
    }

    private fun reload(category: Category) {
        list(category).cancel()
        lists = lists + (category to newList(category))
    }

    /** Sort every list this way, now and when the app starts. */
    fun sortByDefault(order: Order) {
        settings.choose(order)
        orders -= categories
        reloadLists()
    }

    /** Another profile is using the app: forget what this one chose and searched for. */
    fun startOver() {
        // Keep the lists already loaded if they are the same
        if (orders.isNotEmpty() || filters.isNotEmpty()) listsOrder.clear()
        orders.clear()
        filters.clear()
        shownSide = null
        showSide()
    }

    /** The user is now on this side of the app: its lists may have to change, and the search starts over. */
    fun showSide() {
        if (listsOrder[app.isAnime] != settings.defaultOrder) reloadLists()
        if (shownSide == app.isAnime) return
        shownSide = app.isAnime
        query.clearText()
        search()
    }

    private fun reloadLists() {
        listsOrder[app.isAnime] = settings.defaultOrder
        for (category in categories) lists[category]?.cancel()
        lists = lists + categories.associateWith(::newList)
    }

    val query = TextFieldState()

    /** Null until there is something to search for. */
    var results by mutableStateOf<TitleList?>(null)
        private set
    private var searched = ""

    init {
        showSide()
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
