package io.github.damienjacinto.fs11

import android.app.Activity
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plays one film. It is started with the film's number in [EXTRA_ID]; until the
 * app has lists to choose from, it plays [DEMO_FILM] otherwise.
 */
@OptIn(UnstableApi::class)
class PlayerActivity : Activity() {
    private val scope = MainScope()
    private val site = Site("fs11.site", WebHttp)
    private lateinit var playerView: PlayerView
    private lateinit var messageView: TextView

    private var player: ExoPlayer? = null
    private var loading: Job? = null
    private var filmId = DEMO_FILM
    private var position = C.TIME_UNSET // where to start or resume
    private var playWhenReady = true

    /** Players not tried yet, the current one first, with their embed pages. */
    private var sources: List<Pair<Provider, String>> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.player)
        playerView = findViewById(R.id.player)
        messageView = findViewById(R.id.message)
        filmId = readId(intent)
        position = savedInstanceState?.getLong(STATE_POSITION, C.TIME_UNSET) ?: C.TIME_UNSET
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val id = readId(intent)
        // Opening the app again from the home screen is not a new choice
        if (!intent.hasExtra(EXTRA_ID) || id == filmId) return
        setIntent(intent)
        stop()
        filmId = id
        position = C.TIME_UNSET
        playWhenReady = true
        // onStart follows if the app was in the background
        if (started) load()
    }

    private var started = false

    override fun onStart() {
        super.onStart()
        started = true
        load()
    }

    override fun onStop() {
        super.onStop()
        started = false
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

    private fun readId(intent: Intent): String =
        intent.getStringExtra(EXTRA_ID)?.takeIf { id -> id.isNotEmpty() && id.all { it in '0'..'9' } } ?: DEMO_FILM

    private fun load() {
        loading?.cancel()
        showMessage(getString(R.string.loading))
        loading = scope.launch {
            val embeds = try {
                withContext(Dispatchers.IO) { site.filmEmbeds(filmId) }
            } catch (e: IOException) {
                Log.e(TAG, "Film $filmId: no answer from the site", e)
                showMessage(getString(R.string.site_error))
                return@launch
            }
            Log.i(TAG, "Film $filmId: ${embeds.keys}")
            sources = embeds.toList()
            playFirstSource()
        }
    }

    /** Play the first of [sources] that gives a playlist. */
    private suspend fun playFirstSource() {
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
                showMessage("")
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "${sources.first().first}: ${error.errorCodeName}", error)
                stop() // keeps the position for the next player
                dropFirstSource()
                loading = scope.launch { playFirstSource() }
            }
        })
        player.setMediaSource(media, position)
        player.playWhenReady = playWhenReady
        player.prepare()
    }

    /** Stop loading or playing, and remember where the film was. */
    private fun stop() {
        loading?.cancel()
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
    }

    companion object {
        private const val TAG = "FS11"
        private const val EXTRA_ID = "id"
        private const val STATE_POSITION = "position"
        private const val DEMO_FILM = "15141140"
    }
}
