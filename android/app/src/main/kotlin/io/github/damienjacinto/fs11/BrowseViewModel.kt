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
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class BrowseViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as Fs11App
    private val settings get() = app.settings // of the current profile
    private val orders = mutableStateMapOf<Category, Order>()
    private val filters = mutableStateMapOf<Category, Filter>()
    private val listsOrder = mutableMapOf<Side, Order>() // the default one when those of each side were made
    private val categories get() = Category.entries.filter { it.side == app.side }
    private var shownSide: Side? = null
    private var lists by mutableStateOf(emptyMap<Category, TitleList>())

    private fun newList(category: Category): TitleList {
        val order = order(category)
        val filter = filter(category)
        val label = listOfNotNull(category, filter).joinToString(" ")
        return TitleList("$label by $order", viewModelScope, app.catalog(category), ::keep) { page -> titles(category, filter, order, page) }
    }

    fun list(category: Category): TitleList = lists.getValue(category)

    /** Not the films watched to the end, if so set. */
    private fun keep(title: Title) = !settings.hideSeen || title.isSeries || !app.progress.isSeen(videoKey(title.id, null))

    /** The sources of anime are in the same tab: they have the same order and filter. */
    private fun together(category: Category) = if (category.isAnime) ANIME_SOURCES else listOf(category)

    /** How this list is sorted: as chosen for it, until the app is closed, or by default. */
    fun order(category: Category): Order = orders[category] ?: settings.defaultOrder

    fun sort(category: Category, order: Order) {
        for (each in together(category)) orders[each] = order
        reload(category)
    }

    /** The only genre or country this list shows, until the app is closed, or null for all. */
    fun filter(category: Category): Filter? = filters[category]

    fun filter(category: Category, filter: Filter?) {
        for (each in together(category)) if (filter == null) filters.remove(each) else filters[each] = filter
        reload(category)
    }

    private fun reload(category: Category) {
        for (each in together(category)) list(each).cancel()
        lists = lists + together(category).associateWith(::newList)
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
        if (listsOrder[app.side] != settings.defaultOrder) reloadLists()
        if (shownSide == app.side) return
        shownSide = app.side
        query.clearText()
        search()
    }

    private fun reloadLists() {
        listsOrder[app.side] = settings.defaultOrder
        for (category in categories) lists[category]?.cancel()
        lists = lists + categories.associateWith(::newList)
    }

    val query = TextFieldState()

    /**
     * Null until there is something to search for. The anime have one list for
     * each source that is on.
     */
    var results by mutableStateOf<Map<Category, TitleList>?>(null)
        private set
    private var searched: Any? = null // what the results are for

    init {
        showSide()
        // The films watched to the end are now left out, or back
        viewModelScope.launch {
            snapshotFlow { settings.hideSeen }.drop(1).collect {
                reloadLists()
                searched = null
                search()
            }
        }
        // Search once the user stops typing
        viewModelScope.launch {
            snapshotFlow { query.text.toString() to settings.sources }.collectLatest {
                delay(TYPING_PAUSE)
                search()
            }
        }
    }

    /** Search for [query] now. */
    fun search() {
        val wanted = query.text.trim().toString()
        val sources = when (app.side) {
            Side.STREAM -> listOf(Category.FILMS)
            Side.ANIME -> settings.sources
            Side.CHILDREN -> listOf(Category.CHILDREN_FILMS)
        }
        val search = wanted to sources
        if (search == searched) return
        searched = search
        results?.values?.forEach(TitleList::cancel)
        results = if (wanted.length < MIN_LENGTH) null else {
            sources.associateWith { source ->
                TitleList("Search $source", viewModelScope, app.catalog(source), ::keep) { page -> search(wanted, page) }.also { it.loadMore() }
            }
        }
    }

    /** Start over: the site is at another address. */
    fun reload() {
        reloadLists()
        results?.values?.forEach(TitleList::cancel)
        results = null
        searched = null
        search()
    }

    private companion object {
        const val TYPING_PAUSE = 500L // ms
        const val MIN_LENGTH = 2 // the site finds nothing for less
    }
}
