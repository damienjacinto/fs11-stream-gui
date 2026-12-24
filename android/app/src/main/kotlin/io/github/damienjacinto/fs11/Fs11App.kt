package io.github.damienjacinto.fs11

import android.app.Application
import android.content.Context

internal const val TAG = "FS11"

class Fs11App : Application() {
    private val saved by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    val settings by lazy { Settings(saved) }
    val favorites by lazy { Favorites(saved) }
    val watching by lazy { Watching(saved) }
    val currentSite by lazy { CurrentSite(saved, WebHttp) }
    val details by lazy { DetailsCache(currentSite) }
    val progress by lazy { Progress(getSharedPreferences("progress", MODE_PRIVATE)) }
}

val Context.settings: Settings get() = (applicationContext as Fs11App).settings
val Context.favorites: Favorites get() = (applicationContext as Fs11App).favorites
val Context.watching: Watching get() = (applicationContext as Fs11App).watching
val Context.currentSite: CurrentSite get() = (applicationContext as Fs11App).currentSite
val Context.details: DetailsCache get() = (applicationContext as Fs11App).details
val Context.progress: Progress get() = (applicationContext as Fs11App).progress
