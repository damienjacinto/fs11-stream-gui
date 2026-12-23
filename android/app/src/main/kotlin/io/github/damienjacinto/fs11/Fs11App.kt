package io.github.damienjacinto.fs11

import android.app.Application
import android.content.Context

internal const val TAG = "FS11"

class Fs11App : Application() {
    val currentSite by lazy { CurrentSite(getSharedPreferences("settings", MODE_PRIVATE), WebHttp) }
    val progress by lazy { Progress(getSharedPreferences("progress", MODE_PRIVATE)) }
}

val Context.currentSite: CurrentSite get() = (applicationContext as Fs11App).currentSite
val Context.progress: Progress get() = (applicationContext as Fs11App).progress
