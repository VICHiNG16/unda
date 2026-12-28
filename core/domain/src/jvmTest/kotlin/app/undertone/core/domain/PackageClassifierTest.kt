package app.undertone.core.domain

import app.undertone.core.model.RawPlayback
import kotlin.test.Test
import kotlin.test.assertEquals

class PackageClassifierTest {
    @Test
    fun classifiesAllowedExcludedAndUnknown() {
        val c = PackageClassifier()
        assertEquals(PackageVerdict.ALLOWED, c.classifyPackage("com.spotify.music"))
        assertEquals(PackageVerdict.ALLOWED, c.classifyPackage("com.google.android.apps.youtube.music"))
        assertEquals(PackageVerdict.EXCLUDED, c.classifyPackage("com.google.android.youtube"))
        assertEquals(PackageVerdict.EXCLUDED, c.classifyPackage("app.undertone"))
        assertEquals(PackageVerdict.UNKNOWN_PROMPT_NEEDED, c.classifyPackage("com.example.mysteryplayer"))

        c.updateConfig(c.getConfig().copy(youtubeOptIn = true))
        assertEquals(PackageVerdict.ALLOWED, c.classifyPackage("com.google.android.youtube"))
    }

    @Test
    fun filtersAdsAndPodcasts() {
        val c = PackageClassifier()
        val shortSpotifyNoAlbum = RawPlayback(
            pkg = "com.spotify.music",
            title = "Upgrade Now",
            artist = "Promo",
            album = null,
            durationMs = 25_000L,
            playbackStateCode = RawPlayback.PLAYBACK_STATE_PLAYING,
        )
        assertEquals(FilterDecision.IGNORE_AD, c.evaluate(shortSpotifyNoAlbum))

        val podcast = RawPlayback(
            pkg = "com.spotify.music",
            title = "Episode 1",
            artist = "Podcast Host",
            durationMs = 45 * 60_000L,
            playbackStateCode = RawPlayback.PLAYBACK_STATE_PLAYING,
        )
        assertEquals(FilterDecision.IGNORE_PODCAST, c.evaluate(podcast))
    }

    @Test
    fun classifiesYoutubeRevancedAndRvxUnderYoutubeOptInAndOverrides() {
        val c = PackageClassifier()
        assertEquals(PackageVerdict.EXCLUDED, c.classifyPackage("app.revanced.android.youtube"))
        assertEquals(PackageVerdict.EXCLUDED, c.classifyPackage("app.rvx.android.youtube"))

        c.updateConfig(c.getConfig().copy(youtubeOptIn = true))
        assertEquals(PackageVerdict.ALLOWED, c.classifyPackage("app.revanced.android.youtube"))
        assertEquals(PackageVerdict.ALLOWED, c.classifyPackage("app.rvx.android.youtube"))

        c.updateConfig(
            ClassifierConfig(
                youtubeOptIn = false,
                userAllowedPackages = setOf("app.revanced.android.youtube"),
            ),
        )
        assertEquals(PackageVerdict.ALLOWED, c.classifyPackage("app.revanced.android.youtube"))
        assertEquals(PackageVerdict.EXCLUDED, c.classifyPackage("app.rvx.android.youtube"))
    }

    @Test
    fun pruneResolvedUnknownPackagesRemovesClassifiedOnes() {
        val classifier = PackageClassifier()
        val engine = DetectionStateMachine(classifier)
        val unknown = RawPlayback(
            pkg = "com.example.mysteryplayer",
            title = "Track",
            artist = "Artist",
            playbackStateCode = RawPlayback.PLAYBACK_STATE_PLAYING,
        )
        val first = engine.onSessionsSnapshot(listOf(unknown), nowElapsedMs = 1_000L)
        assertEquals(setOf("com.example.mysteryplayer"), first.unknownPackages)

        classifier.updateConfig(
            classifier.getConfig().copy(userExcludedPackages = setOf("com.example.mysteryplayer")),
        )
        engine.pruneResolvedUnknownPackages()
        val snap = engine.buildLabSnapshot(listenerConnected = true)
        assertEquals(emptyList<String>(), snap.unknownPackagesSeen)
    }
}
