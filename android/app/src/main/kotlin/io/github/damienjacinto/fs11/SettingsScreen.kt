package io.github.damienjacinto.fs11

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.launch

private enum class Page(@param:StringRes val label: Int) {
    PROFILE(R.string.profile),
    DISPLAY(R.string.display),
    PLAYBACK(R.string.playback),
    APP(R.string.application),
}

/** What the user can choose, by page; each choice applies at once. */
@Composable
fun SettingsScreen(onSiteChanged: () -> Unit, onProfileDeleted: () -> Unit, onDefaultOrder: (Order) -> Unit) {
    var page by rememberSaveable { mutableStateOf(Page.PROFILE) }
    val items = remember { Page.entries.associateWith { FocusRequester() } }
    val first = remember(page) { FocusRequester() } // the first control of the page
    Row(
        Modifier
            .fillMaxSize()
            .padding(start = EDGE_X, end = EDGE_X, top = 16.dp)
            .focusProperties {
                onEnter = { if (requestedFocusDirection == FocusDirection.Down) items.getValue(page).requestFocus() }
                // Right of the last option, the profile would be next
                onExit = { if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
            }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(
            Modifier.width(180.dp).focusRestorer(items.getValue(page)).focusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (entry in Page.entries) {
                PageItem(
                    stringResource(entry.label),
                    isSelected = entry == page,
                    onFocus = { page = entry },
                    onClick = { first.requestFocus() },
                    modifier = Modifier.focusRequester(items.getValue(entry)),
                )
            }
        }
        key(page) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Right) first.requestFocus() } }
                    .focusGroup()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = EDGE_Y),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                when (page) {
                    Page.PROFILE -> ProfilePage(Modifier.focusRequester(first), onProfileDeleted)
                    Page.DISPLAY -> DisplayPage(Modifier.focusRequester(first), onDefaultOrder)
                    Page.PLAYBACK -> PlaybackPage(Modifier.focusRequester(first))
                    Page.APP -> AppPage(Modifier.focusRequester(first), onSiteChanged)
                }
            }
        }
    }
}

@Composable
private fun PageItem(label: String, isSelected: Boolean, onFocus: () -> Unit, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus() },
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(containerColor = if (isSelected) colors.surfaceVariant else Color.Transparent),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, colors.border), shape = shape)),
        scale = CardDefaults.scale(focusedScale = 1f),
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun ProfilePage(first: Modifier, onDeleted: () -> Unit) {
    val name = remember { FocusRequester() }
    val profiles = LocalContext.current.profiles
    Setting(R.string.profile_name) { ProfileName(first.focusRequester(name)) }
    Setting(R.string.profile_icon) { IconChoice(profiles.current.icon, onSelect = profiles::choose) }
    Setting(R.string.favorites) { ResetFavorites(onDone = { name.requestFocus() }) }
    Setting(R.string.delete_profile) { DeleteProfile(onDeleted) }
}

@Composable
private fun DisplayPage(first: Modifier, onDefaultOrder: (Order) -> Unit) {
    val settings = LocalContext.current.settings
    val automatic = stringResource(R.string.automatic)
    val orders = Order.entries.associateWith { stringResource(it.label) }
    val days = Watching.DAYS.associateWith { pluralStringResource(R.plurals.days, it, it) }
    Setting(R.string.language) {
        Choice(Language.entries, settings.language, label = { it.label ?: automatic }, onSelect = settings::choose, modifier = first)
    }
    Setting(R.string.default_order) {
        Choice(Order.entries, settings.defaultOrder, label = orders::getValue, onSelect = onDefaultOrder)
    }
    Setting(R.string.info, R.string.info_hint) { OnOff(settings.showInfo, settings::chooseInfo) }
    Setting(R.string.watching, R.string.watching_hint) {
        Choice(Watching.DAYS, settings.watchingDays, label = days::getValue, onSelect = settings::chooseWatchingDays)
    }
}

@Composable
private fun PlaybackPage(first: Modifier) {
    val settings = LocalContext.current.settings
    val audios = Audio.entries.associateWith { stringResource(it.label) }
    Setting(R.string.audio, R.string.audio_hint) {
        Choice(Audio.entries, settings.audio, label = audios::getValue, onSelect = settings::choose, modifier = first)
    }
    Setting(R.string.first_player) {
        Choice(Provider.entries, settings.firstPlayer, label = { it.label }, onSelect = settings::choose)
    }
    Setting(R.string.backup, R.string.backup_hint) { OnOff(settings.backup, settings::chooseBackup) }
}

@Composable
private fun AppPage(first: Modifier, onSiteChanged: () -> Unit) {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Setting(R.string.site_address, R.string.site_address_hint) { SiteAddress(onSiteChanged, first) }
    Setting(R.string.about) { Hint(stringResource(R.string.version, version)) }
}

@Composable
private fun OnOff(value: Boolean, onSelect: (Boolean) -> Unit) {
    val on = stringResource(R.string.on)
    val off = stringResource(R.string.off)
    Choice(listOf(true, false), value, label = { if (it) on else off }, onSelect = onSelect)
}

@Composable
private fun ProfileName(modifier: Modifier) {
    val profiles = LocalContext.current.profiles
    val typed = rememberTextFieldState(profiles.current.name)
    TextInput(
        text = typed,
        hint = stringResource(R.string.profile_number, profiles.current.id),
        keyboardOptions = PROFILE_KEYBOARD,
        onDone = {
            profiles.rename(typed.text.toString())
            typed.setTextAndPlaceCursorAtEnd(profiles.current.name)
        },
        modifier = modifier,
    )
    val saved = cleanName(typed.text.toString()) == profiles.current.name
    Hint(stringResource(if (saved) R.string.rename_hint else R.string.not_saved_hint))
}

@Composable
private fun DeleteProfile(onDeleted: () -> Unit) {
    val profiles = LocalContext.current.profiles
    val name = profiles.current.label()
    if (profiles.all.size == 1) {
        Hint(stringResource(R.string.only_profile))
    } else {
        Confirmed(
            stringResource(R.string.delete_profile_named, name),
            stringResource(R.string.delete_profile_hint),
            stringResource(R.string.delete_profile_confirm, name),
            stringResource(R.string.delete),
            onDeleted,
        )
    }
}

@Composable
private fun SiteAddress(onChanged: () -> Unit, modifier: Modifier) {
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
        modifier = modifier,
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
    if (count == 0) {
        Hint(stringResource(R.string.favorites_none))
    } else {
        Confirmed(
            stringResource(R.string.reset_favorites),
            pluralStringResource(R.plurals.favorites_count, count, count),
            pluralStringResource(R.plurals.reset_confirm, count, count),
            stringResource(R.string.remove_all),
            onConfirm = {
                onDone() // these buttons are about to go
                favorites.clear()
            },
        )
    }
}

/** A button that asks for confirmation in its place. */
@Composable
private fun Confirmed(label: String, hint: String, question: String, confirm: String, onConfirm: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    val ask = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    Hint(if (confirming) question else hint)
    if (!confirming) {
        Button(onClick = { confirming = true }, modifier = Modifier.focusRequester(ask)) { Text(label) }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = { confirming = false }, modifier = Modifier.focusRequester(cancel)) {
                Text(stringResource(R.string.cancel))
            }
            Button(onClick = onConfirm) { Text(confirm) }
        }
    }
    // The button pressed is replaced: select the one that takes its place
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(confirming) {
        if (confirming) cancel.requestFocus() else if (asked) ask.requestFocus()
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

@Composable
internal fun Option(label: String, isSelected: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier) =
    Option(isSelected, onSelect, modifier) { Text(label) }

@OptIn(ExperimentalTvMaterial3Api::class) // FilterChip
@Composable
internal fun Option(
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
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
    ) { content() }
}

@Composable
private fun Setting(@StringRes label: Int, @StringRes hint: Int? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text(
                stringResource(label),
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
            )
            if (hint != null) Hint(stringResource(hint))
        }
        content()
    }
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodyMedium,
)
