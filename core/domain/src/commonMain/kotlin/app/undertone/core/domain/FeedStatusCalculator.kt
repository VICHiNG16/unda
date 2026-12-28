package app.undertone.core.domain

import app.undertone.core.model.FeedDisplayStatus
import app.undertone.core.model.FeedItem

object FeedStatusCalculator {
    const val PLAYING_GRACE_MS = 60_000L
    const val PAUSED_VISIBLE_MS = 10 * 60_000L

    fun computeStatus(
        stateCode: Int,
        expectedEndAtEpochMs: Long?,
        updatedAtEpochMs: Long,
        serverNowEpochMs: Long,
    ): FeedDisplayStatus = when {
        stateCode == 1 && expectedEndAtEpochMs != null && serverNowEpochMs < expectedEndAtEpochMs + PLAYING_GRACE_MS -> {
            FeedDisplayStatus.LISTENING_NOW
        }

        stateCode == 1 && expectedEndAtEpochMs == null && serverNowEpochMs - updatedAtEpochMs < PAUSED_VISIBLE_MS -> {
            FeedDisplayStatus.LISTENING_NOW
        }

        stateCode == 2 && serverNowEpochMs - updatedAtEpochMs < PAUSED_VISIBLE_MS -> {
            FeedDisplayStatus.PAUSED
        }

        else -> FeedDisplayStatus.RECENT
    }

    fun formatRelative(updatedAtEpochMs: Long, serverNowEpochMs: Long): String {
        val diffMs = (serverNowEpochMs - updatedAtEpochMs).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        val hours = minutes / 60L
        val days = hours / 24L
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "${minutes}m ago"
            hours < 24 -> "${hours}h ago"
            days == 1L -> "yesterday"
            else -> "${days}d ago"
        }
    }

    fun formatRelativeRo(updatedAtEpochMs: Long, serverNowEpochMs: Long): String =
        formatRelative(updatedAtEpochMs, serverNowEpochMs)

    fun enrich(item: FeedItem, serverNowEpochMs: Long): FeedItem {
        val status = computeStatus(
            stateCode = item.stateCode,
            expectedEndAtEpochMs = item.expectedEndAtEpochMs,
            updatedAtEpochMs = item.updatedAtEpochMs,
            serverNowEpochMs = serverNowEpochMs,
        )
        val label = when (status) {
            FeedDisplayStatus.LISTENING_NOW -> "Listening now"
            FeedDisplayStatus.PAUSED -> "Paused"
            FeedDisplayStatus.RECENT -> formatRelative(item.updatedAtEpochMs, serverNowEpochMs)
        }
        return item.copy(displayStatus = status, relativeTimeLabel = label)
    }
}
