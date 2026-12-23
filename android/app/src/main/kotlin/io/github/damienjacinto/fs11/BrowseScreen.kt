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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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

// TVs can crop the edges of the screen
private val EDGE_X = 48.dp
private val EDGE_Y = 27.dp

@get:StringRes
private val Category.label
    get() = when (this) {
        Category.FILMS -> R.string.films
        Category.SERIES -> R.string.series
        Category.TOP_SERIES -> R.string.top_series
    }

/** The lists of the site as tabs, with a grid of posters under them. */
@Composable
fun BrowseScreen(onOpen: (Title) -> Unit, model: BrowseViewModel = viewModel()) {
    var category by rememberSaveable { mutableStateOf(Category.FILMS) }
    val tabs = remember { Category.entries.associateWith { FocusRequester() } }
    val scroll = remember { Category.entries.associateWith { LazyGridState() } }
    var inGrid by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { tabs.getValue(category).requestFocus() }
    // Back goes up to the tabs first, then leaves the app
    BackHandler(enabled = inGrid) { tabs.getValue(category).requestFocus() }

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
                selectedTabIndex = category.ordinal,
                modifier = Modifier.focusRestorer(tabs.getValue(category)),
            ) {
                for (entry in Category.entries) {
                    Tab(
                        selected = entry == category,
                        onFocus = { category = entry },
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
        key(category) {
            TitleGrid(
                list = model.list(category),
                state = scroll.getValue(category),
                onLoadMore = { model.loadMore(category) },
                onRetry = { model.retry(category) },
                onOpen = onOpen,
                modifier = Modifier.onFocusChanged { inGrid = it.hasFocus },
            )
        }
    }
}

@Composable
private fun TitleGrid(
    list: ListState,
    state: LazyGridState,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (Title) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Load the next page about two rows before the end
    LaunchedEffect(list.titles.size, list.failed) {
        snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) + 12 >= list.titles.size }
            .collect { nearEnd -> if (nearEnd) onLoadMore() }
    }
    val focus = LocalFocusManager.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(130.dp),
        state = state,
        modifier = modifier.fillMaxSize().focusRestorer(),
        contentPadding = PaddingValues(start = EDGE_X, end = EDGE_X, top = 16.dp, bottom = EDGE_Y),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(list.titles, key = { it.id }) { title -> TitleCard(title, onClick = { onOpen(title) }) }
        val message = when {
            list.failed -> R.string.list_error
            list.loading -> R.string.loading_list
            list.titles.isEmpty() && !list.hasMore -> R.string.no_titles
            else -> null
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
                    if (list.failed) {
                        Button(
                            onClick = {
                                focus.moveFocus(FocusDirection.Up) // this button is about to go
                                onRetry()
                            },
                        ) { Text(stringResource(R.string.try_again)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TitleCard(title: Title, onClick: () -> Unit) {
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

private val SEASON = Regex("""\bsaison\s+(\d+)""", RegexOption.IGNORE_CASE)

/** Names come from the site in French; only "Saison N" can be translated. */
@Composable
private fun displayName(name: String): String {
    if (name.isEmpty()) return stringResource(R.string.untitled)
    val match = SEASON.find(name) ?: return name
    return name.replaceRange(match.range, stringResource(R.string.season, match.groupValues[1]))
}
