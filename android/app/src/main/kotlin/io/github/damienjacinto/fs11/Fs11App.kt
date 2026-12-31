package io.github.damienjacinto.fs11

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit

internal const val TAG = "FS11"

class Fs11App : Application() {
    val profiles by lazy { Profiles(getSharedPreferences("profiles", MODE_PRIVATE)) }

    /** What the current profile keeps. */
    val kept: Kept get() = opened.value
    private val opened by lazy { mutableStateOf(Kept(profiles.current)) }

    /**
     * The app has two sides, FS11 Stream and FS11 Anime, and opens on the last
     * one used. The profiles are the same, but each one keeps its favorites, what
     * it watched and some settings for each side: see [Kept].
     */
    val isAnime: Boolean get() = anime.value
    private val savedSide by lazy { getSharedPreferences("side", MODE_PRIVATE) }
    private val anime by lazy { mutableStateOf(savedSide.getBoolean(IS_ANIME, false)) }

    fun switchSide() {
        anime.value = !anime.value
        Log.i(TAG, "Side: ${if (isAnime) "anime" else "stream"}")
        savedSide.edit { putBoolean(IS_ANIME, isAnime) }
        opened.value = Kept(profiles.current)
    }

    // The same sites for all the profiles
    private val sites by lazy {
        SiteSource.entries.associateWith { CurrentSite(it, getSharedPreferences(FIRST_SETTINGS, MODE_PRIVATE), WebHttp) }
    }
    private val animeSama = AnimeSama(WebHttp)
    private val allDetails by lazy { (sites.values + animeSama).associateWith(::DetailsCache) }

    // Those of this side
    private val source get() = if (isAnime) SiteSource.ANIME else SiteSource.STREAM
    val currentSite: CurrentSite get() = sites.getValue(source)
    fun catalog(isAnimeSama: Boolean): CatalogSource = if (isAnimeSama) animeSama else currentSite
    fun details(title: Title): DetailsCache = allDetails.getValue(catalog(title.isAnimeSama))

    inner class Kept(profile: Profile) {
        private val saved = savedSettings(profile)
        private val own = if (isAnime) savedAnime(profile) else saved
        val settings: Settings
        val otherTheme = Settings.themeIn(if (isAnime) saved else savedAnime(profile), !isAnime)
        val favorites: Favorites
        val watching: Watching
        val progress: Progress

        init {
            if (isAnime && own.all.isEmpty()) Settings.copy(saved, own) // to start with
            settings = Settings(own, isAnime)
            favorites = Favorites(own)
            watching = Watching(own)
            progress = Progress(if (isAnime) own else savedProgress(profile))
        }
    }

    private fun savedAnime(profile: Profile) = getSharedPreferences("anime-${profile.id}", MODE_PRIVATE)

    private fun suffix(profile: Profile) = if (profile.id == Profile.FIRST.id) "" else "-${profile.id}"
    private fun savedSettings(profile: Profile) = getSharedPreferences(FIRST_SETTINGS + suffix(profile), MODE_PRIVATE)
    private fun savedProgress(profile: Profile) = getSharedPreferences("progress" + suffix(profile), MODE_PRIVATE)

    fun switchTo(profile: Profile) {
        profiles.select(profile)
        opened.value = Kept(profile)
    }

    /** A new profile starts with the settings of the current one, but nothing watched and no favorites. */
    fun addProfile(name: String, icon: ProfileIcon) {
        val current = profiles.current
        val profile = profiles.add(name, icon)
        Settings.copy(savedSettings(current), savedSettings(profile))
        savedAnime(current).takeIf { it.all.isNotEmpty() }?.let { Settings.copy(it, savedAnime(profile)) }
        switchTo(profile)
    }

    /** Delete the current profile and all that it keeps, and go to another one. */
    fun deleteProfile() {
        val profile = profiles.current
        val other = profiles.all.find { it.id != profile.id } ?: return
        switchTo(other)
        profiles.remove(profile)
        savedProgress(profile).edit { clear() }
        savedAnime(profile).edit { clear() }
        savedSettings(profile).edit {
            // That of the first profile also has the address of the site
            for (key in savedSettings(profile).all.keys) if (key !in CurrentSite.KEYS) remove(key)
        }
    }

    private companion object {
        const val FIRST_SETTINGS = "settings"
        const val IS_ANIME = "anime"
    }
}

private val Context.app get() = applicationContext as Fs11App
val Context.profiles: Profiles get() = app.profiles
val Context.isAnime: Boolean get() = app.isAnime
val Context.settings: Settings get() = app.kept.settings

/** The theme of the other side of the app. */
val Context.otherTheme: AppTheme get() = app.kept.otherTheme
val Context.favorites: Favorites get() = app.kept.favorites
val Context.watching: Watching get() = app.kept.watching
val Context.currentSite: CurrentSite get() = app.currentSite

/** Where this title comes from. */
fun Context.catalogOf(title: Title): CatalogSource = app.catalog(title.isAnimeSama)
fun Context.detailsOf(title: Title): DetailsCache = app.details(title)
val Context.progress: Progress get() = app.kept.progress
