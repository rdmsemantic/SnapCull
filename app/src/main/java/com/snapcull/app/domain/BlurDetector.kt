package com.snapcull.app.domain

import android.graphics.Bitmap
import android.util.Size
import com.snapcull.app.data.MediaStoreRepository
import com.snapcull.app.data.db.MediaBlurEntity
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
 * Estima la nitidez de una imagen con la varianza del laplaciano sobre una
 * miniatura de 128×128 en escala de grises. Score bajo = posiblemente borrosa.
 */
class BlurDetector(private val repo: MediaStoreRepository) {

    /**
     * Calcula los scores de las imágenes nuevas o modificadas.
     * Un score < 0 indica que no se pudo calcular.
     */
    suspend fun computeScores(
        items: List<MediaItem>,
        cached: Map<Long, MediaBlurEntity>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        onBatch: suspend (List<MediaBlurEntity>) -> Unit = {},
    ): List<MediaBlurEntity> = withContext(Dispatchers.IO) {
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
        val batch = ArrayList<MediaBlurEntity>(128)

        coroutineScope {
            toCompute.map { item ->
                async {
                    semaphore.withPermit {
                        val score = scoreOf(item)
                        val record = MediaBlurEntity(
                            mediaId = item.id,
                            sizeBytes = item.sizeBytes,
                            dateTaken = item.dateTaken,
                            score = score ?: -1f,
                        )
                        var flush: List<MediaBlurEntity>? = null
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

    private suspend fun scoreOf(item: MediaItem): Float? {
        if (maxOf(item.width, item.height) < 200) return null
        val bmp = repo.loadThumbnail(item, Size(256, 256)) ?: return null
        return try {
            laplacianVariance(bmp)
        } finally {
            bmp.recycle()
        }
    }

    private fun laplacianVariance(source: Bitmap): Float {
        val w = 128
        val h = 128
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        try {
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            val gray = FloatArray(w * h)
            for (i in pixels.indices) {
                val p = pixels[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                gray[i] = r * 0.299f + g * 0.587f + b * 0.114f
            }
            var sum = 0.0
            var sumSq = 0.0
            var n = 0
            for (y in 1 until h - 1) {
                for (x in 1 until w - 1) {
                    val i = y * w + x
                    val lap = 4f * gray[i] - gray[i - 1] - gray[i + 1] - gray[i - w] - gray[i + w]
                    sum += lap
                    sumSq += lap.toDouble() * lap
                    n++
                }
            }
            if (n == 0) return 0f
            val mean = sum / n
            val variance = sumSq / n - mean * mean
            return variance.toFloat().coerceAtLeast(0f)
        } finally {
            if (scaled !== source) scaled.recycle()
        }
    }
}
