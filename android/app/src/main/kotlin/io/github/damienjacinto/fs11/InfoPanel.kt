package io.github.damienjacinto.fs11

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.io.IOException
import kotlinx.coroutines.delay

private const val PAUSE = 300L // ms on a title before its details are loaded

/** What the site says about [title]. */
@Composable
internal fun InfoPanel(title: Title, modifier: Modifier = Modifier) {
    val cache = LocalContext.current.detailsOf(title)
    var details by remember(title.id) { mutableStateOf(cache.known(title)) }
    var failed by remember(title.id) { mutableStateOf(false) }
    LaunchedEffect(title.id) {
        if (details != null) return@LaunchedEffect
        delay(PAUSE) // not for each title passed on the way to another
        try {
            details = cache.get(title)
        } catch (e: IOException) {
            Log.e(TAG, "No details for ${title.id}", e)
            failed = true
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            displayName(title.name),
            color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleLarge,
        )
        val known = details
        if (known == null) {
            Secondary(stringResource(if (failed) R.string.info_error else R.string.loading_list))
            return@Column
        }
        val age = known.minimumAge.ifEmpty { null }?.let { stringResource(R.string.minimum_age, it) }
        Secondary(listOfNotNull(known.year, known.length, age).filter(String::isNotEmpty).joinToString("  ·  "))
        Secondary(known.genres)
        // Takes the room left by the rest, and is cut if it needs more
        Text(
            known.description.ifEmpty { stringResource(R.string.no_description) },
            Modifier.weight(1f, fill = false),
            color = MaterialTheme.colorScheme.onBackground,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (known.director.isNotEmpty()) Secondary(stringResource(R.string.director, known.director))
        if (known.cast.isNotEmpty()) Secondary(stringResource(R.string.cast, known.cast))
    }
}

@Composable
private fun Secondary(text: String) {
    if (text.isEmpty()) return
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall,
    )
}
