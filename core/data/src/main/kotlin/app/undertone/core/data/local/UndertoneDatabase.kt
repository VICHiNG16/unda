package app.undertone.core.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

@Entity(tableName = "local_listens")
data class LocalListenEntity(
    @PrimaryKey val playedAtEpochMs: Long,
    val pkg: String,
    val sourceApp: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val coverUrl: String? = null,
    val durationMs: Long? = null,
    val playedMs: Long,
    val itunesId: Long? = null,
    val itunesTrackUrl: String? = null,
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
interface LocalListenDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: LocalListenEntity)

    @Query("SELECT * FROM local_listens WHERE playedAtEpochMs >= :sinceEpochMs ORDER BY playedAtEpochMs DESC LIMIT :limit")
    suspend fun getRecent(sinceEpochMs: Long, limit: Int = 300): List<LocalListenEntity>

    @Query("SELECT * FROM local_listens ORDER BY playedAtEpochMs DESC")
    suspend fun getAll(): List<LocalListenEntity>

    @Query("UPDATE local_listens SET album = :album, coverUrl = :coverUrl, itunesId = :itunesId, itunesTrackUrl = :itunesTrackUrl WHERE playedAtEpochMs = :playedAtEpochMs")
    suspend fun updateArtwork(
        playedAtEpochMs: Long,
        album: String?,
        coverUrl: String?,
        itunesId: Long?,
        itunesTrackUrl: String?,
    )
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

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS local_listens (
                playedAtEpochMs INTEGER NOT NULL PRIMARY KEY,
                pkg TEXT NOT NULL,
                sourceApp TEXT NOT NULL,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                album TEXT,
                coverUrl TEXT,
                durationMs INTEGER,
                playedMs INTEGER NOT NULL,
                itunesId INTEGER,
                itunesTrackUrl TEXT
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT OR IGNORE INTO local_listens (playedAtEpochMs, pkg, sourceApp, title, artist, album, coverUrl, durationMs, playedMs, itunesId, itunesTrackUrl)
            SELECT playedAtEpochMs, pkg, sourceApp, title, artist, NULL, NULL, durationMs, playedMs, NULL, NULL
            FROM pending_listens
            """.trimIndent(),
        )
    }
}

@Database(
    entities = [
        PendingNowPlayingEntity::class,
        PendingListenEntity::class,
        LocalListenEntity::class,
        CachedFeedEntity::class,
        PackageOverrideEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class UndertoneDatabase : RoomDatabase() {
    abstract fun outboxDao(): OutboxDao
    abstract fun localListenDao(): LocalListenDao
    abstract fun feedCacheDao(): FeedCacheDao
    abstract fun packageOverrideDao(): PackageOverrideDao
}
