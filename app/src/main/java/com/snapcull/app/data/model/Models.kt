package com.snapcull.app.data.model

import android.net.Uri

/** Estado de decisión de un elemento multimedia en la sesión. */
enum class MediaStatus { PENDING, KEEP, TRASH_QUEUED, DELETED }

/** Tipo de mazo de revisión. */
enum class DeckType {
    ALL, DATE, MONTH, SCREENSHOTS, HEAVY_VIDEOS, ON_THIS_DAY, WHATSAPP, DUPLICATES,
    TYPE, GIF, STICKERS, MEMES, DOWNLOADS, BLURRY, KEPT, FOLDERS, FOLDER,
    PORTRAITS, GROUPS,
}

/** Meses de un año (para el desglose de "Por fecha"). */
data class YearMonths(
    val year: Int,
    val months: List<Deck>,
)

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val mimeType: String,
    val sizeBytes: Long,
    val dateTaken: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val relativePath: String = "",
    val fileName: String = "",
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/", ignoreCase = true)
}

data class Deck(
    val id: String,
    val title: String,
    val subtitle: String,
    val type: DeckType,
    val count: Int,
    val totalBytes: Long,
    /** Elementos ya decididos (KEEP / TRASH_QUEUED / DELETED) en este mazo. */
    val reviewed: Int = 0,
)

/** Grupo de duplicados: la original (más antigua) y sus copias. */
data class DuplicateGroup(
    val original: MediaItem,
    val duplicates: List<MediaItem>,
) {
    val duplicateCount: Int get() = duplicates.size
}
