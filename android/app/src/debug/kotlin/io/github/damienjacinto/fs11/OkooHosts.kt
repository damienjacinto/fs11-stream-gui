package io.github.damienjacinto.fs11

import android.content.Context

/**
 * Debug builds only: a fake france.tv for the tests, when the "okoo-test" settings
 * have its address. `adb shell` can write it; the release builds have no such thing.
 */
internal fun okooHosts(context: Context): OkooHosts {
    val base = context.getSharedPreferences("okoo-test", Context.MODE_PRIVATE).getString("base", null) ?: return OkooHosts()
    return OkooHosts(site = "$base/www/", yatta = "$base/yatta", player = "$base/player")
}
