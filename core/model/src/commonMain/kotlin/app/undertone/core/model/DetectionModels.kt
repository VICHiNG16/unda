package app.undertone.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class SessionPhase {
    IDLE,
    CANDIDATE,
    PLAYING,
    PAUSED,
}

@Serializable
sealed interface NowPlayingEmission {
    val atElapsedMs: Long

    @Serializable
    data class Playing(
        override val atElapsedMs: Long,
        val pkg: String,
        val sourceApp: String,
        val title: String,
        val artist: String,
        val album: String? = null,
        val durationMs: Long? = null,
        val positionMs: Long = 0L,
        val speed: Float = 1f,
    ) : NowPlayingEmission

    @Serializable
    data class Paused(
        override val atElapsedMs: Long,
        val pkg: String,
        val sourceApp: String,
        val title: String,
        val artist: String,
        val album: String? = null,
        val durationMs: Long? = null,
        val positionMs: Long = 0L,
    ) : NowPlayingEmission

    @Serializable
    data class Stopped(
        override val atElapsedMs: Long,
    ) : NowPlayingEmission
}

@Serializable
data class CompletedListen(
    val atElapsedMs: Long,
    val pkg: String,
    val sourceApp: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long? = null,
    val playedMs: Long,
)

@Serializable
data class DetectionLogEntry(
    val atElapsedMs: Long,
    val level: String,
    val pkg: String,
    val reason: String,
    val detail: String,
)

@Serializable
data class SessionLabState(
    val sessionKey: String,
    val pkg: String,
    val phase: SessionPhase,
    val title: String?,
    val artist: String?,
    val durationMs: Long?,
    val positionMs: Long,
    val accumulatedPlayMs: Long,
    val listenThresholdMs: Long,
    val listenRecordedForCycle: Boolean,
    val isPrimary: Boolean,
    val rawMetadataDump: Map<String, String> = emptyMap(),
)

@Serializable
data class DetectionLabSnapshot(
    val listenerConnected: Boolean = false,
    val activeSessions: List<SessionLabState> = emptyList(),
    val primaryEmission: NowPlayingEmission? = null,
    val recentLogs: List<DetectionLogEntry> = emptyList(),
    val recordedListensCount: Int = 0,
    val unknownPackagesSeen: List<String> = emptyList(),
)

@Serializable
data class CorpusStep(
    val atElapsedMs: Long,
    val sessions: List<RawPlayback>? = null,
    val tickOnly: Boolean = false,
)

@Serializable
data class ExpectedNowPlaying(
    val kind: String,
    val pkg: String? = null,
    val artist: String? = null,
    val title: String? = null,
)

@Serializable
data class ExpectedListen(
    val pkg: String,
    val artist: String,
    val title: String,
)

@Serializable
data class CorpusFixture(
    val name: String,
    val description: String = "",
    val ownPackageName: String = "app.undertone",
    val youtubeOptIn: Boolean = false,
    val steps: List<CorpusStep>,
    val expectedNowPlaying: List<ExpectedNowPlaying> = emptyList(),
    val expectedListens: List<ExpectedListen> = emptyList(),
)
