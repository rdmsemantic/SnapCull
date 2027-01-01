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

/**
 * Ubicación resuelta de una foto (caché del análisis por país).
 * Una fila sin país (lat/lon = 0, countryCode = null) indica que la foto ya se
 * examinó y no tiene GPS o no se pudo resolver.
 */
@Entity(tableName = "media_geo")
data class MediaGeoEntity(
    @PrimaryKey val mediaId: Long,
    val sizeBytes: Long,
    val dateTaken: Long,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val countryCode: String? = null,
    val countryName: String? = null,
)

/**
 * Resultado del análisis de caras de una imagen (para Retratos y Fotos en grupo).
 * faceCount < 0 indica que no se pudo analizar.
 */
@Entity(tableName = "media_face")
data class MediaFaceEntity(
    @PrimaryKey val mediaId: Long,
    val sizeBytes: Long,
    val dateTaken: Long,
    val faceCount: Int,
)

/**
 * Clasificación cacheada por tipo (GIF, stickers, capturas, descargas, memes).
 * flags es una máscara de bits (ver TypeFlags en TypeClassifier).
 */
@Entity(tableName = "media_type")
data class MediaTypeEntity(
    @PrimaryKey val mediaId: Long,
    val sizeBytes: Long,
    val dateTaken: Long,
    val flags: Int,
)

/** Caché del catálogo de mazos (fila única id = 1) para carga inicial instantánea. */
@Entity(tableName = "catalog_cache")
data class CatalogCacheEntity(
    @PrimaryKey val id: Int = 1,
    val fingerprint: String,
    val payload: String,
    val updatedAt: Long,
)

/** Estadísticas acumuladas de limpieza (fila única, id = 1). */
@Entity(tableName = "media_stats")
data class StatsEntity(
    @PrimaryKey val id: Int = 1,
    val freedBytes: Long = 0L,
    val deletedCount: Int = 0,
)

/** Estadísticas diarias para el gráfico de evolución (day = epochDay local). */
@Entity(tableName = "stats_daily")
data class DailyStatsEntity(
    @PrimaryKey val day: Long,
    val reviewed: Int = 0,
    val deleted: Int = 0,
    val freedBytes: Long = 0L,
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

    @Query(
        "INSERT INTO stats_daily (day, reviewed, deleted, freedBytes) VALUES (:day, :reviewed, :deleted, :bytes) " +
            "ON CONFLICT(day) DO UPDATE SET " +
            "reviewed = MAX(0, reviewed + :reviewed), " +
            "deleted = deleted + :deleted, " +
            "freedBytes = freedBytes + :bytes"
    )
    suspend fun addDaily(day: Long, reviewed: Int, deleted: Int, bytes: Long)

    @Query("SELECT * FROM stats_daily WHERE day >= :fromDay ORDER BY day")
    suspend fun dailySince(fromDay: Long): List<DailyStatsEntity>

    @Query("SELECT COALESCE(SUM(reviewed), 0) FROM stats_daily")
    suspend fun totalReviewed(): Int

    @Query("DELETE FROM stats_daily")
    suspend fun clearDaily()

    @Query("SELECT * FROM media_geo")
    suspend fun allGeo(): List<MediaGeoEntity>

    @Upsert
    suspend fun upsertGeo(entries: List<MediaGeoEntity>)

    @Query("DELETE FROM media_geo")
    suspend fun clearGeo()

    @Query("DELETE FROM media_geo WHERE mediaId IN (:ids)")
    suspend fun deleteGeo(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM media_geo WHERE countryCode IS NOT NULL")
    suspend fun countGeoLocated(): Int

    @Query("SELECT * FROM media_face")
    suspend fun allFaces(): List<MediaFaceEntity>

    @Upsert
    suspend fun upsertFaces(items: List<MediaFaceEntity>)

    @Query("DELETE FROM media_face")
    suspend fun clearFaces()

    @Query("DELETE FROM media_face WHERE mediaId IN (:ids)")
    suspend fun deleteFaces(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM media_face")
    suspend fun countFaces(): Int

    @Query("SELECT * FROM media_type")
    suspend fun allTypes(): List<MediaTypeEntity>

    @Upsert
    suspend fun upsertTypes(items: List<MediaTypeEntity>)

    @Query("DELETE FROM media_type")
    suspend fun clearTypes()

    @Query("DELETE FROM media_type WHERE mediaId IN (:ids)")
    suspend fun deleteTypes(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM media_type")
    suspend fun countTypes(): Int

    @Query("SELECT * FROM catalog_cache WHERE id = 1")
    suspend fun catalogCache(): CatalogCacheEntity?

    @Upsert
    suspend fun upsertCatalogCache(entry: CatalogCacheEntity)

    @Query("DELETE FROM catalog_cache")
    suspend fun clearCatalogCache()

    @Query("SELECT COALESCE(MAX(updatedAt), 0) FROM media_state")
    suspend fun maxStateUpdatedAt(): Long
}

fun MediaStateEntity.toMediaItem(): MediaItem = MediaItem(
    id = mediaId,
    uri = Uri.parse(uri),
    mimeType = mimeType,
    sizeBytes = sizeBytes,
)

@Database(
    entities = [
        MediaStateEntity::class, MediaHashEntity::class, MediaBlurEntity::class,
        StatsEntity::class, DailyStatsEntity::class, MediaGeoEntity::class,
        MediaFaceEntity::class, MediaTypeEntity::class, CatalogCacheEntity::class,
    ],
    version = 8,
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

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `stats_daily` (" +
                        "`day` INTEGER NOT NULL, " +
                        "`reviewed` INTEGER NOT NULL, " +
                        "`deleted` INTEGER NOT NULL, " +
                        "`freedBytes` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`day`))"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `media_geo` (" +
                        "`mediaId` INTEGER NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`dateTaken` INTEGER NOT NULL, " +
                        "`lat` REAL NOT NULL, " +
                        "`lon` REAL NOT NULL, " +
                        "`countryCode` TEXT, " +
                        "`countryName` TEXT, " +
                        "PRIMARY KEY(`mediaId`))"
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `media_face` (" +
                        "`mediaId` INTEGER NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`dateTaken` INTEGER NOT NULL, " +
                        "`faceCount` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`mediaId`))"
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `media_type` (" +
                        "`mediaId` INTEGER NOT NULL, " +
                        "`sizeBytes` INTEGER NOT NULL, " +
                        "`dateTaken` INTEGER NOT NULL, " +
                        "`flags` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`mediaId`))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `catalog_cache` (" +
                        "`id` INTEGER NOT NULL, " +
                        "`fingerprint` TEXT NOT NULL, " +
                        "`payload` TEXT NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, " +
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
                ).addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                    MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
                ).build().also { INSTANCE = it }
            }
    }
}
