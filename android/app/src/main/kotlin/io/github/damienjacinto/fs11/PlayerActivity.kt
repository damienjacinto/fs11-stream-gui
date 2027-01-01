package io.github.damienjacinto.fs11

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.isVisible
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.PlayerView
import java.io.IOException
import java.util.Formatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Plays one film or episode: see [intent]. */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {
    private val scope = MainScope()
    private lateinit var playerView: PlayerView
    private lateinit var messageView: TextView
    private lateinit var timeView: TextView
    private lateinit var nextView: View // the message about the next episode

    private var player: ExoPlayer? = null
    private var loading: Job? = null
    private var startTimer: Job? = null
    private var firstImageAt: Long? = null // null until the player shows one
    private var tracks: TrackSelectionParameters? = null // the audio and subtitles chosen
    private var skipTo: Long? = null // where the remote is skipping to
    private var skipping: Job? = null
    private var hidingTime: Job? = null
    private var goingOn: Job? = null // to the next episode
    private lateinit var title: Title // the film, or the season of the episode
    private val id get() = title.id
    private var version: Version? = null // for an episode
    private var episode = 0
    private var label: String? = null // of the episode, if the site has one

    /** The version chosen for an episode says it, and the settings for a film. */
    private val audio
        get() = when (version) {
            null -> settings.audio
            Version.VF -> Audio.FRENCH
            Version.VOSTFR -> Audio.ORIGINAL
        }
    private var position = C.TIME_UNSET // where to start or resume
    private var playWhenReady = true

    /** Players to try, the current one first, with their embed pages. */
    private var sources: List<Pair<Provider, String>> = emptyList()
    private var embeds: Map<Provider, String> = emptyMap() // of the video
    private var available: List<Provider> = emptyList() // the players that have it
    private lateinit var playerButton: ImageButton
    private var choosingPlayer by mutableStateOf(false)

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.inChosenLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.player)
        playerView = findViewById(R.id.player)
        messageView = findViewById(R.id.message)
        timeView = findViewById(R.id.time)
        nextView = findViewById(R.id.next)
        showTheme()
        findViewById<View>(R.id.next_cancel).setOnClickListener { finish() }
        // Without a previous video, that button goes back to the beginning
        playerView.setShowNextButton(false)
        playerView.setShowSubtitleButton(true)
        // Back hides the controls before it leaves the video
        val hideControls = onBackPressedDispatcher.addCallback(this, enabled = false) { playerView.hideController() }
        playerView.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { hideControls.isEnabled = it == View.VISIBLE },
        )
        version = intent.getStringExtra(EXTRA_VERSION)?.let(Version::valueOf)
        title = Title(
            id = requireNotNull(intent.getStringExtra(EXTRA_ID)),
            name = intent.getStringExtra(EXTRA_NAME).orEmpty(),
            poster = intent.getStringExtra(EXTRA_POSTER),
            isSeries = version != null,
            part = intent.getStringExtra(EXTRA_PART),
        )
        addFavoriteButton()
        addPlayerButton()
        episode = intent.getIntExtra(EXTRA_EPISODE, 0)
        @Suppress("DEPRECATION") // the new one needs Android 13
        tracks = intent.getBundleExtra(EXTRA_TRACKS)?.let(TrackSelectionParameters::fromBundle)
        position = savedInstanceState?.getLong(STATE_POSITION, C.TIME_UNSET) ?: progress[video] ?: C.TIME_UNSET
    }

    private fun addFavoriteButton() {
        val buttons = playerView.findViewById<ViewGroup>(androidx.media3.ui.R.id.exo_basic_controls)
        val button = layoutInflater.inflate(R.layout.favorite_button, buttons, false) as ImageButton
        fun show() {
            val isFavorite = title in favorites
            button.setImageResource(if (isFavorite) R.drawable.star else R.drawable.star_outline)
            button.contentDescription = getString(if (isFavorite) R.string.remove_favorite else R.string.add_favorite)
        }
        button.setOnClickListener {
            favorites.toggle(title)
            show()
            playerView.showController() // for a few more seconds
        }
        show()
        buttons.addView(button, 0)
    }

    /** Another player for the video, from where it is: a button next to the favorite one, and a pop-up of those that have it. */
    private fun addPlayerButton() {
        val buttons = playerView.findViewById<ViewGroup>(androidx.media3.ui.R.id.exo_basic_controls)
        playerButton = (layoutInflater.inflate(R.layout.favorite_button, buttons, false) as ImageButton).apply {
            setImageResource(R.drawable.switch_player)
            isVisible = false
            setOnClickListener {
                playerView.hideController()
                choosingPlayer = true
            }
        }
        buttons.addView(playerButton, 1)
        addContentView(
            ComposeView(this).apply {
                setContent {
                    if (choosingPlayer) {
                        Fs11Theme {
                            Dialog(onDismissRequest = { choosingPlayer = false }, DialogProperties(usePlatformDefaultWidth = false)) {
                                val chosen = sources.firstOrNull()?.first
                                FilterChoice(stringResource(R.string.player), available.map { it to it.label }, chosen) {
                                    choosingPlayer = false
                                    if (it != null && it != chosen) switchTo(it)
                                }
                            }
                        }
                    }
                }
            },
            ViewGroup.LayoutParams(0, 0),
        )
    }

    /** The button, with the players that have the video and the one playing it. */
    private fun showPlayers() {
        val playing = sources.firstOrNull()?.first
        playerButton.isVisible = available.isNotEmpty() // also with one, to see which plays it
        playerButton.contentDescription = playing?.let { getString(R.string.player_chosen, it.label) } ?: getString(R.string.player)
    }

    /** Play with [provider], then the others if it does not work, as set. */
    private fun switchTo(provider: Provider) {
        Log.i(TAG, "$provider: chosen")
        stop() // keeps the position and the tracks
        sources = playersToTry(embeds, provider, settings.backup)
        showPlayers()
        showMessage(getString(R.string.loading))
        loading = scope.launch { playFirstSource(catalogOf(title).get()) }
    }

    /** What [progress] knows this video as: the same for all the versions of an episode. */
    private val video get() = videoKey(id, episode.takeIf { version != null })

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

    /** Left and right skip through the video, unless the controls need them. */
    @SuppressLint("RestrictedApi") // a false alarm: this is public in Activity
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val step = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -SKIP
            KeyEvent.KEYCODE_DPAD_RIGHT -> SKIP
            else -> return super.dispatchKeyEvent(event)
        }
        val player = player
        if (player == null || firstImageAt == null || goingOn != null || playerView.isControllerFullyVisible) {
            return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) skip(player, step)
        return true
    }

    private fun skip(player: Player, step: Long) {
        val duration = player.duration
        if (duration == C.TIME_UNSET) return
        val target = ((skipTo ?: player.currentPosition) + step).coerceIn(0, duration)
        skipTo = target
        showTime("${time(target)} / ${time(duration)}")
        // Holding the key moves far at once, so only load where it ends
        skipping?.cancel()
        skipping = scope.launch {
            delay(SKIP_PAUSE)
            player.seekTo(target)
            skipTo = null
        }
    }

    /** The colors of the theme on what is shown over the video. */
    private fun showTheme() {
        val theme = settings.theme
        timeView.setBackgroundColor(theme.surface.copy(alpha = 0.8f).toArgb())
        // As the other pop-ups
        nextView.background = GradientDrawable().apply {
            val density = resources.displayMetrics.density
            setColor(theme.surface.copy(alpha = 0.94f).toArgb())
            setStroke((2 * density).toInt(), theme.muted.copy(alpha = POPUP_BORDER).toArgb())
            cornerRadius = 12 * density
        }
        findViewById<TextView>(R.id.next_time).setTextColor(theme.muted.toArgb())
        val focused = intArrayOf(android.R.attr.state_focused)
        fun shape(color: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = 8 * resources.displayMetrics.density
        }
        for (id in listOf(R.id.next_play, R.id.next_cancel)) {
            val button = findViewById<Button>(id)
            button.setTextColor(ColorStateList(arrayOf(focused, intArrayOf()), intArrayOf(theme.onAccent.toArgb(), Color.WHITE)))
            button.background = StateListDrawable().apply {
                addState(focused, shape(theme.accent.toArgb()).apply { setStroke((2 * resources.displayMetrics.density).toInt(), Color.WHITE) })
                addState(intArrayOf(), shape(theme.line.toArgb()))
            }
        }
        val waiting = playerView.findViewById<ProgressBar>(androidx.media3.ui.R.id.exo_buffering)
        waiting?.indeterminateTintList = ColorStateList.valueOf(theme.accent.toArgb())
    }

    private fun showTime(text: String) {
        timeView.text = text
        timeView.isVisible = true
        hidingTime?.cancel()
        hidingTime = scope.launch {
            delay(TIME_SHOWN)
            timeView.isVisible = false
        }
    }

    private fun time(ms: Long): String = Util.getStringForTime(StringBuilder(), Formatter(Locale.ROOT), ms)

    private fun load() {
        loading?.cancel()
        showMessage(getString(R.string.loading))
        loading = scope.launch {
            val site = catalogOf(title).get()
            val embeds = try {
                withContext(Dispatchers.IO) { embeds(site) }
            } catch (e: IOException) {
                Log.e(TAG, "${describe()}: no answer from the site", e)
                showMessage(getString(R.string.site_error))
                return@launch
            }
            Log.i(TAG, "${describe()}: ${embeds.keys}")
            val first = if (title.isAnimeSama) settings.animeSamaPlayer else settings.firstPlayer
            this@PlayerActivity.embeds = embeds
            available = playersToTry(embeds, first, backup = true).map { it.first }
            sources = playersToTry(embeds, first, settings.backup)
            showPlayers()
            playFirstSource(site)
        }
    }

    private fun embeds(site: Catalog): Map<Provider, String> {
        // Okoo's films are a season of one episode
        val version = version ?: return if (site is Okoo) site.episodes(id)[Version.VF]?.firstOrNull()?.embeds.orEmpty() else (site as Site).filmEmbeds(id, audio)
        val found = site.episodes(id)[version]?.find { it.number == episode }
        label = found?.label
        return found?.embeds.orEmpty()
    }

    private fun describe() = if (version == null) "Film $id" else "Series $id $version episode $episode"

    /** Play the first of [sources] that gives a playlist. */
    private suspend fun playFirstSource(site: Catalog) {
        while (sources.isNotEmpty()) {
            val (provider, embed) = sources.first()
            val stream = try {
                withContext(Dispatchers.IO) {
                    provider.findStream(site.embedPage(embed), site.origin, WebHttp)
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
        showPlayers()
        val next = sources.firstOrNull()?.first ?: return
        showMessage(getString(R.string.trying_player, failed.label, next.label))
    }

    private fun play(stream: Stream) {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(WebHttp.USER_AGENT)
            .setDefaultRequestProperties(mapOf("Referer" to stream.referer))
        val media = HlsMediaSource.Factory(ResolvingDataSource.Factory(http, SignedUrls(stream.url)))
            .setPlaylistParserFactory(TrackNames(audio, ownSubtitles = isAnime))
            .createMediaSource(MediaItem.fromUri(stream.url))
        val movie = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(movie, true) // stops other apps' sound
            .setLoadControl(loadControl())
            .setSeekBackIncrementMs(SKIP)
            .setSeekForwardIncrementMs(SKIP)
            .build()
        tracks?.let { player.trackSelectionParameters = it }
        firstImageAt = null
        this.player = player
        playerView.player = player
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: DecoderReuseEvaluation?,
            ) {
                Log.i(TAG, "Quality: ${format.width}x${format.height} at ${player.currentPosition / 1000} s")
            }
        })
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                val size = player.videoSize
                Log.i(TAG, "First image: ${size.width}x${size.height} at ${player.currentPosition / 1000} s")
                startTimer?.cancel()
                showMessage("")
                // Also called after a skip or a change of quality
                if (firstImageAt != null) return
                firstImageAt = SystemClock.elapsedRealtime()
                watching.add(title, version, episode.takeIf { version != null }, label)
                if (position != C.TIME_UNSET && position > 0) showTime(getString(R.string.resuming, time(position)))
            }

            override fun onTracksChanged(tracks: Tracks) {
                val chosen = tracks.groups.filter { it.isSelected && it.type in listOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_TEXT) }
                Log.i(TAG, "Tracks: ${chosen.map { it.getTrackFormat(0).label }}")
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playerView.keepScreenOn = isPlaying // no screen saver
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_BUFFERING && firstImageAt != null) {
                    Log.i(TAG, "Waiting for the video at ${player.currentPosition / 1000} s")
                }
                if (state != Player.STATE_ENDED) return
                Log.i(TAG, "Finished")
                version?.let(::goOn) ?: finish()
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "${sources.first().first}: ${error.errorCodeName}", error)
                val worked = firstImageAt?.let { SystemClock.elapsedRealtime() - it > WORKED } ?: false
                if (worked) renewSource() else tryNextSource()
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

    /** Loads far ahead, as memory allows: the servers are slow at times. */
    private fun loadControl() = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            LOADED_AHEAD,
            LOADED_AHEAD,
            DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
            LOADED_AFTER_WAIT,
        )
        .setTargetBufferBytes((Runtime.getRuntime().maxMemory() / 3).coerceAtMost(MAX_LOADED_BYTES).toInt())
        .build()

    /** Links expire, after 4 hours on Vidzy: get another one from the same player. */
    private fun renewSource() {
        Log.i(TAG, "${sources.first().first}: getting a new link")
        stop()
        showMessage(getString(R.string.loading))
        loading = scope.launch { playFirstSource(catalogOf(title).get()) }
    }

    private fun tryNextSource() {
        stop() // keeps the position for the next player
        dropFirstSource()
        loading = scope.launch { playFirstSource(catalogOf(title).get()) }
    }

    /** Stop loading or playing, and remember where the video was and its tracks. */
    private fun stop() {
        loading?.cancel()
        startTimer?.cancel()
        skipping?.cancel()
        goingOn?.cancel()
        goingOn = null
        nextView.isVisible = false
        player?.let {
            position = skipTo ?: it.currentPosition
            tracks = it.trackSelectionParameters
            if (it.duration != C.TIME_UNSET) progress.save(video, position, it.duration)
            playWhenReady = it.playWhenReady
            Log.i(TAG, "Stopped at ${position / 1000} s, ${it.totalBufferedDuration / 1000} s loaded ahead")
            it.release()
        }
        skipTo = null
        player = null
        playerView.player = null
        playerView.keepScreenOn = false
    }

    /** Offer the next episode for a few seconds, then play it. Back leaves, as always. */
    private fun goOn(version: Version) {
        if (goingOn != null) return
        playerView.hideController()
        playerView.useController = false
        playerView.keepScreenOn = true
        goingOn = scope.launch {
            val site = catalogOf(title).get()
            val next = try {
                withTimeoutOrNull(NEXT_TIMEOUT) { withContext(Dispatchers.IO) { site.next(title, version, episode) } }
            } catch (e: IOException) {
                Log.e(TAG, "${describe()}: no answer about the next one", e)
                null
            }
            Log.i(TAG, "Next: ${next?.let { (season, number) -> "${season.id} episode ${number.number}" }}")
            if (next == null) {
                finish()
                return@launch
            }
            val (season, following) = next
            val number = following.number
            val name = "${displayName(season.name)} - ${episodeName(following)}"
            findViewById<TextView>(R.id.next_name).text = name
            val button = findViewById<Button>(R.id.next_play)
            button.setOnClickListener { play(season, version, number) }
            nextView.isVisible = true
            button.requestFocus()
            for (seconds in NEXT_AFTER downTo 1) {
                findViewById<TextView>(R.id.next_time).text = getString(R.string.next_in, seconds)
                delay(1000)
            }
            play(season, version, number)
        }
    }

    private fun play(season: Title, version: Version, episode: Int) {
        if (isFinishing) return
        stop() // one video at a time
        startActivity(
            intent(this, season, version, episode).putExtra(EXTRA_TRACKS, tracks?.toBundle())
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION),
        )
        finish()
    }

    private fun showMessage(text: String) {
        messageView.text = text
        // These would cover it
        val playing = text.isEmpty()
        playerView.useController = playing
        playerView.setShowBuffering(if (playing) PlayerView.SHOW_BUFFERING_WHEN_PLAYING else PlayerView.SHOW_BUFFERING_NEVER)
        if (!playing) timeView.isVisible = false
    }

    companion object {
        private const val LOADED_AHEAD = 5 * 60_000 // ms
        private const val LOADED_AFTER_WAIT = 8_000 // ms, so as not to stop again at once
        private const val MAX_LOADED_BYTES = 200L * 1024 * 1024
        private const val EXTRA_ID = "id"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_POSTER = "poster"
        private const val EXTRA_PART = "part"
        private const val EXTRA_VERSION = "version"
        private const val EXTRA_EPISODE = "episode"
        private const val EXTRA_TRACKS = "tracks"
        private const val STATE_POSITION = "position"
        private const val SKIP = 10_000L // ms
        private const val SKIP_PAUSE = 500L // ms
        private const val TIME_SHOWN = 2_500L // ms
        private const val NEXT_AFTER = 10 // seconds to cancel the next episode
        private const val NEXT_TIMEOUT = 15_000L // ms to find it
        private const val WORKED = 30_000L // ms, long enough to trust a player again after an error
        private const val START_TIMEOUT = 15_000L // ms
        private const val LAST_START_TIMEOUT = 30_000L // nothing else to try, so wait longer

        /** To play a film. */
        fun intent(context: Context, film: Title): Intent = Intent(context, PlayerActivity::class.java)
            .putExtra(EXTRA_ID, film.id)
            .putExtra(EXTRA_NAME, film.name)
            .putExtra(EXTRA_POSTER, film.poster)
            .putExtra(EXTRA_PART, film.part)

        /** To play an episode of a season. */
        fun intent(context: Context, season: Title, version: Version, episode: Int): Intent =
            intent(context, season).putExtra(EXTRA_VERSION, version.name).putExtra(EXTRA_EPISODE, episode)
    }
}
