package io.github.damienjacinto.fs11

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.text.Collator

/** The genre and the country of a list, or the age on Children. Choosing one replaces the other; a last button removes it. */
@Composable
internal fun Filters(category: Category, filter: Filter?, onSelect: (Filter?) -> Unit) {
    val first = remember { FocusRequester() }
    if (category.side == Side.CHILDREN) {
        val ages = KidsAge.entries.associateWith { stringResource(it.label) }
        FilterButton(R.string.age, R.string.age_chosen, ages, filter as? KidsAge, onSelect, Modifier.focusRequester(first), isSorted = false)
    } else {
        val genres = Genre.entries.filter { it.slug(category) != null }.associateWith { stringResource(it.label) }
        FilterButton(R.string.genre, R.string.genre_chosen, genres, filter as? Genre, onSelect, Modifier.focusRequester(first))
    }
    if (category == Category.FILMS) {
        val countries = Country.entries.associateWith { stringResource(it.label) }
        FilterButton(R.string.country, R.string.country_chosen, countries, filter as? Country, onSelect)
    }
    if (filter != null) {
        Option(isSelected = false, onSelect = {
            first.requestFocus() // this button goes away
            onSelect(null)
        }) {
            Icon(
                painterResource(R.drawable.reset_filter),
                contentDescription = stringResource(R.string.reset_filter),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** A button that shows which of [labels] is [chosen], null for all, and opens the choice of another. */
@Composable
private fun <T : Filter> FilterButton(
    @StringRes title: Int,
    @StringRes button: Int,
    labels: Map<T, String>,
    chosen: T?,
    onSelect: (T?) -> Unit,
    modifier: Modifier = Modifier,
    isSorted: Boolean = true, // by name, or as they come
) {
    var choosing by remember { mutableStateOf(false) }
    // Not in the dialog, which does not have the language chosen in the app
    val all = stringResource(R.string.all)
    val name = stringResource(title)
    Option(
        stringResource(button, chosen?.let(labels::getValue) ?: all),
        isSelected = chosen != null,
        onSelect = { choosing = true },
        modifier = modifier,
    )
    if (choosing) {
        val collator = remember { Collator.getInstance() } // accents do not count
        val sorted = labels.toList().let { if (isSorted) it.sortedWith { a, b -> collator.compare(a.second, b.second) } else it }
        Dialog(onDismissRequest = { choosing = false }, DialogProperties(usePlatformDefaultWidth = false)) {
            FilterChoice(name, listOf(null to all) + sorted, chosen) {
                choosing = false
                if (it != chosen) onSelect(it)
            }
        }
    }
}

/** A pop-up of [options], the [chosen] one focused: for the filters, and the players of a video. */
@OptIn(ExperimentalLayoutApi::class) // FlowRow
@Composable
internal fun <T> FilterChoice(name: String, options: List<Pair<T?, String>>, chosen: T?, onSelect: (T?) -> Unit) {
    val current = remember { FocusRequester() }
    LaunchedEffect(Unit) { current.requestFocus() }
    Column(
        Modifier
            .width(620.dp)
            .popup()
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            name,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleLarge,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for ((option, label) in options) {
                Option(
                    label,
                    isSelected = option == chosen,
                    onSelect = { onSelect(option) },
                    modifier = if (option == chosen) Modifier.focusRequester(current) else Modifier,
                )
            }
        }
    }
}

@get:StringRes
private val KidsAge.label
    get() = when (this) {
        KidsAge.AGE_3_5 -> R.string.age_3_5
        KidsAge.AGE_6_8 -> R.string.age_6_8
        KidsAge.AGE_9_12 -> R.string.age_9_12
    }

private val Genre.label
    get() = when (this) {
        Genre.ACTION -> R.string.genre_action
        Genre.ADVENTURE -> R.string.genre_adventure
        Genre.ANIMATION -> R.string.genre_animation
        Genre.BIOPIC -> R.string.genre_biopic
        Genre.COMEDY -> R.string.genre_comedy
        Genre.CRIME -> R.string.genre_crime
        Genre.DOCUMENTARY -> R.string.genre_documentary
        Genre.DRAMA -> R.string.genre_drama
        Genre.FAMILY -> R.string.genre_family
        Genre.FANTASY -> R.string.genre_fantasy
        Genre.HISTORICAL -> R.string.genre_historical
        Genre.HORROR -> R.string.genre_horror
        Genre.ISEKAI -> R.string.genre_isekai
        Genre.K_DRAMA -> R.string.genre_k_drama
        Genre.LEGAL -> R.string.genre_legal
        Genre.LIVE_SHOWS -> R.string.genre_live_shows
        Genre.MAGIC -> R.string.genre_magic
        Genre.MARTIAL_ARTS -> R.string.genre_martial_arts
        Genre.MECHA -> R.string.genre_mecha
        Genre.MEDICAL -> R.string.genre_medical
        Genre.MUSIC -> R.string.genre_music
        Genre.MYSTERY -> R.string.genre_mystery
        Genre.PSYCHOLOGICAL -> R.string.genre_psychological
        Genre.REALITY_TV -> R.string.genre_reality_tv
        Genre.ROMANCE -> R.string.genre_romance
        Genre.SCHOOL -> R.string.genre_school
        Genre.SCIENCE_FICTION -> R.string.genre_science_fiction
        Genre.SEINEN -> R.string.genre_seinen
        Genre.SHOUJO -> R.string.genre_shoujo
        Genre.SHOUNEN -> R.string.genre_shounen
        Genre.SLICE_OF_LIFE -> R.string.genre_slice_of_life
        Genre.SPORTS -> R.string.genre_sports
        Genre.SPY -> R.string.genre_spy
        Genre.SUPERNATURAL -> R.string.genre_supernatural
        Genre.THRILLER -> R.string.genre_thriller
        Genre.WAR -> R.string.genre_war
        Genre.WESTERN -> R.string.genre_western
    }

@get:StringRes
private val Country.label
    get() = when (this) {
        Country.ENGLISH -> R.string.country_english
        Country.FRENCH -> R.string.country_french
        Country.SPANISH -> R.string.country_spanish
        Country.JAPANESE -> R.string.country_japanese
        Country.GERMAN -> R.string.country_german
        Country.ITALIAN -> R.string.country_italian
        Country.KOREAN -> R.string.country_korean
        Country.CHINESE -> R.string.country_chinese
        Country.RUSSIAN -> R.string.country_russian
        Country.DUTCH -> R.string.country_dutch
        Country.NORWEGIAN -> R.string.country_norwegian
        Country.PORTUGUESE -> R.string.country_portuguese
        Country.DANISH -> R.string.country_danish
        Country.POLISH -> R.string.country_polish
        Country.INDIAN -> R.string.country_indian
        Country.SWEDISH -> R.string.country_swedish
        Country.THAI -> R.string.country_thai
        Country.TURKISH -> R.string.country_turkish
        Country.ARABIC -> R.string.country_arabic
    }
