package app.undertone.core.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "pending_now_playing")
data class PendingNowPlayingEntity(
    @PrimaryKey val slot: Int = 0, // Single-row coalesced queue: only the latest state matters.
    val stateCode: Int,            // 0 stopped, 1 playing, 2 paused
    val pkg: String,
    val sourceApp: String,
    val title: String,
    val artist: String,
    val durationMs: Long?,
    val positionMs: Long,
    val speed: Float,
    val deviceSeq: Long,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "pending_listens")
data class PendingListenEntity(
    @PrimaryKey val playedAtEpochMs: Long,
    val pkg: String,
    val sourceApp: String,
    val title: String,
    val artist: String,
    val durationMs: Long?,
    val playedMs: Long,
    val attempts: Int = 0,
)

@Entity(tableName = "cached_feed")
data class CachedFeedEntity(
    @PrimaryKey val userId: String,
    val username: String,
    val displayName: String?,
    val avatarUrl: String?,
    val trackId: String?,
    val title: String,
    val artist: String,
    val album: String?,
    val coverUrl: String?,
    val durationMs: Long?,
    val deezerId: Long?,
    val itunesId: Long?,
    val itunesTrackUrl: String?,
    val isrc: String?,
    val rawKeyHex: String,
    val sourceApp: String,
    val stateCode: Int,
    val startedAtEpochMs: Long,
    val expectedEndAtEpochMs: Long?,
    val updatedAtEpochMs: Long,
)

@Entity(tableName = "package_overrides")
data class PackageOverrideEntity(
    @PrimaryKey val packageName: String,
    val label: String,
    val allowed: Boolean,
)

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNowPlaying(entity: PendingNowPlayingEntity)

    @Query("SELECT * FROM pending_now_playing WHERE slot = 0 LIMIT 1")
    suspend fun getPendingNowPlaying(): PendingNowPlayingEntity?

    @Query("DELETE FROM pending_now_playing WHERE slot = 0 AND deviceSeq <= :ackedSeq")
    suspend fun clearNowPlayingIfAcked(ackedSeq: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertListen(entity: PendingListenEntity)

    @Query("SELECT * FROM pending_listens ORDER BY playedAtEpochMs ASC LIMIT :limit")
    suspend fun getPendingListens(limit: Int = 50): List<PendingListenEntity>

    @Query("DELETE FROM pending_listens WHERE playedAtEpochMs IN (:playedAtList)")
    suspend fun deleteListens(playedAtList: List<Long>)

    @Query("SELECT COUNT(*) FROM pending_listens")
    fun observePendingListenCount(): Flow<Int>
}

@Dao
interface FeedCacheDao {
    @Query("SELECT * FROM cached_feed ORDER BY updatedAtEpochMs DESC")
    suspend fun getAll(): List<CachedFeedEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CachedFeedEntity>)

    @Query("DELETE FROM cached_feed")
    suspend fun clearAll()
}

@Dao
interface PackageOverrideDao {
    @Query("SELECT * FROM package_overrides ORDER BY label ASC")
    fun observeAll(): Flow<List<PackageOverrideEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PackageOverrideEntity)

    @Query("DELETE FROM package_overrides WHERE packageName = :packageName")
    suspend fun delete(packageName: String)
}

@Database(
    entities = [
        PendingNowPlayingEntity::class,
        PendingListenEntity::class,
        CachedFeedEntity::class,
        PackageOverrideEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class UndertoneDatabase : RoomDatabase() {
    abstract fun outboxDao(): OutboxDao
    abstract fun feedCacheDao(): FeedCacheDao
    abstract fun packageOverrideDao(): PackageOverrideDao
}
