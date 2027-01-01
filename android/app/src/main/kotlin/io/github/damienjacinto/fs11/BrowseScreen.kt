package io.github.damienjacinto.fs11

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import kotlin.math.ceil
import kotlin.math.roundToInt

private val STAR = Color(0xFFFFD43B)
private const val ROWS = 2 // of titles on screen
private const val COLUMNS_WITH_INFO = 5
private const val WIDE_ROWS = 3
private const val WIDE_COLUMNS_WITH_INFO = 3
private val HEADING = 20.dp // the name of a source
private val GAP = 16.dp // between titles
private val NAME_PADDING = 8.dp
private val SIDE_HEIGHT = 40.dp // of the icon of this side of the app
private val SIDE_WIDTH = 165.dp // with its name and those of the others
private val SIDE_PADDING = 6.dp

/** Scrolls by just enough to show the whole title selected, so that only full rows are on screen. */
private class FullRows(private val margin: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val above = offset - margin
        val below = offset + size + margin - containerSize
        return if (above < 0) above else if (below > 0) minOf(above, below) else 0f
    }
}

private enum class Section(@param:StringRes val label: Int, val category: Category? = null) {
    FILMS(R.string.films, Category.FILMS),
    SERIES(R.string.series, Category.SERIES),
    ANIME(R.string.side_anime, Category.ANIME),
    CHILDREN_FILMS(R.string.films, Category.CHILDREN_FILMS),
    CHILDREN_SERIES(R.string.series, Category.CHILDREN_SERIES),
    SEARCH(R.string.search),
    WATCHING(R.string.watching),
    FAVORITES(R.string.favorites),
    SETTINGS(R.string.settings),
    ;

    companion object {
        /** Those of one side of the app. */
        fun of(side: Side) = entries.filter { it.category == null || it.category.side == side }
    }
}

/** What has the focus when the tabs appear. */
private enum class Start { TAB, PROFILE, APP }

/** The lists of the site, the search, the titles being watched, the favorites and the settings as tabs. */
@Composable
fun BrowseScreen(onOpen: (Title) -> Unit, model: BrowseViewModel = viewModel()) {
    val app = LocalContext.current.applicationContext as Fs11App
    var choosingProfile by rememberSaveable { mutableStateOf(false) }
    var start by remember { mutableStateOf(Start.TAB) }
    // Each profile starts at the first tab, at the top of the lists, and so does each side of the app
    key(app.profiles.current.id, app.side) {
        var section by rememberSaveable { mutableStateOf(Section.of(app.side).first()) }
        val scroll = remember { Section.entries.associateWith { LazyGridState() } }
        val rowScroll = remember { ANIME_SOURCES.associateWith { LazyListState() } }
        if (!choosingProfile) {
            Sections(
                section, { section = it }, scroll, rowScroll, model, onOpen, start,
                onSwitch = {
                    start = Start.APP // to be able to come back at once
                    app.goTo(it)
                    model.showSide()
                },
                onProfiles = {
                    choosingProfile = true
                    start = Start.PROFILE
                },
                onProfileDeleted = {
                    app.deleteProfile()
                    model.startOver()
                    choosingProfile = true
                    start = Start.PROFILE
                },
            )
        }
    }
    // The parental code is needed again once the app was left
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (app.isLocked) choosingProfile = false }
    if (choosingProfile) {
        // Out of the key, so that nothing moves until the user leaves it
        ProfilesScreen(
            onChosen = { change ->
                if (change != null) {
                    change(app)
                    model.startOver()
                    start = Start.TAB
                }
                choosingProfile = false
            },
        )
    }
}

@Composable
private fun Sections(
    section: Section,
    onSection: (Section) -> Unit,
    scroll: Map<Section, LazyGridState>,
    rowScroll: Map<Category, LazyListState>, // of the anime, with several sources
    model: BrowseViewModel,
    onOpen: (Title) -> Unit,
    start: Start,
    onSwitch: (Side) -> Unit,
    onProfiles: () -> Unit,
    onProfileDeleted: () -> Unit,
) {
    val side = LocalContext.current.side
    val sections = remember { Section.of(side) }
    val tabs = remember { Section.entries.associateWith { FocusRequester() } }
    val profile = remember { FocusRequester() }
    val app = remember { FocusRequester() }
    var inGrid by remember { mutableStateOf(false) }

    // What waits for the parental code, and why it does
    val context = LocalContext.current
    var asked by remember { mutableStateOf<Pair<Int, () -> Unit>?>(null) }
    fun unlocked(@StringRes reason: Int, action: () -> Unit) {
        if (context.isLocked) asked = reason to action else action()
    }
    asked?.let { (reason, action) -> AskCode(reason, onAllowed = action, onDismiss = { asked = null }) }
    // Until the user leaves the settings, or the app. A code created there does not close them.
    var showSettings by remember(section) { mutableStateOf(!context.isLocked) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { showSettings = !context.isLocked }
    val openSettings = {
        unlocked(R.string.to_settings) {
            tabs.getValue(Section.SETTINGS).requestFocus() // the button goes away
            showSettings = true
        }
    }

    LaunchedEffect(Unit) {
        when (start) {
            Start.TAB -> tabs.getValue(section)
            Start.PROFILE -> profile
            Start.APP -> app
        }.requestFocus()
    }
    // Back goes up to the tabs first, then leaves the app
    BackHandler(enabled = inGrid) { tabs.getValue(section).requestFocus() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = EDGE_X, end = EDGE_X, top = EDGE_Y, bottom = 8.dp)
                // From below, always to the tab: not to the profile, nor to the name of the app
                .focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Up) tabs.getValue(section).requestFocus() } }
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SideButton(
                onSelect = { unlocked(it.reason) { onSwitch(it) } },
                Modifier.focusRequester(app),
            )
            TabRow(
                selectedTabIndex = sections.indexOf(section),
                modifier = Modifier.focusRestorer(tabs.getValue(section)),
            ) {
                for (entry in sections) {
                    Tab(
                        selected = entry == section,
                        onFocus = { onSection(entry) },
                        onClick = { if (entry == Section.SETTINGS && !showSettings) openSettings() },
                        modifier = Modifier.focusRequester(tabs.getValue(entry)),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(entry.label), style = MaterialTheme.typography.titleSmall)
                            if (entry == Section.SETTINGS && context.isLocked) Lock(12.dp)
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            ProfileButton({ unlocked(R.string.to_change_profile, onProfiles) }, Modifier.focusRequester(profile))
        }
        // A new grid for each list, so that none inherits the focus of another
        key(section) {
            Column(Modifier.onFocusChanged { inGrid = it.hasFocus }) {
                val state = scroll.getValue(section)
                when (section) {
                    Section.SEARCH -> {
                        TextInput(
                            text = model.query,
                            hint = stringResource(
                                when (side) {
                                    Side.STREAM -> R.string.search_hint
                                    Side.ANIME -> R.string.search_anime_hint
                                    Side.CHILDREN -> R.string.search_children_hint
                                },
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            onDone = model::search,
                            modifier = Modifier.padding(horizontal = EDGE_X, vertical = 8.dp),
                        )
                        model.results?.let { results ->
                            // From the top again for each search
                            key(results) {
                                val alone = results.entries.singleOrNull()
                                if (alone == null) {
                                    val states = remember { results.mapValues { LazyListState() } }
                                    SourceRows(results, states, R.string.no_results, onOpen)
                                } else {
                                    SiteGrid(
                                        alone.value, rememberLazyGridState(), R.string.no_results, onOpen,
                                        isWide = alone.key == Category.ANIME_SAMA,
                                    )
                                }
                            }
                        }
                    }
                    Section.WATCHING -> WatchingGrid(state, onOpen)
                    Section.FAVORITES -> FavoritesGrid(state, onOpen)
                    Section.SETTINGS -> if (!showSettings) LockedSettings(openSettings) else SettingsScreen(
                        onSiteChanged = model::reload,
                        onProfileDeleted = onProfileDeleted,
                        onDefaultOrder = {
                            model.sortByDefault(it)
                            for (list in sections) if (list.category != null) scroll.getValue(list).requestScrollToItem(0)
                            rowScroll.values.forEach { state -> state.requestScrollToItem(0) }
                        },
                    )
                    else -> {
                        // The anime have a list for each source that is on
                        val sources = if (section == Section.ANIME) LocalContext.current.settings.sources else listOf(requireNotNull(section.category))
                        val category = sources.first()
                        val lists = sources.associateWith(model::list)
                        val toStart = {
                            state.requestScrollToItem(0)
                            rowScroll.values.forEach { it.requestScrollToItem(0) }
                        }
                        SortRow(
                            model.order(category),
                            onSelect = {
                                model.sort(category, it)
                                toStart()
                            },
                        ) {
                            Filters(
                                category,
                                model.filter(category),
                                onSelect = {
                                    model.filter(category, it)
                                    toStart()
                                },
                            )
                        }
                        LaunchedEffect(lists) { lists.values.forEach(TitleList::loadMore) }
                        // A new grid for each order, so that none selects a title of another
                        key(lists) {
                            if (lists.size > 1) SourceRows(lists, rowScroll, R.string.no_titles, onOpen)
                            else SiteGrid(lists.getValue(category), state, R.string.no_titles, onOpen, isWide = category == Category.ANIME_SAMA)
                        }
                    }
                }
            }
        }
    }
}

/** Why the parental code is asked to go to this side. */
@get:StringRes
private val Side.reason
    get() = when (this) {
        Side.STREAM -> R.string.to_stream
        Side.ANIME -> R.string.to_anime
        Side.CHILDREN -> R.string.parental_code // never asked
    }

@Composable
private fun Lock(size: Dp) = Icon(
    painterResource(R.drawable.lock),
    contentDescription = stringResource(R.string.locked),
    modifier = Modifier.size(size),
    tint = MaterialTheme.colorScheme.primary,
)

/** In place of the settings, until the parental code is typed. */
@Composable
private fun LockedSettings(onOpen: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(top = 96.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    Lock(40.dp)
    Text(stringResource(R.string.settings_locked), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick = onOpen) { Text(stringResource(R.string.type_code)) }
}

/**
 * The icon and the name of this side of the app, over those of the others. It opens
 * a menu to go to one of them. It takes the same room on all the sides, so that the
 * tabs stay in place.
 */
@Composable
private fun SideButton(onSelect: (Side) -> Unit, modifier: Modifier) = Box(Modifier.size(SIDE_WIDTH, SIDE_HEIGHT)) {
    var isOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    // Not in the menu, which does not have the language chosen in the app
    val names = Side.entries.associateWith { stringResource(it.label) }
    Card(
        onClick = { isOpen = true },
        // The icon stays aligned with the lists
        modifier = Modifier.wrapContentSize(Alignment.CenterStart, unbounded = true).offset(x = -SIDE_PADDING).then(modifier),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = colors.surfaceVariant),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, colors.border), shape = shape)),
        scale = CardDefaults.scale(focusedScale = 1f),
    ) {
        Row(
            Modifier.padding(start = SIDE_PADDING, end = 9.dp, top = 5.dp, bottom = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(context.side.icon), contentDescription = null, Modifier.size(SIDE_HEIGHT))
            Column {
                NamePart(names.getValue(context.side), 21.sp, colors.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    context.otherThemes.entries.forEachIndexed { i, (side, theme) ->
                        if (i == 0 && context.isLocked) Lock(12.dp)
                        else if (i == 0) Icon(painterResource(R.drawable.switch_app), stringResource(R.string.switch_app), Modifier.size(12.dp), tint = theme.accent)
                        else NamePart("·", 12.5.sp, colors.onSurfaceVariant)
                        NamePart(names.getValue(side), 12.5.sp, theme.accent)
                    }
                }
            }
        }
    }
    if (isOpen) {
        val below = with(LocalDensity.current) { IntOffset(-SIDE_PADDING.roundToPx(), (SIDE_HEIGHT + 12.dp).roundToPx()) }
        Popup(offset = below, onDismissRequest = { isOpen = false }, properties = PopupProperties(focusable = true)) {
            SideMenu(names, context.side, context.isLocked) {
                isOpen = false
                if (it != context.side) onSelect(it)
            }
        }
    }
}

/** The sides, starting on the first one that is not on screen, unless it needs the parental code. */
@Composable
private fun SideMenu(names: Map<Side, String>, current: Side, isLocked: Boolean, onSelect: (Side) -> Unit) {
    val first = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val start = if (isLocked) current else current.others.first()
    LaunchedEffect(Unit) { first.requestFocus() }
    Column(
        Modifier
            .width(220.dp)
            .popup()
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (side in Side.entries) {
            Card(
                onClick = { onSelect(side) },
                modifier = Modifier.fillMaxWidth().then(if (side == start) Modifier.focusRequester(first) else Modifier),
                shape = CardDefaults.shape(shape),
                colors = CardDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = colors.surfaceVariant),
                border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, colors.border), shape = shape)),
                scale = CardDefaults.scale(focusedScale = 1f),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(painterResource(side.icon), contentDescription = null, Modifier.size(32.dp))
                    Text(names.getValue(side), Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
                    if (side != current && isLocked) Lock(16.dp)
                    if (side == current) Text("✓", color = colors.primary, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun NamePart(text: String, size: TextUnit, color: Color) = Text(
    text,
    color = color,
    fontSize = size,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.sp,
    lineHeight = size * 1.15f,
)

@Composable
private fun SortRow(
    order: Order,
    onSelect: (Order) -> Unit,
    filter: @Composable () -> Unit,
) {
    val orders = Order.of(LocalContext.current.side)
    val labels = orders.associateWith { stringResource(it.label) }
    Row(
        // With a filter, some languages need more than the width of the screen
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = EDGE_X, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Okoo has its own order only
        if (orders.size > 1) {
            Text(
                stringResource(R.string.sort_by),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            Choice(orders, order, label = labels::getValue, onSelect = onSelect)
        }
        filter()
    }
}

@get:StringRes
internal val Category.sourceName get() = if (this == Category.ANIME_SAMA) R.string.anime_sama else R.string.french_manga

@get:StringRes
internal val Order.label
    get() = when (this) {
        Order.NEWEST -> R.string.newest
        Order.TOP_RATED -> R.string.top_rated
        Order.MOST_WATCHED -> R.string.most_watched
    }

@Composable
private fun WatchingGrid(state: LazyGridState, onOpen: (Title) -> Unit) {
    val context = LocalContext.current
    // A title played from here only moves to the front once the user leaves the
    // tab, so that the selection does not jump. Its season can change.
    val opened = remember { context.watching.titles(context.settings.watchingDays) }
    val titles = opened.map(context.watching::current)
    TitleGrid(
        titles, state, onOpen,
        message = if (titles.isEmpty()) R.string.not_watching else null,
        key = { it.seriesKey },
        episode = { title -> context.watching[title]?.let { it.label ?: it.episode?.toString() } },
        isMixed = true,
    )
}

@Composable
private fun FavoritesGrid(state: LazyGridState, onOpen: (Title) -> Unit) {
    val favorites = LocalContext.current.favorites
    // A title removed after opening it here stays, without its star, until the
    // user leaves the tab: the selection does not jump, and a mistake can be undone
    val titles = remember { favorites.titles }
    TitleGrid(titles, state, onOpen, message = if (titles.isEmpty()) R.string.no_favorites else null, isMixed = true)
}

/** A list of the site, which loads more titles while scrolling. */
@Composable
private fun SiteGrid(
    list: TitleList,
    state: LazyGridState,
    @StringRes emptyMessage: Int,
    onOpen: (Title) -> Unit,
    isWide: Boolean = false,
) {
    // Load the next page about three rows before the end
    LaunchedEffect(list.titles.size, list.failed) {
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) + 16 >= list.titles.size }
            .collect { nearEnd -> if (nearEnd) list.loadMore() }
    }
    val focus = LocalFocusManager.current
    val message = when {
        list.failed -> R.string.list_error
        list.loading -> R.string.loading_list
        list.titles.isEmpty() && !list.hasMore -> emptyMessage
        else -> null
    }
    val retry = {
        focus.moveFocus(FocusDirection.Up) // its button is about to go
        list.retry()
    }
    TitleGrid(list.titles, state, onOpen, message, onRetry = if (list.failed) retry else null, isWide = isWide)
}

/** The height of the images of Anime-Sama's lists, for a width of 1. */
private const val WIDE = 9 / 16f

/** The size of a card of this [height]: with a poster of about 2:3 over two lines, or a [wide] image over one. */
@Composable
private fun cardSize(height: Dp, wide: Boolean): DpSize {
    val lines = if (wide) 1 else 2
    val nameHeight = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() * lines } + NAME_PADDING * 2
    return DpSize((height - nameHeight).let { if (wide) it / WIDE else it * 2 / 3 }, height)
}

/** A row of titles for each source of anime, except those that have none. */
@Composable
private fun SourceRows(
    lists: Map<Category, TitleList>,
    states: Map<Category, LazyListState>,
    @StringRes emptyMessage: Int,
    onOpen: (Title) -> Unit,
) {
    val showInfo = LocalContext.current.settings.showInfo
    var selected by remember { mutableStateOf<Title?>(null) }
    val shown = lists.filterValues { it.titles.isNotEmpty() || it.loading || it.failed || it.hasMore }
    if (shown.isEmpty()) {
        Text(
            stringResource(emptyMessage),
            Modifier.fillMaxWidth().padding(24.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = EDGE_Y - GAP)) {
        // Both rows on screen; one alone does not take more room
        val height = maxHeight - (HEADING + GAP * 2) * lists.size
        val rowsWidth = if (showInfo) maxWidth * 0.6f else maxWidth
        Column(Modifier.width(rowsWidth)) {
            for ((source, list) in shown) {
                key(source) {
                    val isWide = source == Category.ANIME_SAMA
                    Text(
                        stringResource(source.sourceName),
                        Modifier.padding(horizontal = EDGE_X).height(HEADING),
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    SourceRow(
                        list, states.getValue(source), isWide,
                        cardSize(height * (if (isWide) 0.42f else 0.58f), isWide),
                        onSelect = { selected = it },
                        onOpen,
                    )
                }
            }
        }
        val described = selected ?: shown.values.firstNotNullOfOrNull { it.titles.firstOrNull() }
        if (showInfo && described != null) {
            InfoPanel(described, Modifier.fillMaxSize().padding(start = rowsWidth + GAP, end = EDGE_X, top = GAP, bottom = GAP))
        }
    }
}

@Composable
private fun SourceRow(
    list: TitleList,
    state: LazyListState,
    isWide: Boolean,
    size: DpSize,
    onSelect: (Title) -> Unit,
    onOpen: (Title) -> Unit,
) {
    val focus = LocalFocusManager.current
    LaunchedEffect(list.titles.size, list.failed) {
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) + 8 >= list.titles.size }
            .collect { nearEnd -> if (nearEnd) list.loadMore() }
    }
    LazyRow(
        state = state,
        modifier = Modifier
            .fillMaxWidth()
            .focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange() } }
            .focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(GAP),
        contentPadding = PaddingValues(horizontal = EDGE_X, vertical = GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(list.titles, key = { it.id }) { title ->
            SiteCard(
                title,
                onClick = { onOpen(title) },
                modifier = Modifier.size(size).onFocusChanged { if (it.isFocused) onSelect(title) },
                isWide = isWide,
            )
        }
        if (list.loading || list.failed) {
            item(key = "footer") {
                Row(
                    Modifier.height(size.height),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(if (list.failed) R.string.list_error else R.string.loading_list),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (list.failed) {
                        Button(
                            onClick = {
                                focus.moveFocus(FocusDirection.Up) // this button is about to go
                                list.retry()
                            },
                        ) { Text(stringResource(R.string.try_again)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TitleGrid(
    titles: List<Title>,
    state: LazyGridState,
    onOpen: (Title) -> Unit,
    @StringRes message: Int?,
    onRetry: (() -> Unit)? = null,
    key: (Title) -> String = { it.id },
    episode: (Title) -> String? = { null }, // the one being watched
    isWide: Boolean = false, // with the images of Anime-Sama's lists
    isMixed: Boolean = false, // with titles of several sources
) {
    val showInfo = LocalContext.current.settings.showInfo
    var selected by remember { mutableStateOf<String?>(null) } // its key
    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = EDGE_Y - GAP).clipToBounds()) {
        val rows = if (isWide) WIDE_ROWS else ROWS
        // Rounded up, or a line of the next row would show
        val rowHeight = with(LocalDensity.current) { ceil(((maxHeight - GAP * (rows + 1)) / rows).toPx()).toDp() }
        val (width, height) = cardSize(rowHeight, isWide)
        // As many columns as it takes for images of this shape
        val columns = if (showInfo) (if (isWide) WIDE_COLUMNS_WITH_INFO else COLUMNS_WITH_INFO) else {
            ((maxWidth - EDGE_X * 2 + GAP) / (width + GAP)).roundToInt().coerceAtLeast(1)
        }
        val gridWidth = if (showInfo) EDGE_X + (width + GAP) * columns else maxWidth
        // The grid goes slightly beyond what is shown, into the rows before and
        // after: up and down only keep the column if the next row is there already
        val hidden = 2.dp
        val margin = hidden + GAP
        val fullRows = with(LocalDensity.current) { margin.toPx() }.let { remember(it) { FullRows(it) } }
        CompositionLocalProvider(LocalBringIntoViewSpec provides fullRows) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = state,
                modifier = Modifier
                    .width(gridWidth)
                    .requiredHeight(maxHeight + hidden * 2)
                    // Right of the last title of a short row, the tabs would be next
                    .focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Right) cancelFocusChange() } }
                    .focusRestorer(),
                contentPadding = PaddingValues(EDGE_X, margin, if (showInfo) GAP else EDGE_X, margin),
                horizontalArrangement = Arrangement.spacedBy(GAP),
                verticalArrangement = Arrangement.spacedBy(GAP),
            ) {
                items(titles, key = key) { title ->
                    SiteCard(
                        title,
                        onClick = { onOpen(title) },
                        modifier = Modifier.height(height).onFocusChanged { if (it.isFocused) selected = key(title) },
                        episode(title),
                        isWide,
                        showSource = isMixed && title.isAnimeSama,
                    )
                }
                if (message != null) {
                    item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                stringResource(message),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            if (onRetry != null) Button(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
                        }
                    }
                }
            }
        }
        val described = titles.find { key(it) == selected } ?: titles.firstOrNull()
        if (showInfo && described != null) {
            InfoPanel(described, Modifier.fillMaxSize().padding(start = gridWidth + GAP, end = EDGE_X, top = GAP, bottom = GAP))
        }
    }
}

/** The card of a title, with what the profile did with it. */
@Composable
private fun SiteCard(
    title: Title,
    onClick: () -> Unit,
    modifier: Modifier,
    episode: String? = null,
    isWide: Boolean = false,
    showSource: Boolean = false,
) {
    val context = LocalContext.current
    // For a season, of the last episode played: the others may not be seen
    val video = videoKey(title.id, context.watching[title]?.episode)
    TitleCard(
        title,
        title in context.favorites,
        episode,
        played = context.progress.played(video),
        isSeen = !title.isSeries && context.progress.isSeen(video),
        isWide,
        showSource,
        onClick,
        modifier,
    )
}

@Composable
private fun TitleCard(
    title: Title,
    isFavorite: Boolean,
    episode: String?,
    played: Float?,
    isSeen: Boolean,
    isWide: Boolean,
    showSource: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, MaterialTheme.colorScheme.border), shape = shape)),
        scale = CardDefaults.scale(focusedScale = 1.08f),
    ) {
        Box(Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.surfaceVariant)) {
            AsyncImage(
                model = title.poster,
                contentDescription = null, // the name is right below
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (isFavorite) Badge("★", R.string.favorite, STAR, Modifier.align(Alignment.TopEnd))
            if (isSeen) Badge("✓", R.string.seen, SEEN_COLOR, Modifier.align(Alignment.TopStart))
            if (showSource) {
                Text(
                    stringResource(R.string.anime_sama),
                    Modifier.align(Alignment.BottomStart).padding(6.dp).background(Color.Black.copy(alpha = 0.7f), CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (played != null) ProgressBar(played, Modifier.align(Alignment.BottomStart))
        }
        // The season has its own line, as the end of a long name is cut
        val name = displayName(title.name)
        val series = if (title.part != null) title.seriesName ?: name else if (title.season != null) name.substringBeforeLast(" - ") else name
        val number = title.season
        val season = if (episode != null && number != null) {
            stringResource(R.string.season_and_episode, number, episode)
        } else {
            title.part?.let { displayName(it) } ?: name.removePrefix(series).removePrefix(" - ")
        }
        val lines = if (season.isEmpty() && !isWide) 2 else 1
        Column(Modifier.padding(NAME_PADDING)) {
            CardText(series, lines)
            if (season.isNotEmpty()) CardText(season, lines)
        }
    }
}

@Composable
private fun Badge(text: String, @StringRes label: Int, color: Color, modifier: Modifier = Modifier) {
    val description = stringResource(label)
    Text(
        text,
        modifier
            .padding(6.dp)
            .background(Color.Black.copy(alpha = 0.7f), CircleShape)
            .padding(horizontal = 7.dp, vertical = 2.dp)
            .semantics { contentDescription = description },
        color = color,
        style = MaterialTheme.typography.titleMedium,
    )
}

@Composable
private fun CardText(text: String, lines: Int) = Text(
    text,
    color = MaterialTheme.colorScheme.onSurface,
    style = MaterialTheme.typography.bodySmall,
    minLines = lines,
    maxLines = lines,
    overflow = TextOverflow.Ellipsis,
)
