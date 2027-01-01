package com.snapcull.app.data.model

import java.util.Calendar

enum class FilterType { ALL, PHOTOS, VIDEOS }

val SIZE_10_MB = 10L * 1024 * 1024
val SIZE_50_MB = 50L * 1024 * 1024

val SHORT_MONTHS = arrayOf(
    "ene", "feb", "mar", "abr", "may", "jun",
    "jul", "ago", "sep", "oct", "nov", "dic",
)

fun folderKeyOf(item: MediaItem): String =
    item.relativePath.trimEnd('/').ifBlank { "(raíz)" }

/** Opción de país para el diálogo del filtro (con nº de fotos del mazo). */
data class CountryOption(val code: String, val name: String, val count: Int)

data class MediaFilter(
    val type: FilterType = FilterType.ALL,
    val minSizeBytes: Long = 0L,
    val maxSizeBytes: Long? = null,
    val year: Int? = null,
    val month: Int? = null,
    val query: String = "",
    val folder: String? = null,
    val countryCode: String? = null,
    val countryName: String? = null,
) {
    /** Tamaño personalizado activo (no es ninguno de los chips rápidos). */
    val isCustomSize: Boolean
        get() = maxSizeBytes != null || minSizeBytes !in listOf(0L, SIZE_10_MB, SIZE_50_MB)

    val isActive: Boolean
        get() = type != FilterType.ALL || minSizeBytes > 0L || maxSizeBytes != null ||
            year != null || month != null || query.isNotBlank() || folder != null ||
            countryCode != null

    /** Número de criterios de filtro activos (para el badge del icono). */
    val activeCount: Int
        get() = (if (type != FilterType.ALL) 1 else 0) +
            (if (minSizeBytes > 0L || maxSizeBytes != null) 1 else 0) +
            (if (year != null) 1 else 0) +
            (if (month != null) 1 else 0) +
            (if (query.isNotBlank()) 1 else 0) +
            (if (folder != null) 1 else 0) +
            (if (countryCode != null) 1 else 0)

    /** Resumen legible de los filtros activos (p. ej. "Fotos · > 10 MB · 2025 · mar"). */
    fun summary(): String {
        val parts = mutableListOf<String>()
        when (type) {
            FilterType.PHOTOS -> parts.add("Fotos")
            FilterType.VIDEOS -> parts.add("Vídeos")
            FilterType.ALL -> {}
        }
        val mb = 1024L * 1024L
        when {
            minSizeBytes > 0L && maxSizeBytes != null ->
                parts.add("${minSizeBytes / mb}–${maxSizeBytes!! / mb} MB")
            minSizeBytes > 0L -> parts.add("> ${minSizeBytes / mb} MB")
            maxSizeBytes != null -> parts.add("< ${maxSizeBytes / mb} MB")
        }
        year?.let { parts.add(it.toString()) }
        month?.let { parts.add(SHORT_MONTHS.getOrElse(it) { "" }) }
        if (query.isNotBlank()) parts.add("\"${query.trim()}\"")
        folder?.let { parts.add(it.substringAfterLast('/')) }
        countryName?.let { parts.add(it) }
        return parts.joinToString(" · ")
    }

    fun matches(item: MediaItem, itemCountryCode: String? = null): Boolean {
        val typeOk = when (type) {
            FilterType.ALL -> true
            FilterType.PHOTOS -> !item.isVideo
            FilterType.VIDEOS -> item.isVideo
        }
        if (!typeOk || item.sizeBytes < minSizeBytes) return false
        if (maxSizeBytes != null && item.sizeBytes > maxSizeBytes) return false
        if (query.isNotBlank() && !item.fileName.contains(query.trim(), ignoreCase = true)) return false
        if (folder != null && folderKeyOf(item) != folder) return false
        if (countryCode != null && itemCountryCode != countryCode) return false
        if (year == null && month == null) return true
        if (item.dateTaken <= 0) return false
        val c = Calendar.getInstance().apply { timeInMillis = item.dateTaken }
        if (year != null && c.get(Calendar.YEAR) != year) return false
        if (month != null && c.get(Calendar.MONTH) != month) return false
        return true
    }
}
