package io.github.damienjacinto.fs11

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Gives the details of titles, and keeps the latest ones. */
class DetailsCache(private val currentSite: CurrentSite) {
    private val known = LruCache<String, Details>(200)

    fun known(title: Title): Details? = known[title.id]

    suspend fun get(title: Title): Details = known(title) ?: run {
        val site = currentSite.get()
        withContext(Dispatchers.IO) { site.details(title.id) }.also { known.put(title.id, it) }
    }
}
