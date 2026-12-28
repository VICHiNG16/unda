package app.undertone.core.data.demo

import app.undertone.core.domain.FeedStatusCalculator
import app.undertone.core.model.ArtistStat
import app.undertone.core.model.FeedItem
import app.undertone.core.model.FeedPage
import app.undertone.core.model.FeedReactionSummary
import app.undertone.core.model.FriendRequestItem
import app.undertone.core.model.FriendSummary
import app.undertone.core.model.ListenHistoryItem
import app.undertone.core.model.PlatformStat
import app.undertone.core.model.TopTrackStat
import app.undertone.core.model.TrackSummary
import app.undertone.core.model.UserListeningStats
import app.undertone.core.model.UserProfile
import app.undertone.core.model.UserProfileDetail

/**
 * Provides realistic local friends listening to real tracks with valid Deezer IDs
 * so 30s audio preview and "Open in..." work live out-of-the-box before connecting Supabase.
 */
object DemoSeedData {
    val me = UserProfile(
        id = "demo-me",
        username = "you_local",
        displayName = "Demo User",
        sharing = true,
        historyDays = 30,
    )

    private val trackBlindingLights = TrackSummary(
        id = "t-blinding-lights",
        title = "Blinding Lights",
        artist = "The Weeknd",
        album = "After Hours",
        coverUrl = "https://cdn-images.dzcdn.net/images/cover/fd00ebd6d30d7253f813dba3bb1c66a9/500x500-000000-80-0-0.jpg",
        durationMs = 200_000L,
        deezerId = 908604612L,
        isrc = "USUG11904206",
    )

    private val trackOneMoreTime = TrackSummary(
        id = "t-one-more-time",
        title = "One More Time",
        artist = "Daft Punk",
        album = "Discovery",
        coverUrl = "https://cdn-images.dzcdn.net/images/cover/2e018122cb56986277102d2041a592c8/500x500-000000-80-0-0.jpg",
        durationMs = 320_000L,
        deezerId = 3135553L,
        isrc = "GBDUW0000053",
    )

    private val trackGodsPlan = TrackSummary(
        id = "t-gods-plan",
        title = "God's Plan",
        artist = "Drake",
        album = "Scorpion",
        coverUrl = "https://cdn-images.dzcdn.net/images/cover/2893e503f039234157a9940255505e86/500x500-000000-80-0-0.jpg",
        durationMs = 199_000L,
        deezerId = 452699232L,
        isrc = "USCM51800004",
    )

    private val trackGetLucky = TrackSummary(
        id = "t-get-lucky",
        title = "Get Lucky",
        artist = "Daft Punk",
        album = "Random Access Memories",
        coverUrl = "https://cdn-images.dzcdn.net/images/cover/311bba0fc112d15f72c8b5a65f0456c1/500x500-000000-80-0-0.jpg",
        durationMs = 248_000L,
        deezerId = 67238735L,
        isrc = "USQX91300108",
    )

    fun buildDemoFeed(nowMs: Long = System.currentTimeMillis()): FeedPage {
        val raw = listOf(
            FeedItem(
                userId = "u-andrei",
                username = "andrei.m",
                displayName = "Andrei",
                track = trackBlindingLights,
                rawKeyHex = "demo_blinding_lights",
                sourceApp = "spotify",
                stateCode = 1,
                startedAtEpochMs = nowMs - 45_000L,
                expectedEndAtEpochMs = nowMs + 155_000L,
                updatedAtEpochMs = nowMs - 45_000L,
                reactions = listOf(FeedReactionSummary("\uD83D\uDD25", count = 2, reactedByMe = false, senderUsernames = listOf("maria_p", "vlad.beats"))),
            ),
            FeedItem(
                userId = "u-maria",
                username = "maria_p",
                displayName = "Maria",
                track = trackOneMoreTime,
                rawKeyHex = "demo_one_more_time",
                sourceApp = "ytmusic",
                stateCode = 1,
                startedAtEpochMs = nowMs - 90_000L,
                expectedEndAtEpochMs = nowMs + 230_000L,
                updatedAtEpochMs = nowMs - 90_000L,
                reactions = listOf(FeedReactionSummary("\uD83C\uDFA7", count = 1, reactedByMe = false, senderUsernames = listOf("andrei.m"))),
            ),
            FeedItem(
                userId = "u-vlad",
                username = "vlad.beats",
                displayName = "Vlad",
                track = trackGetLucky,
                rawKeyHex = "demo_get_lucky",
                sourceApp = "apple_music",
                stateCode = 2,
                startedAtEpochMs = nowMs - 180_000L,
                expectedEndAtEpochMs = null,
                updatedAtEpochMs = nowMs - 120_000L,
            ),
            FeedItem(
                userId = "u-ioana",
                username = "ioana.d",
                displayName = "Ioana",
                track = trackGodsPlan,
                rawKeyHex = "demo_gods_plan",
                sourceApp = "deezer",
                stateCode = 0,
                startedAtEpochMs = nowMs - 1_500_000L,
                expectedEndAtEpochMs = null,
                updatedAtEpochMs = nowMs - 1_300_000L,
            ),
        )
        return FeedPage(
            items = raw.map { FeedStatusCalculator.enrich(it, nowMs) },
            serverNowEpochMs = nowMs,
            isDemo = true,
        )
    }

    val friends = listOf(
        FriendSummary("u-andrei", "andrei.m", "Andrei"),
        FriendSummary("u-maria", "maria_p", "Maria"),
        FriendSummary("u-vlad", "vlad.beats", "Vlad"),
        FriendSummary("u-ioana", "ioana.d", "Ioana"),
    )

    val pendingRequests = listOf(
        FriendRequestItem("u-alex", "alex.ro", "Alex", incoming = true),
    )

    fun profileDetail(userId: String): UserProfileDetail {
        val f = friends.firstOrNull { it.userId == userId }
        val now = System.currentTimeMillis()
        val profile = UserProfile(
            id = f?.userId ?: me.id,
            username = f?.username ?: me.username,
            displayName = f?.displayName ?: me.displayName,
        )
        return UserProfileDetail(
            profile = profile,
            nowPlaying = FeedStatusCalculator.enrich(
                item = FeedItem(
                    userId = profile.id,
                    username = profile.username,
                    displayName = profile.displayName,
                    track = trackBlindingLights,
                    sourceApp = "spotify",
                    stateCode = 1,
                    startedAtEpochMs = now - 55_000L,
                    expectedEndAtEpochMs = now + 145_000L,
                    updatedAtEpochMs = now - 55_000L,
                ),
                serverNowEpochMs = now,
            ),
            recentListens = listOf(
                ListenHistoryItem(now - 300_000L, trackBlindingLights, "spotify", 180_000L),
                ListenHistoryItem(now - 900_000L, trackOneMoreTime, "ytmusic", 240_000L),
                ListenHistoryItem(now - 2_400_000L, trackGetLucky, "apple_music", 210_000L),
                ListenHistoryItem(now - 5_400_000L, trackGodsPlan, "deezer", 190_000L),
                ListenHistoryItem(now - 14_400_000L, trackBlindingLights, "spotify", 200_000L),
                ListenHistoryItem(now - 86_400_000L, trackOneMoreTime, "ytmusic", 300_000L),
                ListenHistoryItem(now - 172_800_000L, trackGetLucky, "spotify", 248_000L),
                ListenHistoryItem(now - 259_200_000L, trackGodsPlan, "deezer", 199_000L),
            ),
            topArtistsThisWeek = listOf(
                ArtistStat("Daft Punk", 14),
                ArtistStat("The Weeknd", 11),
                ArtistStat("Drake", 7),
            ),
            stats = UserListeningStats(
                totalListens = 32,
                totalListenMs = 6_420_000L,
                uniqueTracks = 14,
                uniqueArtists = 6,
                streakDays = 5,
                peakHourLocal = 21,
                platformBreakdown = listOf(
                    PlatformStat("spotify", 16),
                    PlatformStat("ytmusic", 8),
                    PlatformStat("apple_music", 5),
                    PlatformStat("deezer", 3),
                ),
                topTracks = listOf(
                    TopTrackStat(trackBlindingLights, 9),
                    TopTrackStat(trackOneMoreTime, 7),
                    TopTrackStat(trackGetLucky, 5),
                    TopTrackStat(trackGodsPlan, 4),
                ),
            ),
            isFriend = f != null,
        )
    }
}
