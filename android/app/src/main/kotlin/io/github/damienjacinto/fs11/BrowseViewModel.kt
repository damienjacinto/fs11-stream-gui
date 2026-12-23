package io.github.damienjacinto.fs11

import android.app.Application
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What is known of a list: the pages loaded so far, and what is happening. */
data class ListState(
    val titles: List<Title> = emptyList(),
    val page: Int = 0,
    val hasMore: Boolean = true,
    val loading: Boolean = false,
    val failed: Boolean = false,
)

class BrowseViewModel(application: Application) : AndroidViewModel(application) {
    private val lists = mutableStateMapOf<Category, ListState>()

    fun list(category: Category): ListState = lists[category] ?: ListState()

    /** Load the next page, unless there is none or the last attempt failed: see [retry]. */
    fun loadMore(category: Category) {
        val list = list(category)
        if (list.loading || list.failed || !list.hasMore) return
        lists[category] = list.copy(loading = true)
        viewModelScope.launch {
            lists[category] = try {
                val site = getApplication<Application>().currentSite.get()
                val next = withContext(Dispatchers.IO) { site.titles(category, list.page + 1) }
                Log.i(TAG, "$category page ${list.page + 1}: ${next.titles.size} titles, more=${next.hasMore}")
                // Titles can move to the next page between two requests
                val titles = (list.titles + next.titles).distinctBy { it.id }
                ListState(titles, list.page + 1, next.hasMore)
            } catch (e: IOException) {
                Log.e(TAG, "$category page ${list.page + 1} failed", e)
                list.copy(failed = true)
            }
        }
    }

    fun retry(category: Category) {
        viewModelScope.launch {
            getApplication<Application>().currentSite.forget()
            lists[category] = list(category).copy(failed = false)
            loadMore(category)
        }
    }
}
