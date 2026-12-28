package io.github.damienjacinto.fs11

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.tv.material3.MaterialTheme

private const val BEGINNING = 60_000L // ms

/** Whether a video stopped at [position] was played to its end, or to its credits. */
internal fun isFinished(position: Long, duration: Long) = position >= duration - duration / 20

/** Whether a video stopped at [position] is worth resuming: neither just started nor finished. */
internal fun isUnfinished(position: Long, duration: Long) = position >= BEGINNING && !isFinished(position, duration)

/** What [Progress] knows a film as, or an [episode] of a season: the same for all its versions. */
internal fun videoKey(id: String, episode: Int?) = if (episode == null) id else "$id/$episode"

/** Remembers where each unfinished video was stopped, in milliseconds, and which ones were seen. */
class Progress(private val saved: SharedPreferences) {
    private var changes by mutableIntStateOf(0) // for the screens to follow

    operator fun get(video: String): Long? = saved.getLong(video, 0).takeIf { it > 0 }

    /** How much of an unfinished video was played, from 0 to 1. Not known for those stopped before version 0.3.34. */
    fun played(video: String): Float? {
        changes
        val duration = saved.getLong(video + DURATION, 0).takeIf { it > 0 } ?: return null
        return get(video)?.let { (it.toFloat() / duration).coerceIn(0f, 1f) }
    }

    /** Whether it was played to the end, and not started again since. */
    fun isSeen(video: String): Boolean {
        changes
        return saved.getBoolean(video + SEEN, false)
    }

    fun save(video: String, position: Long, duration: Long) {
        saved.edit {
            if (isUnfinished(position, duration)) {
                putLong(video, position)
                putLong(video + DURATION, duration)
                remove(video + SEEN)
            } else {
                remove(video)
                remove(video + DURATION)
                // Only looking at its beginning again does not unsee it
                if (isFinished(position, duration)) putBoolean(video + SEEN, true)
            }
        }
        changes++
    }

    private companion object {
        const val DURATION = " duration"
        const val SEEN = " seen"
    }
}

/** How much of a video was [played], from 0 to 1. */
@Composable
internal fun ProgressBar(played: Float, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(6.dp).background(Color.White.copy(alpha = 0.35f))) {
        Box(Modifier.fillMaxWidth(played).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
    }

internal val SEEN_COLOR = Color(0xFF7AE582)
