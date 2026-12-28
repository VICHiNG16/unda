package app.undertone.core.data.sync

import app.undertone.core.data.local.OutboxDao
import app.undertone.core.data.local.PendingListenEntity
import app.undertone.core.data.local.PendingNowPlayingEntity
import app.undertone.core.model.CompletedListen
import app.undertone.core.model.NowPlayingEmission
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutboxFlushCoordinatorTest {
    private class FakeOutboxDao : OutboxDao {
        var np: PendingNowPlayingEntity? = null
        val listens = LinkedHashMap<Long, PendingListenEntity>()
        private val count = MutableStateFlow(0)

        override suspend fun upsertNowPlaying(entity: PendingNowPlayingEntity) {
            np = entity
        }

        override suspend fun getPendingNowPlaying(): PendingNowPlayingEntity? = np

        override suspend fun clearNowPlayingIfAcked(ackedSeq: Long) {
            if (np != null && np!!.deviceSeq <= ackedSeq) np = null
        }

        override suspend fun insertListen(entity: PendingListenEntity) {
            listens.putIfAbsent(entity.playedAtEpochMs, entity)
            count.value = listens.size
        }

        override suspend fun getPendingListens(limit: Int): List<PendingListenEntity> =
            listens.values.sortedBy { it.playedAtEpochMs }.take(limit)

        override suspend fun deleteListens(playedAtList: List<Long>) {
            playedAtList.forEach { listens.remove(it) }
            count.value = listens.size
        }

        override fun observePendingListenCount(): Flow<Int> = count.map { it }
    }

    @Test
    fun coalescesNowPlayingAndSendsMonotonicSeq() = runTest {
        val dao = FakeOutboxDao()
        var seq = 0L
        val sentSeqs = mutableListOf<Long>()
        val transport = object : RemoteOutboxTransport {
            override suspend fun publishNowPlaying(entity: PendingNowPlayingEntity, deviceId: String): RemoteSyncResult {
                sentSeqs.add(entity.deviceSeq)
                return RemoteSyncResult.Success(needsResolution = true)
            }
            override suspend fun reportListens(items: List<PendingListenEntity>) = RemoteSyncResult.Success()
            override suspend fun pokeResolveTrack(artist: String, title: String) = Unit
        }
        val coordinator = OutboxFlushCoordinator(dao, transport, { "dev-1" }, { ++seq }, {})

        coordinator.enqueueNowPlaying(NowPlayingEmission.Playing(100, "com.spotify.music", "spotify", "A", "X"))
        coordinator.enqueueNowPlaying(NowPlayingEmission.Playing(200, "com.spotify.music", "spotify", "B", "Y"))
        assertTrue(coordinator.flushNow())

        assertEquals(listOf(2L), sentSeqs)
        assertNull(dao.np)
    }

    @Test
    fun retryableErrorKeepsItemsAndSchedulesWorker() = runTest {
        val dao = FakeOutboxDao()
        var retriesScheduled = 0
        val transport = object : RemoteOutboxTransport {
            override suspend fun publishNowPlaying(entity: PendingNowPlayingEntity, deviceId: String) =
                RemoteSyncResult.RetryableError
            override suspend fun reportListens(items: List<PendingListenEntity>) =
                RemoteSyncResult.RetryableError
            override suspend fun pokeResolveTrack(artist: String, title: String) = Unit
        }
        val coordinator = OutboxFlushCoordinator(dao, transport, { "dev-1" }, { 1L }, { retriesScheduled++ })

        coordinator.enqueueListen(CompletedListen(1000, "com.spotify.music", "spotify", "Song", "Art", playedMs = 60_000), 1234L)
        assertFalse(coordinator.flushNow())
        assertEquals(1, dao.listens.size)
        assertTrue(retriesScheduled >= 1)
    }

    @Test
    fun permanentErrorDropsBadRowWithoutLooping() = runTest {
        val dao = FakeOutboxDao()
        var retriesScheduled = 0
        val transport = object : RemoteOutboxTransport {
            override suspend fun publishNowPlaying(entity: PendingNowPlayingEntity, deviceId: String) =
                RemoteSyncResult.PermanentError
            override suspend fun reportListens(items: List<PendingListenEntity>) =
                RemoteSyncResult.PermanentError
            override suspend fun pokeResolveTrack(artist: String, title: String) = Unit
        }
        val coordinator = OutboxFlushCoordinator(dao, transport, { "dev-1" }, { 1L }, { retriesScheduled++ })

        coordinator.enqueueNowPlaying(NowPlayingEmission.Playing(100, "com.spotify.music", "spotify", "Bad", "Track"))
        assertTrue(coordinator.flushNow())
        assertNull(dao.np)
        assertEquals(0, retriesScheduled)
    }
}
