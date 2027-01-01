package com.snapcull.app.data.model

import android.content.res.Resources
import com.snapcull.app.R
import java.text.DateFormatSymbols
import java.util.Calendar

enum class FilterType { ALL, PHOTOS, VIDEOS }

val SIZE_10_MB = 10L * 1024 * 1024
val SIZE_50_MB = 50L * 1024 * 1024

/** Clave interna para la carpeta raíz (se guarda en filtros por defecto). */
const val ROOT_FOLDER_KEY = "(raíz)"

fun folderKeyOf(item: MediaItem): String =
    item.relativePath.trimEnd('/').ifBlank { ROOT_FOLDER_KEY }

data class MediaFilter(
    val type: FilterType = FilterType.ALL,
    val minSizeBytes: Long = 0L,
    val maxSizeBytes: Long? = null,
    val year: Int? = null,
    val month: Int? = null,
    val query: String = "",
    val folder: String? = null,
) {
    /** Tamaño personalizado activo (no es ninguno de los chips rápidos). */
    val isCustomSize: Boolean
        get() = maxSizeBytes != null || minSizeBytes !in listOf(0L, SIZE_10_MB, SIZE_50_MB)

    val isActive: Boolean
        get() = type != FilterType.ALL || minSizeBytes > 0L || maxSizeBytes != null ||
            year != null || month != null || query.isNotBlank() || folder != null

    /** Número de criterios de filtro activos (para el badge del icono). */
    val activeCount: Int
        get() = (if (type != FilterType.ALL) 1 else 0) +
            (if (minSizeBytes > 0L || maxSizeBytes != null) 1 else 0) +
            (if (year != null) 1 else 0) +
            (if (month != null) 1 else 0) +
            (if (query.isNotBlank()) 1 else 0) +
            (if (folder != null) 1 else 0)

    /** Resumen legible de los filtros activos, localizado. */
    fun summary(res: Resources): String {
        val parts = mutableListOf<String>()
        when (type) {
            FilterType.PHOTOS -> parts.add(res.getString(R.string.photos))
            FilterType.VIDEOS -> parts.add(res.getString(R.string.videos))
            FilterType.ALL -> {}
        }
        val mb = 1024L * 1024L
        when {
            minSizeBytes > 0L && maxSizeBytes != null ->
                parts.add(res.getString(R.string.size_range, (minSizeBytes / mb).toInt(), (maxSizeBytes!! / mb).toInt()))
            minSizeBytes > 0L -> parts.add(res.getString(R.string.size_min, (minSizeBytes / mb).toInt()))
            maxSizeBytes != null -> parts.add(res.getString(R.string.size_max, (maxSizeBytes / mb).toInt()))
        }
        year?.let { parts.add(it.toString()) }
        month?.let {
            val months = DateFormatSymbols.getInstance(res.configuration.locales[0]).shortMonths
            parts.add(months.getOrElse(it) { "" })
        }
        if (query.isNotBlank()) parts.add(res.getString(R.string.query_quoted, query.trim()))
        folder?.let {
            parts.add(if (it == ROOT_FOLDER_KEY) res.getString(R.string.root_folder) else it.substringAfterLast('/'))
        }
        return parts.joinToString(" · ")
    }

    fun matches(item: MediaItem): Boolean {
        val typeOk = when (type) {
            FilterType.ALL -> true
            FilterType.PHOTOS -> !item.isVideo
            FilterType.VIDEOS -> item.isVideo
        }
        if (!typeOk || item.sizeBytes < minSizeBytes) return false
        if (maxSizeBytes != null && item.sizeBytes > maxSizeBytes) return false
        if (query.isNotBlank() && !item.fileName.contains(query.trim(), ignoreCase = true)) return false
        if (folder != null && folderKeyOf(item) != folder) return false
        if (year == null && month == null) return true
        if (item.dateTaken <= 0) return false
        val c = Calendar.getInstance().apply { timeInMillis = item.dateTaken }
        if (year != null && c.get(Calendar.YEAR) != year) return false
        if (month != null && c.get(Calendar.MONTH) != month) return false
        return true
    }
}
