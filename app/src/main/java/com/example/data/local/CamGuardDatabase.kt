package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

object CameraStatusValues {
    const val ACTIVE_IN_RANGE = "ACTIVE_IN_RANGE"
    const val ACTIVE_OUT_OF_RANGE = "ACTIVE_OUT_OF_RANGE"
    const val OFFLINE_STALE = "OFFLINE_STALE"
    const val VERIFIED_SAFE = "VERIFIED_SAFE"
    const val BLOCKED_FLAGGED = "BLOCKED_FLAGGED"
}

@Entity(tableName = "authorized_cameras")
data class AuthorizedCameraEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val hostIp: String,
    val port: Int = 80,
    val onEndpointUrl: String = "",
    val offEndpointUrl: String = "",
    val isPoweredOn: Boolean = true,
    val lastReachable: Boolean = false,
    val lastStatusMessage: String = "Not checked yet",
    val lastCheckedMs: Long = 0L
)

@Entity(tableName = "detection_logs")
data class DetectionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceName: String,
    val macOrHost: String,
    val vendor: String,
    val transport: String,
    val threatLevel: String,
    val distanceMeters: Float,
    val rssiDbm: Int,
    val deterrentTriggered: Boolean,
    val timestampMs: Long
)

@Entity(tableName = "detected_cameras")
data class DetectedCameraEntity(
    @PrimaryKey val cameraKey: String,
    val displayName: String,
    val address: String,
    val vendor: String,
    val discoverySource: String,
    val threatLevel: String,
    val matchReason: String,
    val status: String,
    val rssiDbm: Int,
    val distanceMeters: Float,
    val openPortsCsv: String,
    val firstDetectedMs: Long,
    val lastSeenMs: Long,
    val detectionCount: Int,
    val isAcknowledged: Boolean = false
)

@Dao
interface AuthorizedCameraDao {
    @Query("SELECT * FROM authorized_cameras ORDER BY id DESC")
    fun observeAll(): Flow<List<AuthorizedCameraEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(camera: AuthorizedCameraEntity): Long

    @Update
    suspend fun update(camera: AuthorizedCameraEntity)

    @Delete
    suspend fun delete(camera: AuthorizedCameraEntity)

    @Query("SELECT * FROM authorized_cameras WHERE hostIp = :hostIp LIMIT 1")
    suspend fun findByHost(hostIp: String): AuthorizedCameraEntity?
}

@Dao
interface DetectionLogDao {
    @Query("SELECT * FROM detection_logs ORDER BY timestampMs DESC LIMIT 200")
    fun observeRecent(): Flow<List<DetectionLogEntity>>

    @Insert
    suspend fun insert(log: DetectionLogEntity)

    @Query("DELETE FROM detection_logs")
    suspend fun clearAll()
}

@Dao
interface DetectedCameraDao {
    @Query("SELECT * FROM detected_cameras ORDER BY lastSeenMs DESC")
    fun observeAll(): Flow<List<DetectedCameraEntity>>

    @Query("SELECT * FROM detected_cameras WHERE discoverySource = :source ORDER BY lastSeenMs DESC")
    fun observeBySource(source: String): Flow<List<DetectedCameraEntity>>

    @Query("SELECT COUNT(*) FROM detected_cameras WHERE status IN ('ACTIVE_IN_RANGE', 'ACTIVE_OUT_OF_RANGE')")
    fun observeActiveCount(): Flow<Int>

    @Query("SELECT * FROM detected_cameras WHERE cameraKey = :cameraKey LIMIT 1")
    suspend fun findByKey(cameraKey: String): DetectedCameraEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(camera: DetectedCameraEntity)

    @Query("UPDATE detected_cameras SET status = :status, isAcknowledged = :acknowledged WHERE cameraKey = :cameraKey")
    suspend fun updateStatus(cameraKey: String, status: String, acknowledged: Boolean)

    @Query(
        "UPDATE detected_cameras SET status = 'OFFLINE_STALE' " +
            "WHERE lastSeenMs < :cutoffMs AND status IN ('ACTIVE_IN_RANGE', 'ACTIVE_OUT_OF_RANGE')"
    )
    suspend fun markStaleAsOffline(cutoffMs: Long)

    @Query("DELETE FROM detected_cameras WHERE cameraKey = :cameraKey")
    suspend fun deleteByKey(cameraKey: String)

    @Query("DELETE FROM detected_cameras")
    suspend fun clearAll()
}

@Database(
    entities = [
        AuthorizedCameraEntity::class,
        DetectionLogEntity::class,
        DetectedCameraEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class CamGuardDatabase : RoomDatabase() {
    abstract fun authorizedCameraDao(): AuthorizedCameraDao
    abstract fun detectionLogDao(): DetectionLogDao
    abstract fun detectedCameraDao(): DetectedCameraDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `detected_cameras` (
                        `cameraKey` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `address` TEXT NOT NULL,
                        `vendor` TEXT NOT NULL,
                        `discoverySource` TEXT NOT NULL,
                        `threatLevel` TEXT NOT NULL,
                        `matchReason` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `rssiDbm` INTEGER NOT NULL,
                        `distanceMeters` REAL NOT NULL,
                        `openPortsCsv` TEXT NOT NULL,
                        `firstDetectedMs` INTEGER NOT NULL,
                        `lastSeenMs` INTEGER NOT NULL,
                        `detectionCount` INTEGER NOT NULL,
                        `isAcknowledged` INTEGER NOT NULL,
                        PRIMARY KEY(`cameraKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: CamGuardDatabase? = null

        fun getInstance(context: Context): CamGuardDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CamGuardDatabase::class.java,
                    "camguard_db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
