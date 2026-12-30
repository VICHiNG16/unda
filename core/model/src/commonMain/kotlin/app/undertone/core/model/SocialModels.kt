package app.undertone.core.model

import kotlinx.serialization.Serializable

@Serializable
data class AnthemTrack(
    val track: TrackSummary,
    val note: String = "",
)

@Serializable
data class UserProfile(
    val id: String,
    val username: String,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val sharing: Boolean = true,
    val ghostUntilEpochMs: Long? = null,
    val historyDays: Int = 30,
    val bio: String = "",
    val vibeTag: String = "",
    val anthem: AnthemTrack? = null,
    val favoriteTracks: List<TrackSummary> = emptyList(),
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
    val backgroundSyncEnabled: Boolean = true,
    val pushNotificationsEnabled: Boolean = true,
)

@Serializable
data class ChatMemberSummary(
    val userId: String,
    val username: String,
    val displayName: String? = null,
    val role: String = "member",
    val isLive: Boolean = false,
    val liveTrackTitle: String? = null,
    val liveTrackArtist: String? = null,
)

@Serializable
data class ChatRoomSummary(
    val roomId: String,
    val kind: String,
    val title: String,
    val subtitle: String = "",
    val peerUserId: String? = null,
    val peerUsername: String? = null,
    val memberCount: Int = 0,
    val liveCount: Int = 0,
    val members: List<ChatMemberSummary> = emptyList(),
    val unreadCount: Int = 0,
    val lastMessageAtEpochMs: Long = 0L,
    val lastMessagePreview: String = "",
)

@Serializable
data class ChatMessageItem(
    val id: Long,
    val roomId: String,
    val seq: Long = 0L,
    val senderId: String,
    val senderUsername: String,
    val senderDisplayName: String? = null,
    val body: String = "",
    val track: TrackSummary? = null,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class FeedPostComment(
    val id: Long,
    val authorId: String,
    val authorUsername: String,
    val authorDisplayName: String? = null,
    val body: String,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class FeedPostItem(
    val id: String,
    val authorId: String,
    val authorUsername: String,
    val authorDisplayName: String? = null,
    val groupId: String? = null,
    val groupName: String? = null,
    val caption: String = "",
    val track: TrackSummary? = null,
    val createdAtEpochMs: Long = 0L,
    val reactions: List<FeedReactionSummary> = emptyList(),
    val commentCount: Int = 0,
    val recentComments: List<FeedPostComment> = emptyList(),
)

@Serializable
data class UserFeedbackItem(
    val id: Long,
    val category: String,
    val rating: Int? = null,
    val message: String,
    val status: String = "new",
    val githubIssueUrl: String? = null,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
enum class UpdateImportance {
    MINOR,
    RECOMMENDED,
    CRITICAL,
}

@Serializable
data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String? = null,
    val hasUpdate: Boolean = false,
    val releaseNotes: String = "",
    val releaseUrl: String? = null,
    val apkDownloadUrl: String? = null,
    val sha256Checksum: String? = null,
    val checkedAtEpochMs: Long = 0L,
)

sealed interface InAppUpdateState {
    data object Idle : InAppUpdateState
    data class Downloading(
        val version: String,
        val progress: Float?,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : InAppUpdateState
    data class Verifying(val version: String) : InAppUpdateState
    data class NeedsInstallPermission(val version: String) : InAppUpdateState
    data class AwaitingUserConfirmation(val version: String) : InAppUpdateState
    data class Installing(val version: String) : InAppUpdateState
    data class Failed(
        val version: String,
        val message: String,
        val fallbackUrl: String? = null,
    ) : InAppUpdateState
}

fun classifyUpdateImportance(
    currentVersion: String,
    latestVersion: String,
    releaseNotes: String = "",
    minVersionRequired: Boolean = false,
): UpdateImportance {
    if (minVersionRequired) return UpdateImportance.CRITICAL
    val notesLower = releaseNotes.lowercase()
    if (
        "[critical]" in notesLower ||
        "[required]" in notesLower ||
        "security fix" in notesLower ||
        "breaking change" in notesLower
    ) {
        return UpdateImportance.CRITICAL
    }
    fun parseCore(v: String): List<Int> = v.trim()
        .removePrefix("v").removePrefix("V")
        .substringBefore('-').substringBefore('+')
        .split('.')
        .map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }

    val cur = parseCore(currentVersion)
    val lat = parseCore(latestVersion)
    val curMajor = cur.getOrElse(0) { 0 }
    val latMajor = lat.getOrElse(0) { 0 }
    val curMinor = cur.getOrElse(1) { 0 }
    val latMinor = lat.getOrElse(1) { 0 }
    return when {
        latMajor > curMajor -> UpdateImportance.CRITICAL
        latMinor > curMinor -> UpdateImportance.RECOMMENDED
        else -> UpdateImportance.MINOR
    }
}

@Serializable
data class SharedProfileCard(
    val id: String,
    val username: String,
    val displayName: String? = null,
    val bio: String = "",
    val anthem: AnthemTrack? = null,
    val favoriteTracks: List<TrackSummary> = emptyList(),
    val isSelf: Boolean = false,
    val isFriend: Boolean = false,
    val requestStatus: String = "none", // "none" | "outgoing" | "incoming"
)

@Serializable
data class AdminDashboardMetrics(
    val totalUsers: Int = 0,
    val newUsers7d: Int = 0,
    val active24h: Int = 0,
    val active7d: Int = 0,
    val active30d: Int = 0,
    val liveNow: Int = 0,
    val totalListens: Int = 0,
    val listens24h: Int = 0,
    val listens7d: Int = 0,
    val totalRooms: Int = 0,
    val totalGroups: Int = 0,
    val totalMessages: Int = 0,
    val messages24h: Int = 0,
    val messages7d: Int = 0,
    val totalPosts: Int = 0,
    val posts7d: Int = 0,
    val friendshipsCount: Int = 0,
    val openFeedback: Int = 0,
    val openAlerts: Int = 0,
    val matchReportsCount: Int = 0,
)

@Serializable
data class AdminTableStorageEntry(
    val name: String,
    val bytes: Long,
    val rowCount: Int,
)

@Serializable
data class AdminCatalogHealth(
    val tracks: Int = 0,
    val artists: Int = 0,
    val albums: Int = 0,
    val aliases: Int = 0,
    val queuePending: Int = 0,
    val queueFailed: Int = 0,
    val lastError: String? = null,
)

@Serializable
data class AdminStorageTelemetry(
    val dbSizeBytes: Long = 0L,
    val dbLimitBytes: Long = 524_288_000L,
    val mauLimit: Int = 50_000,
    val realtimeLimit: Int = 200,
    val tables: List<AdminTableStorageEntry> = emptyList(),
    val catalog: AdminCatalogHealth = AdminCatalogHealth(),
)

@Serializable
data class AdminDailyActivityPoint(
    val day: String,
    val listens: Int = 0,
    val activeUsers: Int = 0,
    val newUsers: Int = 0,
)

@Serializable
data class AdminLiveSessionEntry(
    val userId: String,
    val username: String,
    val displayName: String? = null,
    val title: String,
    val artist: String,
    val sourceApp: String,
    val state: Int,
    val updatedAtEpochMs: Long,
)

@Serializable
data class AdminFeedbackEntry(
    val id: Long,
    val userId: String? = null,
    val username: String = "unknown",
    val category: String = "",
    val rating: Int? = null,
    val message: String = "",
    val platform: String = "",
    val appVersion: String = "",
    val status: String = "new",
    val githubIssueUrl: String? = null,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class AdminMatchReportEntry(
    val id: Long,
    val reporterUsername: String = "unknown",
    val rawArtist: String = "",
    val rawTitle: String = "",
    val note: String = "",
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class AdminOpsAlertEntry(
    val id: Long,
    val kind: String = "",
    val message: String = "",
    val resolved: Boolean = false,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class AdminRecentUserEntry(
    val id: String,
    val username: String,
    val displayName: String? = null,
    val email: String = "",
    val sharing: Int = 1,
    val createdAtEpochMs: Long = 0L,
    val lastActiveEpochMs: Long = 0L,
    val listenCount: Int = 0,
)

@Serializable
data class AdminAppConfigState(
    val minSupportedVersion: Int = 1,
    val killSwitch: Boolean = false,
    val killSwitchMessage: String? = null,
)

@Serializable
data class AdminDashboardData(
    val metrics: AdminDashboardMetrics = AdminDashboardMetrics(),
    val storage: AdminStorageTelemetry = AdminStorageTelemetry(),
    val dailyActivity: List<AdminDailyActivityPoint> = emptyList(),
    val platformSplit: List<PlatformStat> = emptyList(),
    val liveSessions: List<AdminLiveSessionEntry> = emptyList(),
    val feedback: List<AdminFeedbackEntry> = emptyList(),
    val matchReports: List<AdminMatchReportEntry> = emptyList(),
    val opsAlerts: List<AdminOpsAlertEntry> = emptyList(),
    val recentUsers: List<AdminRecentUserEntry> = emptyList(),
    val appConfig: AdminAppConfigState = AdminAppConfigState(),
)
