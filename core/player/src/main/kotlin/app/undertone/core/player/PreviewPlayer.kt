package app.undertone.core.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import app.undertone.core.model.TrackRef
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PreviewPlayerState(
    val activeTrackKey: String? = null,
    val trackTitle: String? = null,
    val trackArtist: String? = null,
    val coverUrl: String? = null,
    val isLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val progress: Float = 0f,
    val providerLabel: String? = null,
    val errorMessage: String? = null,
)

/**
 * Single global preview player (ExoPlayer) with:
 * - Automatic audio focus (pauses user's music app while previewing, resumes after).
 * - NO MediaSession registered (and DetectionEngine ignores our own package anyway — R6).
 * - Fresh URL resolution on play + 1-time retry on HTTP 403 (expired Deezer hdnea token).
 */
class PreviewPlayer(
    private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val httpClient = HttpClient(OkHttp)
    private val resolver = PreviewUrlResolver(httpClient)
    private var exoPlayer: ExoPlayer? = null
    private var tickerJob: Job? = null
    private var errorClearJob: Job? = null
    private var currentTrackRef: TrackRef? = null
    private var retried403 = false

    private val _state = MutableStateFlow(PreviewPlayerState())
    val state: StateFlow<PreviewPlayerState> = _state.asStateFlow()

    fun toggle(trackKey: String, track: TrackRef) {
        val cur = _state.value
        if (cur.activeTrackKey == trackKey && (cur.isPlaying || cur.isLoading)) {
            stop()
            return
        }
        if (cur.activeTrackKey == trackKey && cur.isPaused) {
            pauseOrResume()
            return
        }
        start(trackKey, track, isRetry = false)
    }

    fun pauseOrResume() {
        val player = exoPlayer ?: return
        val cur = _state.value
        if (cur.activeTrackKey == null) return
        if (player.isPlaying) {
            player.pause()
            tickerJob?.cancel()
            _state.value = cur.copy(isPlaying = false, isPaused = true)
        } else {
            errorClearJob?.cancel()
            player.play()
            _state.value = cur.copy(isPlaying = true, isPaused = false, errorMessage = null)
            if (player.isPlaying) {
                startTicker(player)
            }
        }
    }

    private fun start(trackKey: String, track: TrackRef, isRetry: Boolean) {
        currentTrackRef = track
        if (!isRetry) retried403 = false
        tickerJob?.cancel()
        errorClearJob?.cancel()
        _state.value = PreviewPlayerState(
            activeTrackKey = trackKey,
            trackTitle = track.title,
            trackArtist = track.artist,
            coverUrl = track.coverUrl,
            isLoading = true,
        )

        scope.launch {
            val resolved = resolver.resolve(track)
            if (_state.value.activeTrackKey != trackKey) return@launch
            if (resolved == null) {
                _state.value = PreviewPlayerState(
                    activeTrackKey = trackKey,
                    trackTitle = track.title,
                    trackArtist = track.artist,
                    coverUrl = track.coverUrl,
                    errorMessage = "Preview unavailable",
                )
                scheduleErrorClear()
                return@launch
            }
            val player = getOrCreatePlayer()
            _state.value = PreviewPlayerState(
                activeTrackKey = trackKey,
                trackTitle = track.title,
                trackArtist = track.artist,
                coverUrl = track.coverUrl,
                isLoading = true,
                providerLabel = resolved.providerLabel,
            )
            player.setMediaItem(MediaItem.fromUri(resolved.url))
            player.prepare()
            player.play()
        }
    }

    fun stop() {
        tickerJob?.cancel()
        errorClearJob?.cancel()
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        _state.value = PreviewPlayerState()
    }

    fun release() {
        tickerJob?.cancel()
        errorClearJob?.cancel()
        exoPlayer?.release()
        exoPlayer = null
        _state.value = PreviewPlayerState()
    }

    private fun scheduleErrorClear() {
        errorClearJob?.cancel()
        errorClearJob = scope.launch {
            delay(ERROR_AUTO_CLEAR_MS)
            _state.value = _state.value.copy(errorMessage = null)
        }
    }

    private fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        return ExoPlayer.Builder(context.applicationContext)
            .setAudioAttributes(attrs, /* handleAudioFocus = */ true)
            .build()
            .also { player ->
                player.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        val cur = _state.value
                        if (isPlaying) errorClearJob?.cancel()
                        _state.value = cur.copy(
                            isPlaying = isPlaying,
                            isPaused = if (isPlaying) false else cur.isPaused,
                            isLoading = false,
                            errorMessage = if (isPlaying) null else cur.errorMessage,
                        )
                        if (isPlaying) startTicker(player) else tickerJob?.cancel()
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (playbackState == Player.STATE_ENDED) {
                            stop()
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        val cur = _state.value
                        val is403 = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode == 403
                        val key = cur.activeTrackKey
                        val track = currentTrackRef
                        if (is403 && !retried403 && key != null && track != null) {
                            retried403 = true
                            start(key, track, isRetry = true)
                            return
                        }
                        tickerJob?.cancel()
                        _state.value = cur.copy(
                            isLoading = false,
                            isPlaying = false,
                            isPaused = false,
                            errorMessage = "Preview playback failed",
                        )
                        scheduleErrorClear()
                    }
                })
                exoPlayer = player
            }
    }

    private fun startTicker(player: ExoPlayer) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (player.isPlaying) {
                val dur = player.duration.takeIf { it > 0 } ?: 30_000L
                val frac = (player.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                _state.value = _state.value.copy(progress = frac)
                delay(150L)
            }
        }
    }

    private companion object {
        const val ERROR_AUTO_CLEAR_MS = 3_500L
    }
}
