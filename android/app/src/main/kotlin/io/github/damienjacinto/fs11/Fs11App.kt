package io.github.damienjacinto.fs11

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit

internal const val TAG = "FS11"

class Fs11App : Application() {
    val profiles by lazy { Profiles(getSharedPreferences("profiles", MODE_PRIVATE)) }

    /** The same for all the profiles. */
    val parental by lazy { Parental(getSharedPreferences("parental", MODE_PRIVATE)) }

    /** Whether leaving this side, changing profile and the settings need the parental code. */
    val isLocked: Boolean get() = side == Side.CHILDREN && parental.isOn

    /** What the current profile keeps. */
    val kept: Kept get() = opened.value
    private val opened by lazy { mutableStateOf(Kept(profiles.current)) }

    /**
     * The app has several sides, and opens on the last one used. The profiles are
     * the same, but each one keeps its favorites, what it watched and some settings
     * for each side: see [Kept].
     */
    val side: Side get() = shownSide.value
    val isAnime: Boolean get() = side == Side.ANIME
    private val savedSide by lazy { getSharedPreferences("side", MODE_PRIVATE) }
    private val shownSide by lazy { mutableStateOf(readSide()) }

    private fun readSide(): Side {
        val name = savedSide.getString(SIDE, null)
        // There were only two at first
        return Side.entries.find { it.name == name } ?: if (savedSide.getBoolean(IS_ANIME, false)) Side.ANIME else Side.STREAM
    }

    fun goTo(side: Side) {
        shownSide.value = side
        Log.i(TAG, "Side: $side")
        savedSide.edit { putString(SIDE, side.name) }
        opened.value = Kept(profiles.current)
    }

    // The same sites for all the profiles
    private val sites by lazy {
        SiteSource.entries.associateWith { CurrentSite(it, getSharedPreferences(FIRST_SETTINGS, MODE_PRIVATE), WebHttp) }
    }
    private val animeSama = AnimeSama(WebHttp)
    private val okoo by lazy { Okoo(okooHosts(this)) }
    private val allDetails by lazy { (sites.values + animeSama + okoo).associateWith(::DetailsCache) }

    // Those of this side
    private val source get() = if (isAnime) SiteSource.ANIME else SiteSource.STREAM
    val currentSite: CurrentSite get() = sites.getValue(source)
    fun catalog(category: Category): CatalogSource = when {
        category == Category.ANIME_SAMA -> animeSama
        category.side == Side.CHILDREN -> okoo
        else -> currentSite
    }
    fun catalog(title: Title): CatalogSource = when {
        title.isAnimeSama -> animeSama
        title.isOkoo -> okoo
        else -> currentSite
    }
    fun details(title: Title): DetailsCache = allDetails.getValue(catalog(title))

    inner class Kept(profile: Profile) {
        private val saved = savedSettings(profile)
        private val own = savedFor(profile, side)
        val settings: Settings
        val otherThemes = side.others.associateWith { Settings.themeIn(savedFor(profile, it), it) }
        val favorites: Favorites
        val watching: Watching
        val progress: Progress

        init {
            if (side != Side.STREAM && own.all.isEmpty()) Settings.copy(saved, own) // to start with
            settings = Settings(own, side)
            favorites = Favorites(own)
            watching = Watching(own)
            progress = Progress(if (side == Side.STREAM) savedProgress(profile) else own)
        }
    }

    private fun savedFor(profile: Profile, side: Side) =
        if (side == Side.STREAM) savedSettings(profile) else getSharedPreferences("${side.name.lowercase()}-${profile.id}", MODE_PRIVATE)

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
        for (side in Side.entries) {
            savedFor(current, side).takeIf { side == Side.STREAM || it.all.isNotEmpty() }?.let { Settings.copy(it, savedFor(profile, side)) }
        }
        switchTo(profile)
    }

    /** Delete the current profile and all that it keeps, and go to another one. */
    fun deleteProfile() {
        val profile = profiles.current
        val other = profiles.all.find { it.id != profile.id } ?: return
        switchTo(other)
        profiles.remove(profile)
        savedProgress(profile).edit { clear() }
        for (side in Side.STREAM.others) savedFor(profile, side).edit { clear() }
        savedSettings(profile).edit {
            // That of the first profile also has the address of the site
            for (key in savedSettings(profile).all.keys) if (key !in CurrentSite.KEYS) remove(key)
        }
    }

    private companion object {
        const val FIRST_SETTINGS = "settings"
        const val SIDE = "side"
        const val IS_ANIME = "anime"
    }
}

private val Context.app get() = applicationContext as Fs11App
val Context.profiles: Profiles get() = app.profiles
val Context.side: Side get() = app.side
val Context.parental: Parental get() = app.parental
val Context.isLocked: Boolean get() = app.isLocked
val Context.isAnime: Boolean get() = app.isAnime
val Context.settings: Settings get() = app.kept.settings

/** The themes of the other sides of the app. */
val Context.otherThemes: Map<Side, AppTheme> get() = app.kept.otherThemes
val Context.favorites: Favorites get() = app.kept.favorites
val Context.watching: Watching get() = app.kept.watching
val Context.currentSite: CurrentSite get() = app.currentSite

/** Where this title comes from. */
fun Context.catalogOf(title: Title): CatalogSource = app.catalog(title)
fun Context.detailsOf(title: Title): DetailsCache = app.details(title)
val Context.progress: Progress get() = app.kept.progress
