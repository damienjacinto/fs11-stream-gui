package io.github.damienjacinto.fs11

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/** The sides of the app. Their names are saved. */
enum class Side(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    STREAM(R.string.side_stream, R.drawable.side_stream),
    ANIME(R.string.side_anime, R.drawable.side_anime),

    /** It has no site yet, only the titles of [Examples]. */
    CHILDREN(R.string.side_children, R.drawable.side_children),
    ;

    val others get() = entries - this
}
