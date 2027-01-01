package io.github.damienjacinto.fs11

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.util.Locale

/** The languages of the app; [tag] is null to follow the TV. */
enum class Language(val tag: String?, val label: String?) {
    AUTOMATIC(null, null),
    ENGLISH("en", "English"),
    FRENCH("fr", "Français"),
}

/** What the user chose on the settings screen, for one side of the app. */
class Settings(private val saved: SharedPreferences, side: Side) {
    private val players = Provider.of(isAnime = side == Side.ANIME)

    var language by mutableStateOf(read(LANGUAGE, Language.AUTOMATIC))
        private set

    var theme by mutableStateOf(themeIn(saved, side))
        private set

    /** The sound of the films. */
    var audio by mutableStateOf(read(AUDIO, Audio.FRENCH))
        private set

    /** How the lists are sorted until the user chooses otherwise. */
    var defaultOrder by mutableStateOf(read(DEFAULT_ORDER, Order.NEWEST).takeIf { it in Order.of(side) } ?: Order.NEWEST)
        private set

    /** The player to try first. */
    var firstPlayer by mutableStateOf(read(FIRST_PLAYER, players.first()).takeIf { it in players } ?: players.first())
        private set

    /** The one to try first on Anime-Sama. */
    var animeSamaPlayer by mutableStateOf(read(ANIME_SAMA_PLAYER, AnimeSama.PLAYERS.first()).takeIf { it in AnimeSama.PLAYERS } ?: AnimeSama.PLAYERS.first())
        private set

    /** The sources of anime that are on: at least one. */
    var sources by mutableStateOf(sourcesWithout(saved.getString(SOURCES_OFF, null).orEmpty().split(',')))
        private set

    /** Whether to try the other players when one fails. */
    var backup by mutableStateOf(saved.getBoolean(BACKUP, true))
        private set

    /** Whether the lists show the details of the title selected. */
    var showInfo by mutableStateOf(saved.getBoolean(SHOW_INFO, false))

    /** The films watched to the end are left out of the lists and the searches. */
    var hideSeen by mutableStateOf(saved.getBoolean(HIDE_SEEN, false))
        private set

    /** How long a title stays in the ones being watched. */
    var watchingDays by mutableStateOf(saved.getInt(WATCHING_DAYS, Watching.DEFAULT_DAYS))
        private set

    fun choose(value: Language) {
        language = value
        saved.edit { putString(LANGUAGE, value.name) }
    }

    fun choose(value: AppTheme) {
        theme = value
        saved.edit { putString(THEME, value.name) }
    }

    fun choose(value: Audio) {
        audio = value
        saved.edit { putString(AUDIO, value.name) }
    }

    fun choose(value: Order) {
        defaultOrder = value
        saved.edit { putString(DEFAULT_ORDER, value.name) }
    }

    fun choose(value: Provider) {
        firstPlayer = value
        saved.edit { putString(FIRST_PLAYER, value.name) }
    }

    fun chooseAnimeSamaPlayer(value: Provider) {
        animeSamaPlayer = value
        saved.edit { putString(ANIME_SAMA_PLAYER, value.name) }
    }

    /** Turn a source of anime on or off. The last one stays on. */
    fun chooseSource(source: Category, isOn: Boolean) {
        val off = ANIME_SOURCES.filter { if (it == source) !isOn else it !in sources }
        if (off.size == ANIME_SOURCES.size) return
        sources = ANIME_SOURCES - off.toSet()
        saved.edit { putString(SOURCES_OFF, off.joinToString(",") { it.name }) }
    }

    fun chooseBackup(value: Boolean) {
        backup = value
        saved.edit { putBoolean(BACKUP, value) }
    }

    fun chooseInfo(value: Boolean) {
        showInfo = value
        saved.edit { putBoolean(SHOW_INFO, value) }
    }

    fun chooseHideSeen(value: Boolean) {
        hideSeen = value
        saved.edit { putBoolean(HIDE_SEEN, value) }
    }

    fun chooseWatchingDays(value: Int) {
        watchingDays = value
        saved.edit { putInt(WATCHING_DAYS, value) }
    }

    private inline fun <reified T : Enum<T>> read(key: String, default: T): T {
        val name = saved.getString(key, null)
        return enumValues<T>().find { it.name == name } ?: default
    }

    companion object {
        /** The theme that these settings have for a side of the app. */
        fun themeIn(saved: SharedPreferences, side: Side): AppTheme {
            val name = saved.getString(THEME, null)
            return AppTheme.of(side).run { find { it.name == name } ?: first() }
        }

        /** For a new profile, or for another side of one, to start with. */
        fun copy(from: SharedPreferences, to: SharedPreferences) = to.edit {
            for (key in TEXTS) from.getString(key, null)?.let { putString(key, it) }
            putBoolean(BACKUP, from.getBoolean(BACKUP, true))
            putBoolean(SHOW_INFO, from.getBoolean(SHOW_INFO, false))
            putBoolean(HIDE_SEEN, from.getBoolean(HIDE_SEEN, false))
            putInt(WATCHING_DAYS, from.getInt(WATCHING_DAYS, Watching.DEFAULT_DAYS))
        }

        private const val LANGUAGE = "language"
        private const val THEME = "theme"
        private const val AUDIO = "audio"
        private const val DEFAULT_ORDER = "default_order"
        private const val FIRST_PLAYER = "first_player"
        private const val ANIME_SAMA_PLAYER = "anime_sama_player"
        private const val SOURCES_OFF = "sources_off"
        private val TEXTS = listOf(LANGUAGE, THEME, AUDIO, DEFAULT_ORDER, FIRST_PLAYER, ANIME_SAMA_PLAYER, SOURCES_OFF)
        private const val BACKUP = "backup"
        private const val SHOW_INFO = "show_info"
        private const val HIDE_SEEN = "hide_seen"
        private const val WATCHING_DAYS = "watching_days"
    }
}

internal val ANIME_SOURCES = Category.entries.filter { it.isAnime }

/** The sources of anime that are on, with the names of those that are [off]: all of them rather than none. */
internal fun sourcesWithout(off: List<String>): List<Category> =
    ANIME_SOURCES.filter { it.name !in off }.ifEmpty { ANIME_SOURCES }

/** The players to try, in order; without [backup], only one that has the video. */
internal fun <T> playersToTry(embeds: Map<Provider, T>, first: Provider, backup: Boolean): List<Pair<Provider, T>> =
    embeds.toList().sortedByDescending { it.first == first }.take(if (backup) embeds.size else 1)

/** This context in the language chosen. */
fun Context.inChosenLanguage(): Context {
    val tag = settings.language.tag ?: return this
    val change = Configuration().apply { setLocale(Locale.forLanguageTag(tag)) }
    return createConfigurationContext(change)
}
