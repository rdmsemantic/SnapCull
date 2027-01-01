package com.snapcull.app.domain

import com.snapcull.app.data.MediaStoreRepository
import com.snapcull.app.data.db.MediaTypeEntity
import com.snapcull.app.data.model.DeckType
import com.snapcull.app.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Máscara de bits de las categorías de "Por tipo" (cacheada en media_type.flags). */
object TypeFlags {
    const val SCREENSHOTS = 1
    const val STICKERS = 2
    const val DOWNLOADS = 4
    const val GIF = 8
    const val MEMES = 16
}

/**
 * Clasifica los medios en categorías "por tipo". Las reglas de metadatos
 * (ruta, MIME, tamaño) no hacen E/S; solo la detección de animación en
 * WebP/PNG pequeños requiere leer la cabecera del archivo, y se hace una única
 * vez durante el escaneo en segundo plano (media_type).
 */
class TypeClassifier(private val repo: MediaStoreRepository) {

    /** Reglas rápidas sin E/S (no detecta animación en WebP/PNG). */
    fun metadataFlags(item: MediaItem): Int {
        val path = item.relativePath.lowercase()
        val name = item.fileName.lowercase()
        var flags = 0
        if (isScreenshot(path)) flags = flags or TypeFlags.SCREENSHOTS
        if (isSticker(item, path)) flags = flags or TypeFlags.STICKERS
        if (isDownload(path)) flags = flags or TypeFlags.DOWNLOADS
        val mime = item.mimeType.lowercase()
        if (!item.isVideo && (mime == "image/gif" || mime == "image/apng")) {
            flags = flags or TypeFlags.GIF
        }
        if (isMeme(item, path, name)) flags = flags or TypeFlags.MEMES
        return flags
    }

    /** ¿Necesita leer la cabecera para saber si es WebP/PNG animado? */
    private fun needsAnimationSniff(item: MediaItem): Boolean {
        if (item.isVideo) return false
        val mime = item.mimeType.lowercase()
        val path = item.relativePath.lowercase()
        return when {
            mime == "image/webp" -> true
            mime == "image/png" && !isScreenshot(path) && item.sizeBytes <= 2_000_000L -> true
            else -> false
        }
    }

    /** Clasificación completa (metadatos + sonda de cabecera si hace falta). Para el worker. */
    suspend fun computeFlags(item: MediaItem): Int = withContext(Dispatchers.IO) {
        var flags = metadataFlags(item)
        if (needsAnimationSniff(item)) {
            val mime = item.mimeType.lowercase()
            val header = repo.readHeader(item, 128)
            if (header != null) {
                val ascii = String(header, Charsets.ISO_8859_1)
                val animated = when (mime) {
                    "image/webp" -> ascii.contains("ANIM") || ascii.contains("ANMF")
                    "image/png" -> ascii.contains("acTL")
                    else -> false
                }
                if (animated) flags = flags or TypeFlags.GIF
            }
        }
        flags
    }

    /** Flags efectivos para la vista de mazos: caché si es válida; si no, metadatos sin E/S. */
    fun effectiveFlags(item: MediaItem, cache: Map<Long, MediaTypeEntity>?): Int {
        val c = cache?.get(item.id)
        if (c != null && c.sizeBytes == item.sizeBytes && c.dateTaken == item.dateTaken) {
            return c.flags
        }
        return metadataFlags(item)
    }

    fun flagFor(type: DeckType): Int? = when (type) {
        DeckType.SCREENSHOTS -> TypeFlags.SCREENSHOTS
        DeckType.STICKERS -> TypeFlags.STICKERS
        DeckType.DOWNLOADS -> TypeFlags.DOWNLOADS
        DeckType.GIF -> TypeFlags.GIF
        DeckType.MEMES -> TypeFlags.MEMES
        else -> null
    }

    private fun isScreenshot(path: String): Boolean =
        path.contains("screenshot") || path.contains("capturas")

    private fun isSticker(item: MediaItem, path: String): Boolean {
        if (path.contains("sticker")) return true
        val isWebp = item.mimeType.equals("image/webp", ignoreCase = true)
        return isWebp && !item.isVideo && maxSide(item) in 1..512
    }

    private fun isDownload(path: String): Boolean =
        path.contains("download") || path.contains("telegram")

    private fun isMeme(item: MediaItem, path: String, name: String): Boolean {
        if (item.isVideo) return false
        if (path.contains("meme") || path.contains("9gag") || path.contains("reddit") ||
            name.contains("meme") || name.contains("funny")
        ) return true
        if (isScreenshot(path) || isSticker(item, path)) return false
        if (path.contains("dcim/camera")) return false
        val inMessaging =
            path.contains("whatsapp") || path.contains("telegram") || path.contains("download")
        return inMessaging && maxSide(item) in 1..1080
    }

    private fun maxSide(item: MediaItem): Int = maxOf(item.width, item.height)
}
