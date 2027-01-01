package io.github.damienjacinto.fs11

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.key

/** Shows the seasons and episodes of a series: see [intent]. */
class SeriesActivity : ComponentActivity() {
    private val model by viewModels<SeriesViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (model.season == null) {
            val id = requireNotNull(intent.getStringExtra(EXTRA_ID))
            val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
            val title = Title(id, name, intent.getStringExtra(EXTRA_POSTER), isSeries = true, part = intent.getStringExtra(EXTRA_PART))
            // The lists of Anime-Sama and Okoo have whole series: go on with the last season watched
            val season = if (title.isWhole) watching.current(title) else title
            watching[season]?.version?.let { model.version = it }
            model.open(season)
        }
        setContent {
            Fs11Theme {
                key(model.visit) {
                    SeriesScreen(model, onPlay = { season, version, episode ->
                        model.played = season to episode.number
                        startActivity(PlayerActivity.intent(this, season, version, episode.number))
                    })
                }
            }
        }
    }

    /** Back from a video, which may have gone on to other episodes. */
    override fun onRestart() {
        super.onRestart()
        val (season, episode) = model.played ?: return
        model.played = null
        val last = watching[watching.current(season)] ?: return
        if (last.title.id == season.id && last.episode == episode) return
        if (last.title.id != season.id) model.open(last.title)
        model.visit++
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_POSTER = "poster"
        private const val EXTRA_PART = "part"

        /** To choose an episode of this season, or of another one of the series. */
        fun intent(context: Context, season: Title): Intent = Intent(context, SeriesActivity::class.java)
            .putExtra(EXTRA_ID, season.id)
            .putExtra(EXTRA_NAME, season.name)
            .putExtra(EXTRA_POSTER, season.poster)
            .putExtra(EXTRA_PART, season.part)
    }
}
