package io.github.damienjacinto.fs11

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels

/** Shows the seasons and episodes of a series: see [intent]. */
class SeriesActivity : ComponentActivity() {
    private val model by viewModels<SeriesViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (model.season == null) {
            val id = requireNotNull(intent.getStringExtra(EXTRA_ID))
            val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
            val season = Title(id, name, intent.getStringExtra(EXTRA_POSTER), isSeries = true)
            watching[season]?.version?.let { model.version = it }
            model.open(season)
        }
        setContent {
            Fs11Theme {
                SeriesScreen(model, onPlay = { season, version, episode ->
                    startActivity(PlayerActivity.intent(this, season, version, episode.number))
                })
            }
        }
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_POSTER = "poster"

        /** To choose an episode of this season, or of another one of the series. */
        fun intent(context: Context, season: Title): Intent = Intent(context, SeriesActivity::class.java)
            .putExtra(EXTRA_ID, season.id)
            .putExtra(EXTRA_NAME, season.name)
            .putExtra(EXTRA_POSTER, season.poster)
    }
}
