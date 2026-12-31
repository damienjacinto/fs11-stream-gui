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

/** A list of titles, loaded one page at a time with [fetch]. */
class TitleList(
    private val label: String,
    private val scope: CoroutineScope,
    private val source: CatalogSource,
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
                val next = withContext(Dispatchers.IO) { site.fetch(page + 1) }
                page++
                Log.i(TAG, "$label page $page: ${next.titles.size} titles, more=${next.hasMore}")
                // Titles can move to the next page between two requests
                titles = (titles + next.titles).distinctBy { it.id }
                hasMore = next.hasMore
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
