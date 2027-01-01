package com.snapcull.app.domain

import android.content.Context
import android.util.Size
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.snapcull.app.data.MediaStoreRepository
import com.snapcull.app.data.db.MediaFaceEntity
import com.snapcull.app.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Cuenta las caras visibles en cada foto usando ML Kit Face Detection en modo
 * *bundled* (modelo incluido en la app, funciona sin conexión a internet).
 * - 1 cara -> Retratos
 * - 2 o más caras -> Fotos en grupo
 */
class FaceDetector(
    private val repo: MediaStoreRepository,
    context: Context,
) {
    private val appContext = context.applicationContext

    suspend fun computeFaces(
        items: List<MediaItem>,
        cached: Map<Long, MediaFaceEntity>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        onBatch: suspend (List<MediaFaceEntity>) -> Unit = {},
    ): List<MediaFaceEntity> = withContext(Dispatchers.IO) {
        val images = items.filter { !it.isVideo }
        val toCompute = images.filter { item ->
            val c = cached[item.id]
            c == null || c.sizeBytes != item.sizeBytes || c.dateTaken != item.dateTaken
        }
        val total = images.size
        var done = total - toCompute.size
        onProgress(done, total)
        if (toCompute.isEmpty()) return@withContext emptyList()

        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.08f)
            .build()
        val detector = FaceDetection.getClient(options)
        val batch = ArrayList<MediaFaceEntity>(64)
        try {
            for (item in toCompute) {
                val count = countFaces(detector, item)
                batch.add(
                    MediaFaceEntity(
                        mediaId = item.id,
                        sizeBytes = item.sizeBytes,
                        dateTaken = item.dateTaken,
                        faceCount = count,
                    )
                )
                if (batch.size >= 64) {
                    onBatch(batch.toList())
                    batch.clear()
                }
                done++
                onProgress(done, total)
            }
            if (batch.isNotEmpty()) {
                onBatch(batch.toList())
                batch.clear()
            }
        } finally {
            runCatching { detector.close() }
        }
        emptyList() // ya persistido por lotes mediante onBatch
    }

    private suspend fun countFaces(detector: FaceDetector, item: MediaItem): Int {
        if (maxOf(item.width, item.height) < 200) return -1
        val bmp = repo.loadThumbnail(item, Size(512, 512)) ?: return -1
        return try {
            if (bmp.width < 32 || bmp.height < 32) return -1
            val image = InputImage.fromBitmap(bmp, 0)
            // Tiempo máximo por imagen para que una foto problemática no bloquee el escaneo
            withTimeoutOrNull(12_000L) {
                suspendCancellableCoroutine { cont ->
                    detector.process(image)
                        .addOnSuccessListener { faces -> if (cont.isActive) cont.resume(faces.size) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(-1) }
                }
            } ?: -1
        } catch (_: Throwable) {
            -1
        } finally {
            bmp.recycle()
        }
    }
}
