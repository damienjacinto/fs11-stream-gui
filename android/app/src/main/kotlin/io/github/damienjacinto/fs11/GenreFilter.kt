package io.github.damienjacinto.fs11

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.text.Collator

/** A button that shows the genre of a list, null for all, and opens the choice of another. */
@Composable
internal fun GenreFilter(category: Category, genre: Genre?, onSelect: (Genre?) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    val all = stringResource(R.string.all_genres)
    // Not in the dialog, which does not have the language chosen in the app
    val labels = Genre.entries.filter { it.slug(category) != null }.associateWith { stringResource(it.label) }
    val name = stringResource(R.string.genre)
    Option(
        stringResource(R.string.genre_chosen, genre?.let(labels::getValue) ?: all),
        isSelected = genre != null,
        onSelect = { choosing = true },
    )
    if (choosing) {
        val collator = remember { Collator.getInstance() } // accents do not count
        val sorted = labels.toList().sortedWith { a, b -> collator.compare(a.second, b.second) }
        Dialog(onDismissRequest = { choosing = false }, DialogProperties(usePlatformDefaultWidth = false)) {
            GenreChoice(name, listOf(null to all) + sorted, genre) {
                choosing = false
                if (it != genre) onSelect(it)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class) // FlowRow
@Composable
private fun GenreChoice(name: String, options: List<Pair<Genre?, String>>, genre: Genre?, onSelect: (Genre?) -> Unit) {
    val current = remember { FocusRequester() }
    LaunchedEffect(Unit) { current.requestFocus() }
    Column(
        Modifier
            .width(620.dp)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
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
                    isSelected = option == genre,
                    onSelect = { onSelect(option) },
                    modifier = if (option == genre) Modifier.focusRequester(current) else Modifier,
                )
            }
        }
    }
}

@get:StringRes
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
        Genre.K_DRAMA -> R.string.genre_k_drama
        Genre.LEGAL -> R.string.genre_legal
        Genre.LIVE_SHOWS -> R.string.genre_live_shows
        Genre.MARTIAL_ARTS -> R.string.genre_martial_arts
        Genre.MEDICAL -> R.string.genre_medical
        Genre.REALITY_TV -> R.string.genre_reality_tv
        Genre.ROMANCE -> R.string.genre_romance
        Genre.SCIENCE_FICTION -> R.string.genre_science_fiction
        Genre.SPY -> R.string.genre_spy
        Genre.THRILLER -> R.string.genre_thriller
        Genre.WAR -> R.string.genre_war
        Genre.WESTERN -> R.string.genre_western
    }
