package com.snapcull.app.domain

import com.snapcull.app.data.MediaStoreRepository
import com.snapcull.app.data.model.DeckType
import com.snapcull.app.data.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Clasifica los medios en categorías "por tipo" usando metadatos y cabeceras:
 *  - GIF / WebP animado / APNG  -> Animaciones
 *  - carpeta de stickers / WebP pequeño -> Stickers
 *  - carpeta Screenshot / Capturas -> Capturas
 *  - Download / Telegram -> Descargas
 *  - "Probables memes": por nombre/carpeta o por heurística (imagen pequeña en
 *    carpeta de mensajería/descargas, no cámara).
 */
class TypeClassifier(private val repo: MediaStoreRepository) {

    suspend fun categoriesFor(items: List<MediaItem>): Map<DeckType, List<MediaItem>> =
        withContext(Dispatchers.IO) {
            val result = LinkedHashMap<DeckType, MutableList<MediaItem>>()
            fun add(type: DeckType, item: MediaItem) {
                result.getOrPut(type) { mutableListOf() }.add(item)
            }

            for (item in items) {
                val path = item.relativePath.lowercase()
                val name = item.fileName.lowercase()

                if (isScreenshot(path)) add(DeckType.SCREENSHOTS, item)
                if (isSticker(item, path)) add(DeckType.STICKERS, item)
                if (isDownload(path)) add(DeckType.DOWNLOADS, item)
                if (isAnimated(item, path)) add(DeckType.GIF, item)
                if (isMeme(item, path, name)) add(DeckType.MEMES, item)
            }
            result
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

    private suspend fun isAnimated(item: MediaItem, path: String): Boolean {
        if (item.isVideo) return false
        val mime = item.mimeType.lowercase()
        if (mime == "image/gif" || mime == "image/apng") return true
        val sniff = when {
            mime == "image/webp" -> true
            mime == "image/png" && !isScreenshot(path) && item.sizeBytes <= 2_000_000L -> true
            else -> false
        }
        if (!sniff) return false
        val header = repo.readHeader(item, 128) ?: return false
        val ascii = String(header, Charsets.ISO_8859_1)
        return when (mime) {
            "image/webp" -> ascii.contains("ANIM") || ascii.contains("ANMF")
            "image/png" -> ascii.contains("acTL")
            else -> false
        }
    }

    private fun isMeme(item: MediaItem, path: String, name: String): Boolean {
        if (item.isVideo) return false
        if (path.contains("meme") || path.contains("9gag") || path.contains("reddit") ||
            name.contains("meme") || name.contains("funny")
        ) return true
        // Heurística: imagen pequeña en carpeta de mensajería/descargas, fuera de cámara
        if (isScreenshot(path) || isSticker(item, path)) return false
        if (path.contains("dcim/camera")) return false
        val inMessaging =
            path.contains("whatsapp") || path.contains("telegram") || path.contains("download")
        return inMessaging && maxSide(item) in 1..1080
    }

    private fun maxSide(item: MediaItem): Int = maxOf(item.width, item.height)
}
