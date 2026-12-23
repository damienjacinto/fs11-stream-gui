package io.github.damienjacinto.fs11

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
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

private enum class Section(@param:StringRes val label: Int, val category: Category?) {
    FILMS(R.string.films, Category.FILMS),
    SERIES(R.string.series, Category.SERIES),
    TOP_SERIES(R.string.top_series, Category.TOP_SERIES),
    SEARCH(R.string.search, null),
}

/** The lists of the site and the search as tabs, with a grid of posters under them. */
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
                val category = section.category
                if (category != null) {
                    val list = model.list(category)
                    LaunchedEffect(list) { list.loadMore() }
                    TitleGrid(list, scroll.getValue(section), R.string.no_titles, onOpen)
                } else {
                    SearchField(model.query, onSearch = model::search)
                    model.results?.let { results ->
                        // From the top again for each search
                        key(results) { TitleGrid(results, rememberLazyGridState(), R.string.no_results, onOpen) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: TextFieldState, onSearch: () -> Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    BasicTextField(
        state = query,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        // OK opens the keyboard, so that it does not when only passing by. The
        // field accepts no keyboard at all until this becomes true.
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, showKeyboardOnFocus = typing),
        onKeyboardAction = {
            keyboard?.hide()
            onSearch()
        },
        modifier = Modifier
            .padding(horizontal = EDGE_X, vertical = 8.dp)
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                if (!focused) typing = false
            }
            // The field would keep these keys for its cursor
            .onPreviewKeyEvent { event ->
                val direction = when (event.key) {
                    Key.DirectionUp -> FocusDirection.Up
                    Key.DirectionDown -> FocusDirection.Down
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (event.type == KeyEventType.KeyUp) {
                            typing = true
                            keyboard?.show() // if it was closed since
                        }
                        return@onPreviewKeyEvent true
                    }
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) focus.moveFocus(direction)
                true
            },
        decorator = { field ->
            Box(
                Modifier
                    .background(MaterialTheme.colorScheme.surface, shape)
                    .border(
                        if (focused) 3.dp else 1.dp,
                        if (focused) MaterialTheme.colorScheme.border else MaterialTheme.colorScheme.surfaceVariant,
                        shape,
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                if (query.text.isEmpty()) {
                    Text(
                        stringResource(R.string.search_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                field()
            }
        },
    )
}

@Composable
private fun TitleGrid(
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
    LazyVerticalGrid(
        columns = GridCells.Adaptive(130.dp),
        state = state,
        modifier = Modifier.fillMaxSize().focusRestorer(),
        contentPadding = PaddingValues(start = EDGE_X, end = EDGE_X, top = 16.dp, bottom = EDGE_Y),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        items(list.titles, key = { it.id }) { title -> TitleCard(title, onClick = { onOpen(title) }) }
        val message = when {
            list.failed -> R.string.list_error
            list.loading -> R.string.loading_list
            list.titles.isEmpty() && !list.hasMore -> emptyMessage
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
