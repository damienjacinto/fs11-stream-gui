package io.github.damienjacinto.fs11

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.launch

/** What the user can choose; each choice applies at once. */
@Composable
fun SettingsScreen(onSiteChanged: () -> Unit, onDefaultOrder: (Order) -> Unit) {
    val settings = LocalContext.current.settings
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    val automatic = stringResource(R.string.automatic)
    val on = stringResource(R.string.on)
    val off = stringResource(R.string.off)
    val audios = Audio.entries.associateWith { stringResource(it.label) }
    val orders = Order.entries.associateWith { stringResource(it.label) }
    val days = Watching.DAYS.associateWith { pluralStringResource(R.plurals.days, it, it) }
    val backup = remember { FocusRequester() }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = EDGE_X, end = EDGE_X, top = 16.dp, bottom = EDGE_Y),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Box {
            Setting(R.string.language) {
                Choice(Language.entries, settings.language, label = { it.label ?: automatic }, onSelect = settings::choose)
            }
            // Not at the end of the screen: the remote only scrolls to what it can select
            Hint(stringResource(R.string.version, version), Modifier.align(Alignment.TopEnd).padding(top = HINT_TOP))
        }
        Setting(R.string.audio) {
            Choice(Audio.entries, settings.audio, label = audios::getValue, onSelect = settings::choose)
            Hint(stringResource(R.string.audio_hint))
        }
        Setting(R.string.default_order) {
            Choice(Order.entries, settings.defaultOrder, label = orders::getValue, onSelect = onDefaultOrder)
        }
        Setting(R.string.info) {
            Choice(listOf(true, false), settings.showInfo, label = { if (it) on else off }, onSelect = settings::chooseInfo)
            Hint(stringResource(R.string.info_hint))
        }
        Setting(R.string.watching) {
            Choice(Watching.DAYS, settings.watchingDays, label = days::getValue, onSelect = settings::chooseWatchingDays)
            Hint(stringResource(R.string.watching_hint))
        }
        Setting(R.string.first_player) {
            Choice(Provider.entries, settings.firstPlayer, label = { it.label }, onSelect = settings::choose)
        }
        Setting(R.string.backup) {
            Choice(
                listOf(true, false), settings.backup, label = { if (it) on else off },
                onSelect = settings::chooseBackup, modifier = Modifier.focusRequester(backup),
            )
            Hint(stringResource(R.string.backup_hint))
        }
        Setting(R.string.site_address) { SiteAddress(onSiteChanged) }
        Setting(R.string.favorites) { ResetFavorites(onDone = { backup.requestFocus() }) }
    }
}

@Composable
private fun SiteAddress(onChanged: () -> Unit) {
    val currentSite = LocalContext.current.currentSite
    val scope = rememberCoroutineScope()
    val typed = rememberTextFieldState(currentSite.chosen.orEmpty())
    var status by remember { mutableStateOf("") }
    val checking = stringResource(R.string.checking)
    val invalid = stringResource(R.string.invalid_address)
    val chosen = stringResource(R.string.address_chosen)
    val announced = stringResource(R.string.address_announced)
    val outdated = stringResource(R.string.address_outdated)

    suspend fun show() {
        status = checking
        val domain = currentSite.get().origin.removePrefix("https://").removeSuffix("/")
        val message = when {
            currentSite.chosen != null -> chosen
            currentSite.isOutdated -> outdated
            else -> announced
        }
        status = message.format(domain)
    }
    LaunchedEffect(announced) { show() } // again in another language

    // First, as it is wide: coming from any option above, the button would be missed
    TextInput(
        text = typed,
        hint = stringResource(R.string.address_hint),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done,
        ),
        onDone = {
            val text = typed.text.toString()
            val domain = parseDomain(text)
            if (domain == null && text.isNotBlank()) {
                status = invalid
            } else {
                typed.setTextAndPlaceCursorAtEnd(domain.orEmpty())
                scope.launch {
                    currentSite.choose(domain)
                    show()
                    onChanged()
                }
            }
        },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = {
                scope.launch {
                    currentSite.forget()
                    show()
                    onChanged()
                }
            },
        ) { Text(stringResource(R.string.check_address)) }
        Hint(status)
    }
}

@Composable
private fun ResetFavorites(onDone: () -> Unit) {
    val favorites = LocalContext.current.favorites
    val count = favorites.titles.size
    var confirming by remember { mutableStateOf(false) }
    val reset = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    if (count == 0) {
        Hint(stringResource(R.string.favorites_none), Modifier.padding(top = HINT_TOP))
    } else if (!confirming) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { confirming = true }, modifier = Modifier.focusRequester(reset)) {
                Text(stringResource(R.string.reset_favorites))
            }
            Hint(pluralStringResource(R.plurals.favorites_count, count, count))
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { confirming = false }, modifier = Modifier.focusRequester(cancel)) {
                Text(stringResource(R.string.cancel))
            }
            Button(
                onClick = {
                    onDone() // these buttons are about to go
                    favorites.clear()
                    confirming = false
                },
            ) { Text(stringResource(R.string.remove_all)) }
            Hint(pluralStringResource(R.plurals.reset_confirm, count, count))
        }
    }
    // The button pressed is replaced: select the one that takes its place
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(confirming) {
        if (confirming) cancel.requestFocus() else if (asked && favorites.titles.isNotEmpty()) reset.requestFocus()
        asked = confirming
    }
}

/** One of several options, as a row of buttons. */
@Composable
internal fun <T> Choice(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = remember { FocusRequester() }
    Row(
        // Coming from another row, go to the option selected
        modifier.focusRestorer(current).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (option in options) {
            Option(
                label(option),
                isSelected = option == selected,
                onSelect = { if (option != selected) onSelect(option) },
                modifier = if (option == selected) Modifier.focusRequester(current) else Modifier,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class) // FilterChip
@Composable
internal fun Option(label: String, isSelected: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = isSelected,
        onClick = onSelect,
        modifier = modifier,
        colors = FilterChipDefaults.colors(
            contentColor = colors.onSurfaceVariant,
            focusedContainerColor = colors.onBackground,
            focusedContentColor = colors.background,
            selectedContainerColor = colors.primary,
            selectedContentColor = colors.onPrimary,
            focusedSelectedContainerColor = colors.primary,
            focusedSelectedContentColor = colors.onPrimary,
        ),
        border = FilterChipDefaults.border(
            focusedSelectedBorder = Border(BorderStroke(3.dp, colors.border), shape = RoundedCornerShape(8.dp)),
        ),
    ) { Text(label) }
}

@Composable
private fun Setting(label: Int, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            stringResource(label),
            Modifier.width(220.dp).padding(top = 8.dp),
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleMedium,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

// Puts a hint on the line of the label of its setting, which is taller
private val HINT_TOP = 10.dp

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodyMedium,
)
