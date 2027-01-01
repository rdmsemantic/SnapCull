package com.snapcull.app.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import com.snapcull.app.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Acceso a MediaStore. Todas las operaciones se ejecutan en el dispatcher IO.
 *
 * La fecha efectiva de cada ítem es `DATE_TAKEN` cuando existe, y si no,
 * `DATE_ADDED * 1000` (para capturas/descargas que carecen de EXIF).
 */
class MediaStoreRepository(context: Context) {

    private val resolver = context.applicationContext.contentResolver

    companion object {
        // 2001-09-09 y margen de 1 día hacia el futuro
        private const val MIN_VALID_MS = 1_000_000_000_000L
        private val MAX_VALID_MS = System.currentTimeMillis() + 86_400_000L
    }

    private val imageProjection = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.Images.ImageColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_ADDED,
    )

    private val videoProjection = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.Video.VideoColumns.DATE_TAKEN,
        MediaStore.Video.VideoColumns.DURATION,
        MediaStore.MediaColumns.DATE_ADDED,
    )

    /** Todos los ítems (imágenes + vídeo) ordenados por fecha efectiva descendente. */
    suspend fun allItems(): List<MediaItem> = withContext(Dispatchers.IO) {
        val images = query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageProjection,
            null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC", isVideo = false,
        )
        val videos = query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, videoProjection,
            null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC", isVideo = true,
        )
        (images + videos).sortedByDescending { it.dateTaken }
    }

    /** Lee los primeros bytes de un archivo (para detectar formatos animados por cabecera). */
    suspend fun readHeader(item: MediaItem, maxBytes: Int = 64): ByteArray? =
        withContext(Dispatchers.IO) {
            try {
                resolver.openInputStream(item.uri)?.use { input ->
                    val buf = ByteArray(maxBytes)
                    var read = 0
                    while (read < maxBytes) {
                        val n = input.read(buf, read, maxBytes - read)
                        if (n <= 0) break
                        read += n
                    }
                    if (read > 0) buf.copyOf(read) else null
                }
            } catch (t: Throwable) {
                null
            }
        }

    /** Miniaturas redimensionadas y con EXIF aplicado (API 29+). */
    suspend fun loadThumbnail(item: MediaItem, target: Size = Size(1080, 1440)): Bitmap? =
        withContext(Dispatchers.IO) {
            try {
                resolver.loadThumbnail(item.uri, target, null)
            } catch (t: Throwable) {
                null
            }
        }

    /**
     * Huella barata de la galería: recuento, max(date_modified) y max(_id) de
     * imágenes y vídeos. Se usa para invalidar la caché de mazos.
     */
    suspend fun mediaFingerprint(): String = withContext(Dispatchers.IO) {
        fun agg(collection: Uri): String {
            // Intento con agregados SQL; si el proveedor no lo permite, recorrido ligero.
            try {
                resolver.query(
                    collection,
                    arrayOf("COUNT(*)", "MAX(${MediaStore.MediaColumns.DATE_MODIFIED})", "MAX(${MediaStore.MediaColumns._ID})"),
                    null, null, null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        return "${c.getLong(0)}:${c.getLong(1)}:${c.getLong(2)}"
                    }
                }
            } catch (_: Throwable) {
            }
            var count = 0L
            var maxMod = 0L
            var maxId = 0L
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_MODIFIED),
                null, null, null,
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val modCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                while (c.moveToNext()) {
                    count++
                    val id = if (!c.isNull(idCol)) c.getLong(idCol) else 0L
                    val mod = if (!c.isNull(modCol)) c.getLong(modCol) else 0L
                    if (id > maxId) maxId = id
                    if (mod > maxMod) maxMod = mod
                }
            }
            return "$count:$maxMod:$maxId"
        }
        val images = agg(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        val videos = agg(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        "$images|$videos"
    }

    private fun query(
        collection: Uri,
        projection: Array<String>,
        selection: String?,
        args: Array<String>?,
        orderBy: String?,
        isVideo: Boolean,
    ): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        resolver.query(collection, projection, selection, args, orderBy)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val wCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val hCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val pathCol = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            val nameCol = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Images.ImageColumns.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val durCol = if (isVideo) c.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val taken = if (!c.isNull(dateCol)) c.getLong(dateCol) else 0L
                val added = if (!c.isNull(addedCol)) c.getLong(addedCol) else 0L
                // dateTaken válido = epoch en ms posterior a 2001; si no (0, segundos, basura), usar dateAdded
                val effective = if (taken in MIN_VALID_MS..MAX_VALID_MS) taken else added * 1000L
                items.add(
                    MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        mimeType = c.getString(mimeCol) ?: if (isVideo) "video/*" else "image/*",
                        sizeBytes = if (!c.isNull(sizeCol)) c.getLong(sizeCol) else 0L,
                        dateTaken = effective,
                        width = if (!c.isNull(wCol)) c.getInt(wCol) else 0,
                        height = if (!c.isNull(hCol)) c.getInt(hCol) else 0,
                        durationMs = if (durCol >= 0 && !c.isNull(durCol)) c.getLong(durCol) else 0L,
                        relativePath = if (pathCol >= 0 && !c.isNull(pathCol)) c.getString(pathCol).orEmpty() else "",
                        fileName = if (nameCol >= 0 && !c.isNull(nameCol)) c.getString(nameCol).orEmpty() else "",
                    )
                )
            }
        }
        return items
    }
}
