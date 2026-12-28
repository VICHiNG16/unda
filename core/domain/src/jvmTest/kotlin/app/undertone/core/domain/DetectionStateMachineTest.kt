package app.undertone.core.domain

import app.undertone.core.model.CorpusFixture
import app.undertone.core.model.NowPlayingEmission
import app.undertone.core.model.RawPlayback
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DetectionStateMachineTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun spotify(
        title: String,
        artist: String,
        state: Int = RawPlayback.PLAYBACK_STATE_PLAYING,
        posMs: Long = 0L,
        durationMs: Long? = 200_000L,
        album: String? = "Album",
        mediaId: String? = null,
        sessionTag: String = "s1",
    ) = RawPlayback(
        pkg = "com.spotify.music",
        sessionTag = sessionTag,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        mediaId = mediaId,
        playbackStateCode = state,
        positionMs = posMs,
    )

    @Test
    fun allCorpusFixturesPass() {
        val dir = listOf(
            File("../../fixtures/metadata-corpus"),
            File("../fixtures/metadata-corpus"),
            File("fixtures/metadata-corpus"),
        ).firstOrNull { it.isDirectory }
            ?: error("Could not locate fixtures/metadata-corpus from ${File(".").absolutePath}")

        val files = dir.listFiles { f -> f.extension == "json" }?.sortedBy { it.name }.orEmpty()
        assertTrue(files.size >= 10, "Expected at least 10 corpus fixtures, found ${files.size}")

        for (file in files) {
            val fixture = json.decodeFromString<CorpusFixture>(file.readText())
            val classifier = PackageClassifier()
            classifier.updateConfig(
                classifier.getConfig().copy(
                    ownPackageName = fixture.ownPackageName,
                    youtubeOptIn = fixture.youtubeOptIn,
                ),
            )
            val sm = DetectionStateMachine(classifier)
            val emissions = mutableListOf<NowPlayingEmission>()
            val listens = mutableListOf<Pair<String, String>>()

            for (step in fixture.steps) {
                val res = if (step.tickOnly || step.sessions == null) {
                    sm.onTick(step.atElapsedMs)
                } else {
                    sm.onSessionsSnapshot(step.sessions!!, step.atElapsedMs)
                }
                emissions.addAll(res.nowPlayingEmissions)
                listens.addAll(res.completedListens.map { it.artist to it.title })
            }

            assertEquals(
                fixture.expectedNowPlaying.size,
                emissions.size,
                "[${fixture.name}] emissions count mismatch: actual=$emissions",
            )
            fixture.expectedNowPlaying.zip(emissions).forEachIndexed { idx, (exp, act) ->
                when (exp.kind) {
                    "PLAYING" -> {
                        assertTrue(act is NowPlayingEmission.Playing, "[${fixture.name}#$idx] expected PLAYING got $act")
                        assertEquals(exp.pkg, act.pkg, "[${fixture.name}#$idx] pkg")
                        assertEquals(exp.artist, act.artist, "[${fixture.name}#$idx] artist")
                        assertEquals(exp.title, act.title, "[${fixture.name}#$idx] title")
                    }
                    "PAUSED" -> {
                        assertTrue(act is NowPlayingEmission.Paused, "[${fixture.name}#$idx] expected PAUSED got $act")
                        assertEquals(exp.pkg, act.pkg, "[${fixture.name}#$idx] pkg")
                        assertEquals(exp.artist, act.artist, "[${fixture.name}#$idx] artist")
                        assertEquals(exp.title, act.title, "[${fixture.name}#$idx] title")
                    }
                    "STOPPED" -> {
                        assertTrue(act is NowPlayingEmission.Stopped, "[${fixture.name}#$idx] expected STOPPED got $act")
                    }
                    else -> error("Unknown kind ${exp.kind}")
                }
            }

            assertEquals(
                fixture.expectedListens.map { it.artist to it.title },
                listens,
                "[${fixture.name}] listens mismatch",
            )
        }
    }

    @Test
    fun seekForwardDoesNotTriggerListenWithoutElapsedPlayTime_R2() {
        val sm = DetectionStateMachine()
        sm.onSessionsSnapshot(listOf(spotify("Song", "Artist", posMs = 0L, durationMs = 200_000L)), 0L)
        sm.onTick(2_000L)
        // User seeks to 190s after only 5s elapsed
        val res = sm.onSessionsSnapshot(
            listOf(spotify("Song", "Artist", posMs = 190_000L, durationMs = 200_000L)),
            5_000L,
        )
        assertTrue(res.completedListens.isEmpty(), "Seeking must not count toward listen threshold")
    }

    @Test
    fun listenThresholdCapsAtFourMinutesForLongTracks_R3() {
        val sm = DetectionStateMachine()
        // 12-minute song (720s) -> threshold must be min(360s, 240s) = 240s (4 min)
        sm.onSessionsSnapshot(listOf(spotify("Epic", "Band", durationMs = 720_000L)), 0L)
        assertTrue(sm.onTick(239_000L).completedListens.isEmpty())
        val at240 = sm.onTick(240_000L)
        assertEquals(1, at240.completedListens.size)
    }

    @Test
    fun rewindBeforeThresholdDoesNotDuplicateOrFail_R4() {
        val sm = DetectionStateMachine()
        sm.onSessionsSnapshot(listOf(spotify("Song", "Artist", posMs = 0L, durationMs = 100_000L)), 0L)
        sm.onTick(20_000L)
        // Rewind before 50s threshold
        sm.onSessionsSnapshot(listOf(spotify("Song", "Artist", posMs = 0L, durationMs = 100_000L)), 21_000L)
        assertEquals(1, sm.onTick(50_000L).completedListens.size)
        // Staying in same cycle must not emit a second listen
        assertTrue(sm.onTick(120_000L).completedListens.isEmpty())
    }

    @Test
    fun shortTrackUnder30sNeverRecordsListen_R3() {
        val sm = DetectionStateMachine()
        sm.onSessionsSnapshot(listOf(spotify("Interlude", "Artist", durationMs = 25_000L, album = "Real Album")), 0L)
        assertTrue(sm.onTick(30_000L).completedListens.isEmpty())
    }

    @Test
    fun unknownDurationRecordsAfter30Seconds_R3() {
        val sm = DetectionStateMachine()
        sm.onSessionsSnapshot(listOf(spotify("Stream", "Artist", durationMs = null)), 0L)
        assertTrue(sm.onTick(29_000L).completedListens.isEmpty())
        assertEquals(1, sm.onTick(30_000L).completedListens.size)
    }

    @Test
    fun nextWakeElapsedMsSchedulesExactDebounceAndTimeout_R10() {
        val sm = DetectionStateMachine()
        sm.onSessionsSnapshot(listOf(spotify("Song", "Artist", durationMs = 200_000L)), 1_000L)
        assertEquals(3_000L, sm.nextWakeElapsedMs())
        sm.onTick(3_000L)
        // Now waiting for 100s listen threshold (from t=1000) -> 101_000
        assertEquals(101_000L, sm.nextWakeElapsedMs())
        sm.onSessionsSnapshot(
            listOf(spotify("Song", "Artist", state = RawPlayback.PLAYBACK_STATE_PAUSED, durationMs = 200_000L)),
            10_000L,
        )
        assertEquals(10_000L + DetectionStateMachine.PAUSE_TIMEOUT_MS, sm.nextWakeElapsedMs())
    }

    @Test
    fun shortValidTrackRequiresAtLeast30sPlayedInStandardLastFmMode() {
        val sm = DetectionStateMachine()
        // 44s track: 50% would be 22s, but anti-skip floor requires >= 30s
        sm.onSessionsSnapshot(listOf(spotify("ShortSong", "Artist", durationMs = 44_000L)), 0L)
        assertTrue(sm.onTick(25_000L).completedListens.isEmpty())
        assertTrue(sm.onTick(29_500L).completedListens.isEmpty())
        assertEquals(1, sm.onTick(30_000L).completedListens.size)
    }

    @Test
    fun relaxed30sModeRecordsAfter30SecondsEvenOnLongTrack() {
        val sm = DetectionStateMachine()
        sm.scrobbleMode = app.undertone.core.model.ScrobbleMode.RELAXED_30S
        sm.onSessionsSnapshot(listOf(spotify("LongSong", "Artist", durationMs = 200_000L)), 0L)
        assertTrue(sm.onTick(20_000L).completedListens.isEmpty())
        assertEquals(1, sm.onTick(30_000L).completedListens.size)
    }
}
