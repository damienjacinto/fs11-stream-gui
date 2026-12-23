package io.github.damienjacinto.fs11

import android.app.Application
import android.content.Context

internal const val TAG = "FS11"

class Fs11App : Application() {
    val currentSite by lazy { CurrentSite(getSharedPreferences("settings", MODE_PRIVATE), WebHttp) }
}

val Context.currentSite: CurrentSite get() = (applicationContext as Fs11App).currentSite
