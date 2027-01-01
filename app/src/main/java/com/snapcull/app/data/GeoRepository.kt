package com.snapcull.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.snapcull.app.data.db.MediaDao
import com.snapcull.app.data.db.MediaGeoEntity
import com.snapcull.app.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Extrae las coordenadas GPS del EXIF de las fotos y las resuelve a país.
 * El resultado se cachea en Room (tabla media_geo) para no releer el EXIF en cada escaneo.
 */
class GeoRepository(
    context: Context,
    private val repo: MediaStoreRepository,
    private val dao: MediaDao,
) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val countries = CountryResolver(appContext)

    fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_MEDIA_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Analiza las fotos nuevas o modificadas (solo imágenes) y devuelve cuántas
     * tienen país resuelto. [onProgress] recibe (procesadas, total a procesar).
     */
    suspend fun scan(onProgress: (Int, Int) -> Unit = { _, _ -> }): Int = withContext(Dispatchers.IO) {
        val items = repo.allItems().filter { !it.isVideo }
        val cached = dao.allGeo().associateBy { it.mediaId }
        val pending = items.filter { m ->
            val g = cached[m.id]
            g == null || g.sizeBytes != m.sizeBytes || g.dateTaken != m.dateTaken
        }
        val total = pending.size
        onProgress(0, total)
        val buffer = ArrayList<MediaGeoEntity>(128)
        var done = 0
        for (m in pending) {
            buffer.add(readGeo(m))
            done++
            if (buffer.size >= 128) {
                dao.upsertGeo(buffer.toList())
                buffer.clear()
            }
            if (done % 5 == 0 || done == total) onProgress(done, total)
        }
        if (buffer.isNotEmpty()) dao.upsertGeo(buffer.toList())
        onProgress(total, total)
        items.size
    }

    private fun readGeo(item: MediaItem): MediaGeoEntity {
        var lat = 0.0
        var lon = 0.0
        var code: String? = null
        var name: String? = null
        try {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasLocationPermission()) {
                MediaStore.setRequireOriginal(item.uri)
            } else {
                item.uri
            }
            resolver.openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                val latLong = exif.latLong
                if (latLong != null && latLong.size >= 2) {
                    lat = latLong[0]
                    lon = latLong[1]
                    val country = countries.countryFor(lat, lon)
                    code = country?.first
                    name = country?.second
                }
            }
        } catch (_: Throwable) {
            // Archivo ilegible o sin EXIF: se guarda como "sin ubicación" para no reintentar.
        }
        return MediaGeoEntity(
            mediaId = item.id,
            sizeBytes = item.sizeBytes,
            dateTaken = item.dateTaken,
            lat = lat,
            lon = lon,
            countryCode = code,
            countryName = name,
        )
    }
}
