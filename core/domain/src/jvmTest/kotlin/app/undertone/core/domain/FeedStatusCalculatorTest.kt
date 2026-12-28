package app.undertone.core.domain

import app.undertone.core.model.FeedDisplayStatus
import kotlin.test.Test
import kotlin.test.assertEquals

class FeedStatusCalculatorTest {
    @Test
    fun computesListeningPausedAndRecentStatuses() {
        val now = 1_000_000L
        assertEquals(
            FeedDisplayStatus.LISTENING_NOW,
            FeedStatusCalculator.computeStatus(
                stateCode = 1,
                expectedEndAtEpochMs = now - 30_000L, // within 60s grace window
                updatedAtEpochMs = now - 150_000L,
                serverNowEpochMs = now,
            ),
        )
        assertEquals(
            FeedDisplayStatus.RECENT,
            FeedStatusCalculator.computeStatus(
                stateCode = 1,
                expectedEndAtEpochMs = now - 120_000L, // past 60s grace window (phone died mid-song)
                updatedAtEpochMs = now - 240_000L,
                serverNowEpochMs = now,
            ),
        )
        assertEquals(
            FeedDisplayStatus.PAUSED,
            FeedStatusCalculator.computeStatus(
                stateCode = 2,
                expectedEndAtEpochMs = null,
                updatedAtEpochMs = now - 120_000L,
                serverNowEpochMs = now,
            ),
        )
        assertEquals("4m ago", FeedStatusCalculator.formatRelative(now - 240_000L, now))
        assertEquals("2h ago", FeedStatusCalculator.formatRelative(now - 7_200_000L, now))
        assertEquals("yesterday", FeedStatusCalculator.formatRelative(now - 86_400_000L, now))
        assertEquals("4m ago", FeedStatusCalculator.formatRelativeRo(now - 240_000L, now))
    }
}
