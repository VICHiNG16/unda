package app.undertone.core.model

import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val id: String,
    val username: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val sharing: Boolean = true,
    val ghostUntilEpochMs: Long? = null,
    val historyDays: Int = 30,
) {
    fun isGhostActive(nowEpochMs: Long): Boolean =
        ghostUntilEpochMs != null && ghostUntilEpochMs > nowEpochMs
}

@Serializable
enum class FeedDisplayStatus {
    LISTENING_NOW,
    PAUSED,
    RECENT,
}

@Serializable
data class TrackSummary(
    val id: String? = null,
    val title: String,
    val artist: String,
    val album: String? = null,
    val coverUrl: String? = null,
    val durationMs: Long? = null,
    val deezerId: Long? = null,
    val itunesId: Long? = null,
    val isrc: String? = null,
    val itunesTrackUrl: String? = null,
) {
    val isResolved: Boolean get() = id != null || deezerId != null || itunesId != null
    val hasPreviewCandidate: Boolean get() = deezerId != null || itunesId != null || !isrc.isNullOrBlank()

    fun toTrackRef(): TrackRef = TrackRef(
        title = title,
        artist = artist,
        deezerId = deezerId,
        itunesId = itunesId,
        isrc = isrc,
        itunesTrackUrl = itunesTrackUrl,
        coverUrl = coverUrl,
    )
}

@Serializable
data class FeedReactionSummary(
    val emoji: String,
    val count: Int,
    val reactedByMe: Boolean = false,
    val senderUsernames: List<String> = emptyList(),
)

@Serializable
data class FeedItem(
    val userId: String,
    val username: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val track: TrackSummary,
    val rawKeyHex: String = "",
    val sourceApp: String,
    val stateCode: Int, // 0 stopped, 1 playing, 2 paused
    val startedAtEpochMs: Long,
    val expectedEndAtEpochMs: Long? = null,
    val updatedAtEpochMs: Long,
    val displayStatus: FeedDisplayStatus = FeedDisplayStatus.RECENT,
    val relativeTimeLabel: String = "",
    val reactions: List<FeedReactionSummary> = emptyList(),
) {
    val platform: StreamingPlatform get() = StreamingPlatform.fromId(sourceApp)
}

@Serializable
data class FeedPage(
    val items: List<FeedItem>,
    val serverNowEpochMs: Long,
    val isDemo: Boolean = false,
)

@Serializable
data class FriendSummary(
    val userId: String,
    val username: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val sinceEpochMs: Long = 0L,
)

@Serializable
data class FriendRequestItem(
    val userId: String,
    val username: String,
    val displayName: String? = null,
    val incoming: Boolean,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class ArtistStat(
    val artistName: String,
    val plays: Int,
    val imageUrl: String? = null,
)

@Serializable
data class ListenHistoryItem(
    val playedAtEpochMs: Long,
    val track: TrackSummary,
    val sourceApp: String,
    val playedMs: Long,
)

@Serializable
data class PlatformStat(
    val sourceApp: String,
    val plays: Int,
)

@Serializable
data class TopTrackStat(
    val track: TrackSummary,
    val plays: Int,
)

@Serializable
data class UserListeningStats(
    val totalListens: Int = 0,
    val totalListenMs: Long = 0L,
    val uniqueTracks: Int = 0,
    val uniqueArtists: Int = 0,
    val streakDays: Int = 0,
    val peakHourLocal: Int? = null,
    val platformBreakdown: List<PlatformStat> = emptyList(),
    val topTracks: List<TopTrackStat> = emptyList(),
)

@Serializable
enum class ScrobbleMode {
    STANDARD_LASTFM,
    RELAXED_30S,
}

@Serializable
data class UserProfileDetail(
    val profile: UserProfile,
    val nowPlaying: FeedItem? = null,
    val recentListens: List<ListenHistoryItem> = emptyList(),
    val topArtistsThisWeek: List<ArtistStat> = emptyList(),
    val stats: UserListeningStats = UserListeningStats(),
    val isFriend: Boolean = false,
)

@Serializable
data class AppRemoteConfig(
    val minSupportedVersion: Int = 1,
    val killSwitch: Boolean = false,
    val killSwitchMessage: String? = null,
    val extraAllowlistPackages: Set<String> = emptySet(),
    val extraBlocklistPackages: Set<String> = emptySet(),
    val extraAdKeywords: Set<String> = emptySet(),
    val latestReleaseTag: String? = null,
    val latestReleaseUrl: String? = null,
)

@Serializable
data class UserPrivacySettings(
    val sharingEnabled: Boolean = true,
    val ghostUntilEpochMs: Long? = null,
    val youtubeOptIn: Boolean = false,
    val preferredPlatform: StreamingPlatform = StreamingPlatform.SPOTIFY,
    val historyDays: Int = 30,
    val scrobbleMode: ScrobbleMode = ScrobbleMode.STANDARD_LASTFM,
)
