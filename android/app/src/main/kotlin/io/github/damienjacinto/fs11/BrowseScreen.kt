package io.github.damienjacinto.fs11

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text
import coil3.compose.AsyncImage

private val STAR = Color(0xFFFFD43B)

private enum class Section(@param:StringRes val label: Int, val category: Category?) {
    FILMS(R.string.films, Category.FILMS),
    SERIES(R.string.series, Category.SERIES),
    SEARCH(R.string.search, null),
    FAVORITES(R.string.favorites, null),
    SETTINGS(R.string.settings, null),
}

/** The lists of the site, the search, the favorites and the settings as tabs. */
@Composable
fun BrowseScreen(onOpen: (Title) -> Unit, model: BrowseViewModel = viewModel()) {
    var section by rememberSaveable { mutableStateOf(Section.FILMS) }
    val tabs = remember { Section.entries.associateWith { FocusRequester() } }
    val scroll = remember { Section.entries.associateWith { LazyGridState() } }
    var inGrid by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { tabs.getValue(section).requestFocus() }
    // Back goes up to the tabs first, then leaves the app
    BackHandler(enabled = inGrid) { tabs.getValue(section).requestFocus() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.padding(start = EDGE_X, end = EDGE_X, top = EDGE_Y, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.app_name),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge,
            )
            TabRow(
                selectedTabIndex = section.ordinal,
                modifier = Modifier.focusRestorer(tabs.getValue(section)),
            ) {
                for (entry in Section.entries) {
                    Tab(
                        selected = entry == section,
                        onFocus = { section = entry },
                        modifier = Modifier.focusRequester(tabs.getValue(entry)),
                    ) {
                        Text(
                            stringResource(entry.label),
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
        }
        // A new grid for each list, so that none inherits the focus of another
        key(section) {
            Column(Modifier.onFocusChanged { inGrid = it.hasFocus }) {
                val state = scroll.getValue(section)
                when (section) {
                    Section.SEARCH -> {
                        TextInput(
                            text = model.query,
                            hint = stringResource(R.string.search_hint),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            onDone = model::search,
                            modifier = Modifier.padding(horizontal = EDGE_X, vertical = 8.dp),
                        )
                        model.results?.let { results ->
                            // From the top again for each search
                            key(results) { SiteGrid(results, rememberLazyGridState(), R.string.no_results, onOpen) }
                        }
                    }
                    Section.FAVORITES -> FavoritesGrid(state, onOpen)
                    Section.SETTINGS -> SettingsScreen(
                        onSiteChanged = model::reload,
                        onDefaultOrder = {
                            model.sortByDefault(it)
                            for (section in Section.entries) if (section.category != null) scroll.getValue(section).requestScrollToItem(0)
                        },
                    )
                    else -> {
                        val category = requireNotNull(section.category)
                        val list = model.list(category)
                        SortRow(
                            model.order(category),
                            onSelect = {
                                model.sort(category, it)
                                state.requestScrollToItem(0)
                            },
                        )
                        LaunchedEffect(list) { list.loadMore() }
                        // A new grid for each order, so that none selects a title of another
                        key(list) { SiteGrid(list, state, R.string.no_titles, onOpen) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SortRow(order: Order, onSelect: (Order) -> Unit) {
    val labels = Order.entries.associateWith { stringResource(it.label) }
    Row(
        Modifier.padding(horizontal = EDGE_X, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.sort_by),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Choice(Order.entries, order, label = labels::getValue, onSelect = onSelect)
    }
}

@get:StringRes
internal val Order.label
    get() = when (this) {
        Order.NEWEST -> R.string.newest
        Order.TOP_RATED -> R.string.top_rated
        Order.MOST_WATCHED -> R.string.most_watched
        Order.A_TO_Z -> R.string.a_to_z
    }

@Composable
private fun FavoritesGrid(state: LazyGridState, onOpen: (Title) -> Unit) {
    val favorites = LocalContext.current.favorites
    // A title removed after opening it here stays, without its star, until the
    // user leaves the tab: the selection does not jump, and a mistake can be undone
    val titles = remember { favorites.titles }
    TitleGrid(titles, state, onOpen, message = if (titles.isEmpty()) R.string.no_favorites else null)
}

/** A list of the site, which loads more titles while scrolling. */
@Composable
private fun SiteGrid(
    list: TitleList,
    state: LazyGridState,
    @StringRes emptyMessage: Int,
    onOpen: (Title) -> Unit,
) {
    // Load the next page about two rows before the end
    LaunchedEffect(list.titles.size, list.failed) {
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) + 12 >= list.titles.size }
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
    TitleGrid(list.titles, state, onOpen, message, onRetry = if (list.failed) retry else null)
}

@Composable
private fun TitleGrid(
    titles: List<Title>,
    state: LazyGridState,
    onOpen: (Title) -> Unit,
    @StringRes message: Int?,
    onRetry: (() -> Unit)? = null,
) {
    val favorites = LocalContext.current.favorites
    LazyVerticalGrid(
        columns = GridCells.Adaptive(130.dp),
        state = state,
        modifier = Modifier.fillMaxSize().focusRestorer(),
        contentPadding = PaddingValues(start = EDGE_X, end = EDGE_X, top = 16.dp, bottom = EDGE_Y),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(titles, key = { it.id }) { title ->
            TitleCard(title, title in favorites, onClick = { onOpen(title) })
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

@Composable
private fun TitleCard(title: Title, isFavorite: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, MaterialTheme.colorScheme.border), shape = shape)),
        scale = CardDefaults.scale(focusedScale = 1.08f),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2 / 3f).background(MaterialTheme.colorScheme.surfaceVariant)) {
            AsyncImage(
                model = title.poster,
                contentDescription = null, // the name is right below
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (isFavorite) {
                val description = stringResource(R.string.favorite)
                Text(
                    "★",
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                        .semantics { contentDescription = description },
                    color = STAR,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        Text(
            displayName(title.name),
            Modifier.padding(10.dp),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
