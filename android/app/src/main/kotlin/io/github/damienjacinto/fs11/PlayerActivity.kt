package io.github.damienjacinto.fs11

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.PlayerView
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Plays one film or episode: see [intent]. */
@OptIn(UnstableApi::class)
class PlayerActivity : Activity() {
    private val scope = MainScope()
    private lateinit var playerView: PlayerView
    private lateinit var messageView: TextView

    private var player: ExoPlayer? = null
    private var loading: Job? = null
    private var startTimer: Job? = null
    private lateinit var id: String
    private var version: Version? = null // for an episode
    private var episode = 0
    private var position = C.TIME_UNSET // where to start or resume
    private var playWhenReady = true

    /** Players not tried yet, the current one first, with their embed pages. */
    private var sources: List<Pair<Provider, String>> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.player)
        playerView = findViewById(R.id.player)
        messageView = findViewById(R.id.message)
        id = requireNotNull(intent.getStringExtra(EXTRA_ID))
        version = intent.getStringExtra(EXTRA_VERSION)?.let(Version::valueOf)
        episode = intent.getIntExtra(EXTRA_EPISODE, 0)
        position = savedInstanceState?.getLong(STATE_POSITION, C.TIME_UNSET) ?: C.TIME_UNSET
    }

    override fun onStart() {
        super.onStart()
        load()
    }

    override fun onStop() {
        super.onStop()
        stop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_POSITION, player?.currentPosition ?: position)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun load() {
        loading?.cancel()
        showMessage(getString(R.string.loading))
        loading = scope.launch {
            val site = currentSite.get()
            val embeds = try {
                withContext(Dispatchers.IO) { embeds(site) }
            } catch (e: IOException) {
                Log.e(TAG, "${describe()}: no answer from the site", e)
                showMessage(getString(R.string.site_error))
                return@launch
            }
            Log.i(TAG, "${describe()}: ${embeds.keys}")
            sources = embeds.toList()
            playFirstSource(site)
        }
    }

    private fun embeds(site: Site): Map<Provider, String> {
        val version = version ?: return site.filmEmbeds(id)
        return site.episodes(id)[version]?.find { it.number == episode }?.embeds.orEmpty()
    }

    private fun describe() = if (version == null) "Film $id" else "Series $id $version episode $episode"

    /** Play the first of [sources] that gives a playlist. */
    private suspend fun playFirstSource(site: Site) {
        while (sources.isNotEmpty()) {
            val (provider, embed) = sources.first()
            val stream = try {
                withContext(Dispatchers.IO) {
                    provider.findPlaylist(WebHttp.get(embed, site.origin))?.let { Stream(it, embed) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.e(TAG, "$provider: no answer", e)
                null
            }
            if (stream != null) {
                Log.i(TAG, "$provider: playing")
                play(stream)
                return
            }
            Log.w(TAG, "$provider: no video found")
            dropFirstSource()
        }
        showMessage(getString(R.string.no_video))
    }

    private fun dropFirstSource() {
        val failed = sources.first().first
        sources = sources.drop(1)
        val next = sources.firstOrNull()?.first ?: return
        showMessage(getString(R.string.trying_player, failed.label, next.label))
    }

    private fun play(stream: Stream) {
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(mapOf("Referer" to stream.referer))
        val media = HlsMediaSource.Factory(ResolvingDataSource.Factory(http, SignedUrls(stream.url)))
            .createMediaSource(MediaItem.fromUri(stream.url))
        val player = ExoPlayer.Builder(this).build()
        this.player = player
        playerView.player = player
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                val size = player.videoSize
                Log.i(TAG, "First image: ${size.width}x${size.height} at ${player.currentPosition / 1000} s")
                startTimer?.cancel()
                showMessage("")
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "${sources.first().first}: ${error.errorCodeName}", error)
                tryNextSource()
            }
        })
        player.setMediaSource(media, position)
        player.playWhenReady = playWhenReady
        player.prepare()
        // A server can also keep the player waiting without any error
        startTimer = scope.launch {
            val timeout = if (sources.size > 1) START_TIMEOUT else LAST_START_TIMEOUT
            delay(timeout)
            Log.w(TAG, "${sources.first().first}: no image after ${timeout / 1000} s")
            tryNextSource()
        }
    }

    private fun tryNextSource() {
        stop() // keeps the position for the next player
        dropFirstSource()
        loading = scope.launch { playFirstSource(currentSite.get()) }
    }

    /** Stop loading or playing, and remember where the film was. */
    private fun stop() {
        loading?.cancel()
        startTimer?.cancel()
        player?.let {
            position = it.currentPosition
            playWhenReady = it.playWhenReady
            Log.i(TAG, "Stopped at ${position / 1000} s")
            it.release()
        }
        player = null
        playerView.player = null
    }

    private fun showMessage(text: String) {
        messageView.text = text
        playerView.useController = text.isEmpty() // the controls would cover it
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_VERSION = "version"
        private const val EXTRA_EPISODE = "episode"
        private const val STATE_POSITION = "position"
        private const val START_TIMEOUT = 15_000L // ms
        private const val LAST_START_TIMEOUT = 30_000L // nothing else to try, so wait longer

        /** To play the film with this number on the site. */
        fun intent(context: Context, filmId: String): Intent =
            Intent(context, PlayerActivity::class.java).putExtra(EXTRA_ID, filmId)

        /** To play an episode of the season with this number on the site. */
        fun intent(context: Context, seasonId: String, version: Version, episode: Int): Intent =
            intent(context, seasonId).putExtra(EXTRA_VERSION, version.name).putExtra(EXTRA_EPISODE, episode)
    }
}
