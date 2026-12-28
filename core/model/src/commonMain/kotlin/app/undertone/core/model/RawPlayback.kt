package app.undertone.core.model

import kotlinx.serialization.Serializable

/**
 * Platform-independent snapshot of a single MediaSession event.
 * Uses Android PlaybackState integer constants so no Android SDK types leak into KMP:
 * STATE_NONE = 0, STATE_STOPPED = 1, STATE_PAUSED = 2, STATE_PLAYING = 3.
 */
@Serializable
data class RawPlayback(
    val pkg: String,
    val sessionTag: String = "default",
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val durationMs: Long? = null,
    val mediaId: String? = null,
    val playbackStateCode: Int,
    val positionMs: Long = 0L,
    val positionUpdatedAtElapsedMs: Long = 0L,
    val speed: Float = 1f,
    val observedAtElapsedMs: Long = 0L,
    val rawMetadataDump: Map<String, String> = emptyMap(),
) {
    val sessionKey: String get() = "$pkg::$sessionTag"
    val isPlaying: Boolean get() = playbackStateCode == PLAYBACK_STATE_PLAYING
    val isPaused: Boolean get() = playbackStateCode == PLAYBACK_STATE_PAUSED
    val isStoppedOrNone: Boolean
        get() = playbackStateCode == PLAYBACK_STATE_STOPPED || playbackStateCode == PLAYBACK_STATE_NONE

    companion object {
        const val PLAYBACK_STATE_NONE = 0
        const val PLAYBACK_STATE_STOPPED = 1
        const val PLAYBACK_STATE_PAUSED = 2
        const val PLAYBACK_STATE_PLAYING = 3
    }
}
