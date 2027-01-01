package com.snapcull.app.data.db

import android.content.Context
import android.net.Uri
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.snapcull.app.data.model.MediaItem

@Entity(tableName = "media_state")
data class MediaStateEntity(
    @PrimaryKey val mediaId: Long,
    val uri: String = "",
    val sizeBytes: Long = 0L,
    val mimeType: String = "",
    val status: String = "PENDING",
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Hash perceptual cacheado de una imagen (para detectar duplicados sin re-decodificar).
 * colorBits = -1 indica que no se pudo calcular (se trata como "procesado").
 */
@Entity(tableName = "media_hash")
data class MediaHashEntity(
    @PrimaryKey val mediaId: Long,
    val sizeBytes: Long,
    val dateTaken: Long,
    val hash: Long,
    val colorBits: Int,
)

/**
 * Score de nitidez cacheado de una imagen (varianza del laplaciano).
 * Cuanto menor score, más borrosa. Un score negativo indica que no se pudo calcular.
 */
@Entity(tableName = "media_blur")
data class MediaBlurEntity(
    @PrimaryKey val mediaId: Long,
    val sizeBytes: Long,
    val dateTaken: Long,
    val score: Float,
)

/** Estadísticas acumuladas de limpieza (fila única, id = 1). */
@Entity(tableName = "media_stats")
data class StatsEntity(
    @PrimaryKey val id: Int = 1,
    val freedBytes: Long = 0L,
    val deletedCount: Int = 0,
)

@Dao
interface MediaDao {
    @Query("SELECT * FROM media_state WHERE mediaId = :id")
    suspend fun get(id: Long): MediaStateEntity?

    @Query("SELECT * FROM media_state")
    suspend fun all(): List<MediaStateEntity>

    @Query("SELECT * FROM media_state WHERE status = :status")
    suspend fun byStatus(status: String): List<MediaStateEntity>

    @Upsert
    suspend fun upsert(state: MediaStateEntity)

    @Query("DELETE FROM media_state WHERE mediaId = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM media_hash")
    suspend fun allHashes(): List<MediaHashEntity>

    @Upsert
    suspend fun upsertHashes(hashes: List<MediaHashEntity>)

    @Query("DELETE FROM media_state")
    suspend fun clearStates()

    @Query("DELETE FROM media_hash")
    suspend fun clearHashes()

    @Query("SELECT COUNT(*) FROM media_state")
    suspend fun countStates(): Int

    @Query("SELECT COUNT(*) FROM media_hash")
    suspend fun countHashes(): Int

    @Query("SELECT * FROM media_blur")
    suspend fun allBlur(): List<MediaBlurEntity>

    @Upsert
    suspend fun upsertBlur(items: List<MediaBlurEntity>)

    @Query("DELETE FROM media_blur")
    suspend fun clearBlur()

    @Query("SELECT COUNT(*) FROM media_blur")
    suspend fun countBlur(): Int

    @Query("DELETE FROM media_state WHERE mediaId IN (:ids)")
    suspend fun deleteStates(ids: List<Long>)

    @Query("DELETE FROM media_hash WHERE mediaId IN (:ids)")
    suspend fun deleteHashes(ids: List<Long>)

    @Query("DELETE FROM media_blur WHERE mediaId IN (:ids)")
    suspend fun deleteBlur(ids: List<Long>)

    @Query("SELECT * FROM media_stats WHERE id = 1")
    suspend fun stats(): StatsEntity?

    @Upsert
    suspend fun upsertStats(stats: StatsEntity)

    @Query("DELETE FROM media_stats")
    suspend fun clearStats()
}

fun MediaStateEntity.toMediaItem(): MediaItem = MediaItem(
    id = mediaId,
    uri = Uri.parse(uri),
    mimeType = mimeType,
    sizeBytes = sizeBytes,
)

@Database(
    entities = [MediaStateEntity::class, MediaHashEntity::class, MediaBlurEntity::class, StatsEntity::class],
    version = 4,
    exportSchema = false,
)
abstract class SnapCullDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao

    companion object {
        @Volatile
        private var INSTANCE: SnapCullDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `media_hash` (" +
                        "`mediaId` INTEGER NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`dateTaken` INTEGER NOT NULL, " +
                        "`hash` INTEGER NOT NULL, " +
                        "`colorBits` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`mediaId`))"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `media_blur` (" +
                        "`mediaId` INTEGER NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`dateTaken` INTEGER NOT NULL, " +
                        "`score` REAL NOT NULL, " +
                        "PRIMARY KEY(`mediaId`))"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `media_stats` (" +
                        "`id` INTEGER NOT NULL, " +
                        "`freedBytes` INTEGER NOT NULL, " +
                        "`deletedCount` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))"
                )
            }
        }

        fun get(context: Context): SnapCullDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SnapCullDatabase::class.java,
                    "snapcull.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { INSTANCE = it }
            }
    }
}
