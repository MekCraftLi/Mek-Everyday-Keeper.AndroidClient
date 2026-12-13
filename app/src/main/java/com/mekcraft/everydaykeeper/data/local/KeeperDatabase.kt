package com.mekcraft.everydaykeeper.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "local_events")
data class LocalEventEntity(
    @PrimaryKey val id: String,
    val deviceId: String,
    val startAt: Long,
    val endAt: Long,
    val durationMs: Long,
    val processName: String,
    val appLabel: String?,
    val isIdle: Boolean,
    val autoTagsJson: String,
    val synced: Boolean = false,
)

@Entity(tableName = "local_metrics")
data class LocalMetricEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val deviceId: String,
    val metric: String,
    val ts: Long,
    val value: Double,
    val synced: Boolean = false,
)

@Entity(tableName = "local_entities")
data class LocalSnapshotEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val deviceId: String,
    val externalKey: String,
    val dataHash: String,
    val dataJson: String,
    val updatedAt: Long,
    val synced: Boolean = false,
)

@Entity(tableName = "local_assets")
data class LocalAssetEntity(
    @PrimaryKey val id: String,
    val contentUri: String,
    val kind: String,
    val sha256: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int?,
    val height: Int?,
    val capturedAt: Long,
    val synced: Boolean = false,
    val metadataJson: String? = null,
)

@Entity(tableName = "sync_cursors")
data class SyncCursorEntity(
    @PrimaryKey val key: String,
    val value: Long,
)

@Dao
interface KeeperDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvents(events: List<LocalEventEntity>)

    @Query("SELECT * FROM local_events WHERE synced = 0 ORDER BY startAt ASC LIMIT :limit")
    suspend fun getUnsyncedEvents(limit: Int = 200): List<LocalEventEntity>

    @Query("UPDATE local_events SET synced = 1 WHERE id IN (:ids)")
    suspend fun markEventsSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM local_events WHERE synced = 0")
    suspend fun countUnsyncedEvents(): Int

    @Insert
    suspend fun insertMetrics(metrics: List<LocalMetricEntity>)

    @Query("SELECT * FROM local_metrics WHERE synced = 0 ORDER BY ts ASC LIMIT :limit")
    suspend fun getUnsyncedMetrics(limit: Int = 500): List<LocalMetricEntity>

    @Query("UPDATE local_metrics SET synced = 1 WHERE rowId IN (:rowIds)")
    suspend fun markMetricsSynced(rowIds: List<Long>)

    @Query("SELECT COUNT(*) FROM local_metrics WHERE synced = 0")
    suspend fun countUnsyncedMetrics(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntities(entities: List<LocalSnapshotEntity>)

    @Query("SELECT dataHash FROM local_entities WHERE kind = :kind AND externalKey = :key LIMIT 1")
    suspend fun getEntityHash(kind: String, key: String): String?

    @Query("SELECT * FROM local_entities WHERE synced = 0 LIMIT :limit")
    suspend fun getUnsyncedEntities(limit: Int = 50): List<LocalSnapshotEntity>

    @Query("UPDATE local_entities SET synced = 1 WHERE id IN (:ids)")
    suspend fun markEntitiesSynced(ids: List<String>)

    @Query("SELECT COUNT(*) FROM local_entities WHERE synced = 0")
    suspend fun countUnsyncedEntities(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAssets(assets: List<LocalAssetEntity>)

    @Query("SELECT * FROM local_assets WHERE synced = 0 ORDER BY capturedAt ASC LIMIT :limit")
    suspend fun getUnsyncedAssets(limit: Int = 20): List<LocalAssetEntity>

    @Query("SELECT * FROM local_assets WHERE synced = 0 ORDER BY capturedAt DESC LIMIT :limit")
    suspend fun getUnsyncedAssetsRecent(limit: Int = 60): List<LocalAssetEntity>

    @Query("UPDATE local_assets SET synced = 1 WHERE id = :id")
    suspend fun markAssetSynced(id: String)

    @Query("DELETE FROM local_assets WHERE id = :id")
    suspend fun deleteAssetById(id: String)

    @Query("SELECT COUNT(*) FROM local_assets WHERE synced = 0")
    suspend fun countUnsyncedAssets(): Int

    @Query("SELECT COUNT(*) FROM local_assets WHERE sha256 = :sha256 LIMIT 1")
    suspend fun hasAssetSha256(sha256: String): Int

    @Query("SELECT value FROM sync_cursors WHERE `key` = :key LIMIT 1")
    suspend fun getCursor(key: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putCursor(cursor: SyncCursorEntity)

    @Query("SELECT * FROM local_events WHERE startAt >= :fromMs AND startAt <= :toMs ORDER BY startAt ASC")
    suspend fun getEventsBetween(fromMs: Long, toMs: Long): List<LocalEventEntity>

    @Query("SELECT * FROM local_events WHERE endAt >= :fromMs AND startAt <= :toMs ORDER BY startAt ASC")
    suspend fun getEventsOverlapping(fromMs: Long, toMs: Long): List<LocalEventEntity>

    @Query("SELECT * FROM local_metrics WHERE metric = :metric AND ts >= :fromMs AND ts <= :toMs ORDER BY ts ASC")
    suspend fun getMetricsBetween(metric: String, fromMs: Long, toMs: Long): List<LocalMetricEntity>

    @Query("SELECT * FROM local_entities WHERE kind = :kind")
    suspend fun getEntitiesByKind(kind: String): List<LocalSnapshotEntity>

    @Query("DELETE FROM local_entities WHERE id = :id")
    suspend fun deleteEntityById(id: String)
}

@Database(
    entities = [
        LocalEventEntity::class,
        LocalMetricEntity::class,
        LocalSnapshotEntity::class,
        LocalAssetEntity::class,
        SyncCursorEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class KeeperDatabase : RoomDatabase() {
    abstract fun dao(): KeeperDao

    companion object {
        @Volatile
        private var instance: KeeperDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_assets ADD COLUMN metadataJson TEXT")
            }
        }

        fun getInstance(context: Context): KeeperDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    KeeperDatabase::class.java,
                    "keeper_android.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
