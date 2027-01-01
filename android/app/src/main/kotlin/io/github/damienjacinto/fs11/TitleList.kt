package io.github.damienjacinto.fs11

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A list of titles, loaded one page at a time with [fetch], of which it has those to [keep]. */
class TitleList(
    private val label: String,
    private val scope: CoroutineScope,
    private val source: CatalogSource,
    private val keep: (Title) -> Boolean = { true },
    private val fetch: Catalog.(page: Int) -> TitlePage,
) {
    var titles by mutableStateOf(emptyList<Title>())
        private set
    var hasMore by mutableStateOf(true)
        private set
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    private var page = 0
    private var job: Job? = null

    /** Load the next page, unless there is none or the last attempt failed: see [retry]. */
    fun loadMore() {
        if (loading || failed || !hasMore) return
        loading = true
        job = scope.launch {
            try {
                val site = source.get()
                // A page can have none to keep: the screen would not ask for more
                var tries = 0
                do {
                    val next = withContext(Dispatchers.IO) { site.fetch(page + 1) }
                    page++
                    Log.i(TAG, "$label page $page: ${next.titles.size} titles, more=${next.hasMore}")
                    val before = titles.size
                    // Titles can move to the next page between two requests
                    titles = (titles + next.titles.filter(keep)).distinctBy { it.id }
                    hasMore = next.hasMore
                } while (titles.size == before && hasMore && ++tries < MAX_EMPTY_PAGES)
            } catch (e: IOException) {
                Log.e(TAG, "$label page ${page + 1} failed", e)
                failed = true
            }
            loading = false
        }
    }

    fun retry() {
        scope.launch {
            source.forget()
            failed = false
            loadMore()
        }
    }

    fun cancel() {
        job?.cancel()
    }
}

/** Pages in a row with nothing to keep before it waits to be asked again. */
private const val MAX_EMPTY_PAGES = 5
