package app.undertone.core.data.sync

import app.undertone.core.data.local.OutboxDao
import app.undertone.core.data.local.PendingListenEntity
import app.undertone.core.data.local.PendingNowPlayingEntity
import app.undertone.core.model.CompletedListen
import app.undertone.core.model.NowPlayingEmission
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface RemoteSyncResult {
    data class Success(val needsResolution: Boolean = false) : RemoteSyncResult
    data object PermanentError : RemoteSyncResult // 4xx validation -> drop to avoid infinite loop
    data object RetryableError : RemoteSyncResult // 5xx / network -> schedule WorkManager backoff
    data object AuthRequired : RemoteSyncResult   // stop retrying until user re-authenticates
}

interface RemoteOutboxTransport {
    suspend fun publishNowPlaying(entity: PendingNowPlayingEntity, deviceId: String): RemoteSyncResult
    suspend fun reportListens(items: List<PendingListenEntity>): RemoteSyncResult
    suspend fun pokeResolveTrack(artist: String, title: String)
    suspend fun drainResolutionQueue() = Unit
}

/**
 * Pure coordination engine for the Room outbox:
 * - NowPlaying is coalesced to 1 row and ordered by monotonic deviceSeq.
 * - Listens are batched (50) and never dropped on transient errors.
 * - Permanent 4xx errors drop the bad item; auth failures halt without spinning.
 */
class OutboxFlushCoordinator(
    private val dao: OutboxDao,
    private val transport: RemoteOutboxTransport,
    private val deviceIdProvider: suspend () -> String,
    private val seqProvider: suspend () -> Long,
    private val scheduleBackgroundRetry: () -> Unit,
) {
    private val mutex = Mutex()

    suspend fun enqueueNowPlaying(emission: NowPlayingEmission, nowEpochMs: Long = System.currentTimeMillis()) {
        val seq = seqProvider()
        val entity = when (emission) {
            is NowPlayingEmission.Playing -> PendingNowPlayingEntity(
                slot = 0,
                stateCode = 1,
                pkg = emission.pkg,
                sourceApp = emission.sourceApp,
                title = emission.title,
                artist = emission.artist,
                durationMs = emission.durationMs,
                positionMs = emission.positionMs,
                speed = emission.speed,
                deviceSeq = seq,
                updatedAtEpochMs = nowEpochMs,
            )

            is NowPlayingEmission.Paused -> PendingNowPlayingEntity(
                slot = 0,
                stateCode = 2,
                pkg = emission.pkg,
                sourceApp = emission.sourceApp,
                title = emission.title,
                artist = emission.artist,
                durationMs = emission.durationMs,
                positionMs = emission.positionMs,
                speed = 0f,
                deviceSeq = seq,
                updatedAtEpochMs = nowEpochMs,
            )

            is NowPlayingEmission.Stopped -> PendingNowPlayingEntity(
                slot = 0,
                stateCode = 0,
                pkg = "",
                sourceApp = "other",
                title = "",
                artist = "",
                durationMs = null,
                positionMs = 0L,
                speed = 0f,
                deviceSeq = seq,
                updatedAtEpochMs = nowEpochMs,
            )
        }
        dao.upsertNowPlaying(entity)
    }

    suspend fun enqueueListen(listen: CompletedListen, playedAtEpochMs: Long) {
        dao.insertListen(
            PendingListenEntity(
                playedAtEpochMs = playedAtEpochMs,
                pkg = listen.pkg,
                sourceApp = listen.sourceApp,
                title = listen.title,
                artist = listen.artist,
                durationMs = listen.durationMs,
                playedMs = listen.playedMs,
            ),
        )
    }

    suspend fun flushNow(): Boolean = mutex.withLock {
        val deviceId = deviceIdProvider()
        var allClear = true

        // 1. Flush latest coalesced NowPlaying.
        val np = dao.getPendingNowPlaying()
        if (np != null) {
            when (val res = transport.publishNowPlaying(np, deviceId)) {
                is RemoteSyncResult.Success -> {
                    dao.clearNowPlayingIfAcked(np.deviceSeq)
                    if (res.needsResolution && np.stateCode in 1..2) {
                        runCatching { transport.pokeResolveTrack(np.artist, np.title) }
                    }
                }

                RemoteSyncResult.PermanentError -> {
                    dao.clearNowPlayingIfAcked(np.deviceSeq)
                }

                RemoteSyncResult.RetryableError -> {
                    allClear = false
                    scheduleBackgroundRetry()
                }

                RemoteSyncResult.AuthRequired -> {
                    // Stop cleanly without rescheduling a loop.
                    return@withLock false
                }
            }
        }

        // 2. Flush pending listens in batches of 50.
        var listensFlushed = false
        while (true) {
            val batch = dao.getPendingListens(limit = 50)
            if (batch.isEmpty()) break
            when (transport.reportListens(batch)) {
                is RemoteSyncResult.Success -> {
                    dao.deleteListens(batch.map { it.playedAtEpochMs })
                    listensFlushed = true
                }

                RemoteSyncResult.PermanentError -> {
                    dao.deleteListens(batch.map { it.playedAtEpochMs })
                }

                RemoteSyncResult.RetryableError -> {
                    allClear = false
                    scheduleBackgroundRetry()
                    break
                }

                RemoteSyncResult.AuthRequired -> {
                    return@withLock false
                }
            }
        }

        if (listensFlushed) {
            runCatching { transport.drainResolutionQueue() }
        }

        allClear
    }
}
