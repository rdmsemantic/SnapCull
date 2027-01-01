package com.snapcull.app.domain

import android.graphics.Bitmap
import android.util.Size
import com.snapcull.app.data.MediaStoreRepository
import com.snapcull.app.data.db.MediaHashEntity
import com.snapcull.app.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Calcula el hash perceptual (dHash) de imágenes de forma incremental:
 * reutiliza los hashes cacheados y solo decodifica ítems nuevos o modificados.
 */
class DuplicateDetector(private val repo: MediaStoreRepository) {

    /**
     * @param items      todos los ítems de la galería
     * @param cached     hashes ya calculados (mediaId -> entidad)
     * @param onProgress callback (procesados, total) de las imágenes
     * @return lista de hashes nuevos o recalculados (para persistir en Room)
     */
    suspend fun computeHashes(
        items: List<MediaItem>,
        cached: Map<Long, MediaHashEntity>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        onBatch: suspend (List<MediaHashEntity>) -> Unit = {},
    ): List<MediaHashEntity> = withContext(Dispatchers.IO) {
        val images = items.filter { !it.isVideo }
        val toCompute = images.filter { item ->
            val c = cached[item.id]
            c == null || c.sizeBytes != item.sizeBytes || c.dateTaken != item.dateTaken
        }

        val total = images.size
        var done = total - toCompute.size
        onProgress(done, total)

        if (toCompute.isEmpty()) return@withContext emptyList()

        val mutex = Mutex()
        val semaphore = Semaphore(4)
        val batch = ArrayList<MediaHashEntity>(128)

        coroutineScope {
            toCompute.map { item ->
                async {
                    semaphore.withPermit {
                        val key = imageKey(item)
                        val record = if (key != null) {
                            MediaHashEntity(item.id, item.sizeBytes, item.dateTaken, key.first, key.second)
                        } else {
                            // marca como procesada para no reintentar indefinidamente
                            MediaHashEntity(item.id, item.sizeBytes, item.dateTaken, 0L, -1)
                        }
                        var flush: List<MediaHashEntity>? = null
                        mutex.withLock {
                            batch.add(record)
                            if (batch.size >= 128) {
                                flush = batch.toList()
                                batch.clear()
                            }
                            done++
                            onProgress(done, total)
                        }
                        flush?.let { onBatch(it) }
                    }
                }
            }.awaitAll()
        }

        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
        }
        emptyList() // ya persistido por lotes mediante onBatch
    }

    private suspend fun imageKey(item: MediaItem): Pair<Long, Int>? {
        val bitmap = repo.loadThumbnail(item, Size(16, 16)) ?: return null
        return try {
            hashOf(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    /** dHash de 64 bits + color medio cuantificado a 6 bits (desempate). */
    private fun hashOf(source: Bitmap): Pair<Long, Int> {
        val scaled = Bitmap.createScaledBitmap(source, 9, 8, true)
        try {
            var hash = 0L
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            for (y in 0 until 8) {
                for (x in 0 until 9) {
                    val p = scaled.getPixel(x, y)
                    sumR += (p shr 16) and 0xFF
                    sumG += (p shr 8) and 0xFF
                    sumB += p and 0xFF
                    if (x < 8) {
                        val left = gray(p)
                        val right = gray(scaled.getPixel(x + 1, y))
                        hash = hash shl 1
                        if (left < right) hash = hash or 1L
                    }
                }
            }
            val count = 9 * 8
            val r = (sumR / count / 64).toInt()
            val g = (sumG / count / 64).toInt()
            val b = (sumB / count / 64).toInt()
            val colorBits = (r shl 4) or (g shl 2) or b
            return hash to colorBits
        } finally {
            if (scaled !== source) scaled.recycle()
        }
    }

    private fun gray(pixel: Int): Int {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }
}
