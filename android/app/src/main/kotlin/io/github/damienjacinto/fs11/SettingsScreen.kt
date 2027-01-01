package io.github.damienjacinto.fs11

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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

/** The pages that are the same for all the sides of the app come first. */
private enum class Page(@param:StringRes val label: Int) {
    PROFILE(R.string.profile),
    APP(R.string.application),
    DISPLAY(R.string.display),
    FAVORITES(R.string.favorites),
    PLAYBACK(R.string.playback),
    ;

    companion object {
        /** Those of one side of the app: Children has no players yet. */
        fun of(side: Side) = if (side == Side.CHILDREN) entries - PLAYBACK else entries
    }
}

/** What the user can choose, by page; each choice applies at once. */
@Composable
fun SettingsScreen(onSiteChanged: () -> Unit, onProfileDeleted: () -> Unit, onDefaultOrder: (Order) -> Unit) {
    var page by rememberSaveable { mutableStateOf(Page.PROFILE) }
    val favorites = LocalContext.current.favorites
    val side = LocalContext.current.side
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
            for (entry in Page.of(side)) {
                if (entry == Page.DISPLAY) SideLine()
                PageItem(
                    stringResource(entry.label),
                    isSelected = entry == page,
                    onFocus = { page = entry },
                    onClick = {
                        // Without favorites, their page has nothing to select
                        if (entry != Page.FAVORITES || favorites.titles.isNotEmpty()) first.requestFocus()
                    },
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
                    Page.FAVORITES -> FavoritesPage(Modifier.focusRequester(first), onReset = { items.getValue(page).requestFocus() })
                    Page.PLAYBACK -> PlaybackPage(Modifier.focusRequester(first))
                    Page.APP -> AppPage(Modifier.focusRequester(first), onSiteChanged)
                }
            }
        }
    }
}

/** The name of this side of the app, over the pages that are only for it. */
@Composable
private fun SideLine() {
    val color = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(LocalContext.current.side.label),
            color = color,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelMedium,
        )
        Box(Modifier.weight(1f).height(1.dp).background(color.copy(alpha = 0.5f)))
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
    val profiles = LocalContext.current.profiles
    Setting(R.string.profile_name) { ProfileName(first) }
    Setting(R.string.profile_icon) { IconChoice(profiles.current.icon, onSelect = profiles::choose) }
    Setting(R.string.delete_profile) { DeleteProfile(onDeleted) }
}

@Composable
private fun FavoritesPage(first: Modifier, onReset: () -> Unit) {
    Setting(R.string.favorites) { ResetFavorites(first, onReset) }
}

@Composable
private fun DisplayPage(first: Modifier, onDefaultOrder: (Order) -> Unit) {
    val settings = LocalContext.current.settings
    val automatic = stringResource(R.string.automatic)
    val days = Watching.DAYS.associateWith { pluralStringResource(R.plurals.days, it, it) }
    Setting(R.string.language) {
        Choice(Language.entries, settings.language, label = { it.label ?: automatic }, onSelect = settings::choose, modifier = first)
    }
    val isAnime = LocalContext.current.isAnime
    val side = LocalContext.current.side
    val orders = Order.of(side).associateWith { stringResource(it.label) }
    Setting(R.string.theme) {
        ThemeChoice(AppTheme.of(side), settings.theme, onSelect = settings::choose)
    }
    if (orders.size > 1) {
        Setting(R.string.default_order) {
            Choice(Order.of(side), settings.defaultOrder, label = orders::getValue, onSelect = onDefaultOrder)
        }
    }
    Setting(if (isAnime) R.string.info_anime else R.string.info, R.string.info_hint) { OnOff(settings.showInfo, settings::chooseInfo) }
    Setting(R.string.hide_seen, R.string.hide_seen_hint) { OnOff(settings.hideSeen, settings::chooseHideSeen) }
    Setting(R.string.watching, if (isAnime) R.string.watching_hint_anime else R.string.watching_hint) {
        Choice(Watching.DAYS, settings.watchingDays, label = days::getValue, onSelect = settings::chooseWatchingDays)
    }
}

/** The themes, each one shown as a small picture of the app in its colors. */
@Composable
private fun ThemeChoice(themes: List<AppTheme>, selected: AppTheme, onSelect: (AppTheme) -> Unit) {
    val current = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Row(
        // Coming from another row, go to the theme selected
        Modifier.focusRestorer(current).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (theme in themes) {
            val isSelected = theme == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val name = stringResource(theme.label)
                Card(
                    onClick = { if (!isSelected) onSelect(theme) },
                    modifier = Modifier
                        .semantics {
                            contentDescription = name
                            this.selected = isSelected
                        }
                        .then(if (isSelected) Modifier.focusRequester(current) else Modifier),
                    shape = CardDefaults.shape(shape),
                    border = CardDefaults.border(
                        border = Border(BorderStroke(if (isSelected) 3.dp else 1.dp, if (isSelected) colors.primary else colors.surfaceVariant), shape = shape),
                        focusedBorder = Border(BorderStroke(3.dp, colors.border), shape = shape),
                    ),
                    scale = CardDefaults.scale(focusedScale = 1.05f),
                ) { MiniApp(theme) }
                Text(
                    if (isSelected) "✓ $name" else name,
                    color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

/** The app as it looks with a theme: its name, the categories and the posters. */
@Composable
private fun MiniApp(theme: AppTheme) = Canvas(Modifier.size(112.dp, 70.dp)) {
    val unit = size.width / 128
    val round = CornerRadius(2 * unit)
    fun block(color: Color, x: Float, y: Float, width: Float, height: Float) =
        drawRoundRect(color, Offset(x * unit, y * unit), Size(width * unit, height * unit), round)
    drawRect(theme.background)
    block(theme.accent, 8f, 8f, 22f, 6f)
    block(theme.accent, 36f, 6f, 18f, 10f)
    for (i in 0..2) block(theme.muted.copy(alpha = 0.5f), 60f + 20 * i, 9f, 14f, 4f)
    for (row in 0..1) for (column in 0..4) {
        val x = 8f + 23 * column
        val y = 22f + 28 * row
        block(theme.surface, x, y, 20f, 24f)
        block(theme.line, x, y, 20f, 17f)
    }
}

@Composable
private fun PlaybackPage(first: Modifier) {
    val settings = LocalContext.current.settings
    val audios = Audio.entries.associateWith { stringResource(it.label) }
    val isAnime = LocalContext.current.isAnime
    // Only for the films: the anime have their versions above the episodes
    if (!isAnime) {
        Setting(R.string.audio, R.string.audio_hint) {
            Choice(Audio.entries, settings.audio, label = audios::getValue, onSelect = settings::choose, modifier = first)
        }
    }
    if (isAnime) Setting(R.string.sources, R.string.sources_hint) { Sources(settings, first) }
    // Only for the sources that are on
    if (!isAnime || Category.ANIME in settings.sources) {
        Setting(if (isAnime) R.string.first_player_french_manga else R.string.first_player) {
            Choice(Provider.of(isAnime), settings.firstPlayer, label = { it.label }, onSelect = settings::choose)
        }
    }
    if (isAnime && Category.ANIME_SAMA in settings.sources) {
        Setting(R.string.first_player_anime_sama) {
            Choice(AnimeSama.PLAYERS, settings.animeSamaPlayer, label = { it.label }, onSelect = settings::chooseAnimeSamaPlayer)
        }
    }
    Setting(R.string.backup, R.string.backup_hint) { OnOff(settings.backup, settings::chooseBackup) }
}

@Composable
private fun AppPage(first: Modifier, onSiteChanged: () -> Unit) {
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    // Children has no site yet
    val hasSite = context.side != Side.CHILDREN
    if (hasSite) {
        Setting(R.string.site_address, R.string.site_address_hint, isOwn = true) { SiteAddress(onSiteChanged, first) }
    }
    ParentalSettings(if (hasSite) Modifier else first)
    Setting(R.string.about) { Hint(stringResource(R.string.version, version)) }
}

/** A button for each source of anime, which turns it on or off. */
@Composable
private fun Sources(settings: Settings, modifier: Modifier) {
    Row(modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (source in ANIME_SOURCES) {
            val isOn = source in settings.sources
            val state = stringResource(if (isOn) R.string.on else R.string.off)
            Option(
                stringResource(R.string.source_state, stringResource(source.sourceName), state),
                isSelected = isOn,
                onSelect = { settings.chooseSource(source, !isOn) },
            )
        }
    }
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

/** The parental code, and whether it is asked for. */
@Composable
private fun ParentalSettings(first: Modifier) {
    val parental = LocalContext.current.parental
    var isCreating by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf<Pair<Int, () -> Unit>?>(null) }
    val create = { isCreating = true }
    Setting(R.string.parental_code, R.string.parental_code_hint) {
        Button(onClick = { if (parental.hasCode) asked = R.string.to_change_code to create else create() }, modifier = first) {
            Text(stringResource(if (parental.hasCode) R.string.change_code else R.string.create_code))
        }
    }
    Setting(R.string.parental_lock, R.string.parental_lock_hint) {
        OnOff(parental.isOn) { on ->
            when {
                on == parental.isOn -> Unit
                !on -> asked = R.string.to_unlock to { parental.lock(false) }
                parental.hasCode -> parental.lock(true)
                else -> create() // which turns it on
            }
        }
    }
    asked?.let { (reason, action) -> AskCode(reason, onAllowed = action, onDismiss = { asked = null }) }
    if (isCreating) CreateCode(onDismiss = { isCreating = false })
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
        status = message.format(domain, currentSite.announcedBy)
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
private fun ResetFavorites(modifier: Modifier, onDone: () -> Unit) {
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
            modifier,
        )
    }
}

/** A button that asks for confirmation in its place; [modifier] is for the first button. */
@Composable
private fun Confirmed(
    label: String,
    hint: String,
    question: String,
    confirm: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirming by remember { mutableStateOf(false) }
    val ask = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    Hint(if (confirming) question else hint)
    if (!confirming) {
        Button(onClick = { confirming = true }, modifier = modifier.focusRequester(ask)) { Text(label) }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = { confirming = false }, modifier = modifier.focusRequester(cancel)) {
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

/** [isOwn] if it is only for this side of the app. */
@Composable
private fun Setting(@StringRes label: Int, @StringRes hint: Int? = null, isOwn: Boolean = false, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(label),
                    Modifier.alignByBaseline(),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (isOwn) {
                    Text(
                        stringResource(LocalContext.current.side.label),
                        Modifier.alignByBaseline(),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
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
