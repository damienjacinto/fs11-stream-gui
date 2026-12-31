package io.github.damienjacinto.fs11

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage

/** The episodes of a season, with its versions and the other seasons above them. */
@Composable
fun SeriesScreen(model: SeriesViewModel, onPlay: (season: Title, version: Version, episode: Episode) -> Unit) {
    val season = model.season ?: return
    val content = remember { FocusRequester() }
    val favorite = remember { FocusRequester() }
    // Go to the episodes when the screen opens, but stay on the seasons when
    // switching between them
    var entered by remember { mutableStateOf(false) }

    Row(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(start = EDGE_X, top = EDGE_Y),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Column(Modifier.width(200.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AsyncImage(
                model = season.poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2 / 3f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            val favorites = LocalContext.current.favorites
            Button(
                onClick = { favorites.toggle(season) },
                modifier = Modifier.fillMaxWidth().focusRequester(favorite),
                enabled = !season.isWholeAnime, // a season is about to replace it
            ) {
                Text(
                    stringResource(if (season in favorites) R.string.remove_favorite else R.string.add_favorite),
                    Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                displayName(season.name),
                Modifier.padding(end = EDGE_X),
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineSmall,
            )
            if (model.seasons.size > 1) Seasons(model.seasons, season, onSelect = model::open)

            val episodes = model.episodes
            // The version chosen may not exist for this season
            val version = model.version.takeIf { episodes?.containsKey(it) == true } ?: episodes?.keys?.firstOrNull()
            when {
                model.failed -> {
                    Message(R.string.episodes_error)
                    Button(onClick = model::retry, modifier = Modifier.focusRequester(content)) {
                        Text(stringResource(R.string.try_again))
                    }
                }
                episodes == null -> Message(R.string.loading_episodes)
                version == null -> Message(R.string.no_episodes)
                else -> {
                    Choice(
                        options = episodes.keys.toList(),
                        selected = version,
                        label = { it.label },
                        onSelect = { model.version = it },
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    key(season.id, version) {
                        Episodes(
                            season, episodes.getValue(version), watched = LocalContext.current.watching[season]?.episode,
                            content, left = favorite,
                            onPlay = { onPlay(season, version, it) },
                        )
                    }
                }
            }
            LaunchedEffect(model.failed, episodes == null) {
                if (!entered && (model.failed || version != null)) {
                    content.requestFocus()
                    entered = !model.failed
                }
            }
        }
    }
}

@Composable
private fun Seasons(seasons: List<Title>, current: Title, onSelect: (Title) -> Unit) {
    val index = seasons.indexOfFirst { it.id == current.id }.coerceAtLeast(0)
    val selected = remember { FocusRequester() }
    LazyRow(
        // Coming from below, go to the season on screen
        modifier = Modifier.focusRestorer(selected),
        state = rememberLazyListState(index),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(start = 4.dp, end = EDGE_X, top = 4.dp, bottom = 4.dp),
    ) {
        items(seasons, key = { it.id }) { season ->
            val isCurrent = season.id == current.id
            val isAlone = seasons.count { it.season == season.season } == 1
            Option(
                if (season.part != null) displayName(season.part) else when (val number = season.season) {
                    null -> displayName(season.name)
                    // Several parts of it: "Season 4", "Season 4 - Final Part"
                    else if !isAlone -> displayName(season.name.removePrefix(season.seriesName.orEmpty()).trimStart(' ', '-', '–', '/', ':'))
                    else -> stringResource(R.string.season, number.toString())
                },
                isSelected = isCurrent,
                onSelect = { onSelect(season) },
                modifier = if (isCurrent) Modifier.focusRequester(selected) else Modifier,
            )
        }
    }
}

@Composable
private fun Episodes(
    season: Title,
    episodes: List<Episode>,
    watched: Int?, // the last one played
    start: FocusRequester, // the one to select first
    left: FocusRequester,
    onPlay: (Episode) -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val progress = LocalContext.current.progress
    val startIndex = episodes.indexOfFirst { it.number == watched }.coerceAtLeast(0)
    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(start),
        state = rememberLazyListState((startIndex - 1).coerceAtLeast(0)), // with the one before
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(start = 8.dp, end = EDGE_X, top = 8.dp, bottom = EDGE_Y),
    ) {
        itemsIndexed(episodes, key = { _, episode -> episode.number }) { index, episode ->
            Card(
                onClick = { onPlay(episode) },
                modifier = Modifier
                    .fillMaxWidth()
                    // Not always at the same height, so it would not be found
                    .focusProperties { this.left = left }
                    .then(if (index == startIndex) Modifier.focusRequester(start) else Modifier),
                shape = CardDefaults.shape(shape),
                colors = CardDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.border(
                    focusedBorder = Border(BorderStroke(3.dp, MaterialTheme.colorScheme.border), shape = shape),
                ),
                scale = CardDefaults.scale(focusedScale = 1.01f),
            ) {
                val number = episodeName(episode)
                val video = videoKey(season.id, episode.number)
                Box {
                    Row(
                        Modifier.height(48.dp).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            (if (episode.number == watched) "▶  " else "") + if (episode.name.isEmpty()) number else "$number - ${episode.name}",
                            Modifier.weight(1f),
                            color = if (episode.number == watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (progress.isSeen(video)) {
                            val seen = stringResource(R.string.seen)
                            Text(
                                "✓",
                                Modifier.semantics { contentDescription = seen },
                                color = SEEN_COLOR,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                    progress.played(video)?.let { ProgressBar(it, Modifier.align(Alignment.BottomStart)) }
                }
            }
        }
    }
}

@Composable
private fun episodeName(episode: Episode) = LocalContext.current.episodeName(episode)

@Composable
private fun Message(text: Int) = Text(
    stringResource(text),
    Modifier.padding(vertical = 16.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodyLarge,
)
