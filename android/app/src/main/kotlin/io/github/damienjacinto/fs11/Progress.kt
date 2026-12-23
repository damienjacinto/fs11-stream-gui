package io.github.damienjacinto.fs11

import android.content.SharedPreferences
import androidx.core.content.edit

private const val BEGINNING = 60_000L // ms

/** Whether a video stopped at [position] is worth resuming: neither just started nor finished. */
internal fun isUnfinished(position: Long, duration: Long) =
    position >= BEGINNING && position < duration - duration / 20 // the credits

/** Remembers where each unfinished video was stopped, in milliseconds. */
class Progress(private val positions: SharedPreferences) {
    operator fun get(video: String): Long? = positions.getLong(video, 0).takeIf { it > 0 }

    fun save(video: String, position: Long, duration: Long) = positions.edit {
        if (isUnfinished(position, duration)) putLong(video, position) else remove(video)
    }
}
