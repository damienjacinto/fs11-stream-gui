package io.github.damienjacinto.fs11

import android.app.Application
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit

internal const val TAG = "FS11"

class Fs11App : Application() {
    val profiles by lazy { Profiles(getSharedPreferences("profiles", MODE_PRIVATE)) }

    /** What the current profile keeps. */
    val kept: Kept get() = opened.value
    private val opened by lazy { mutableStateOf(Kept(profiles.current)) }

    // The same site for all the profiles
    val currentSite by lazy { CurrentSite(getSharedPreferences(FIRST_SETTINGS, MODE_PRIVATE), WebHttp) }
    val details by lazy { DetailsCache(currentSite) }

    inner class Kept(profile: Profile) {
        private val saved = savedSettings(profile)
        val settings = Settings(saved)
        val favorites = Favorites(saved)
        val watching = Watching(saved)
        val progress = Progress(savedProgress(profile))
    }

    private fun suffix(profile: Profile) = if (profile.id == Profile.FIRST.id) "" else "-${profile.id}"
    private fun savedSettings(profile: Profile) = getSharedPreferences(FIRST_SETTINGS + suffix(profile), MODE_PRIVATE)
    private fun savedProgress(profile: Profile) = getSharedPreferences("progress" + suffix(profile), MODE_PRIVATE)

    fun switchTo(profile: Profile) {
        profiles.select(profile)
        opened.value = Kept(profile)
    }

    /** A new profile starts with the settings of the current one, but nothing watched and no favorites. */
    fun addProfile(name: String, icon: ProfileIcon) {
        val settings = kept.settings
        val profile = profiles.add(name, icon)
        settings.copyTo(savedSettings(profile))
        switchTo(profile)
    }

    /** Delete the current profile and all that it keeps, and go to another one. */
    fun deleteProfile() {
        val profile = profiles.current
        val other = profiles.all.find { it.id != profile.id } ?: return
        switchTo(other)
        profiles.remove(profile)
        savedProgress(profile).edit { clear() }
        savedSettings(profile).edit {
            // That of the first profile also has the address of the site
            for (key in savedSettings(profile).all.keys) if (key !in CurrentSite.KEYS) remove(key)
        }
    }

    private companion object {
        const val FIRST_SETTINGS = "settings"
    }
}

private val Context.app get() = applicationContext as Fs11App
val Context.profiles: Profiles get() = app.profiles
val Context.settings: Settings get() = app.kept.settings
val Context.favorites: Favorites get() = app.kept.favorites
val Context.watching: Watching get() = app.kept.watching
val Context.currentSite: CurrentSite get() = app.currentSite
val Context.details: DetailsCache get() = app.details
val Context.progress: Progress get() = app.kept.progress
