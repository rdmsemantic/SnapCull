package com.snapcull.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Sensibilidad de detección de fotos borrosas: a mayor umbral, más fotos se marcan. */
enum class BlurSensitivity(val threshold: Float) {
    LOW(30f),
    MEDIUM(60f),
    HIGH(110f),
}

/** Modo de detección de duplicados de fotos. */
enum class DuplicateMode { EXACT, SIMILAR }

/** Orden de la lista de revisión. */
enum class SortOrder { NEWEST, OLDEST, LARGEST, SMALLEST, RANDOM }

/**
 * Ajustes de usuario persistidos en SharedPreferences.
 */
class SettingsRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("snapcull_settings", Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(
        runCatching { ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)!!) }
            .getOrDefault(ThemeMode.SYSTEM)
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode

    private val _swipeThreshold = MutableStateFlow(
        prefs.getFloat(KEY_SWIPE_THRESHOLD, THRESHOLD_MEDIUM)
    )
    val swipeThreshold: StateFlow<Float> = _swipeThreshold

    private val _blurSensitivity = MutableStateFlow(
        runCatching { BlurSensitivity.valueOf(prefs.getString(KEY_BLUR, BlurSensitivity.MEDIUM.name)!!) }
            .getOrDefault(BlurSensitivity.MEDIUM)
    )
    val blurSensitivity: StateFlow<BlurSensitivity> = _blurSensitivity

    /** Fotos visibles por pantalla en la revisión: 1 (swipe) · 2 · 4 · 6 (rejilla). */
    private val _photosPerPage = MutableStateFlow(
        normalizePhotosPerPage(prefs.getInt(KEY_PHOTOS_PER_PAGE, 1))
    )
    val photosPerPage: StateFlow<Int> = _photosPerPage

    private val _duplicateMode = MutableStateFlow(
        runCatching { DuplicateMode.valueOf(prefs.getString(KEY_DUP_MODE, DuplicateMode.EXACT.name)!!) }
            .getOrDefault(DuplicateMode.EXACT)
    )
    val duplicateMode: StateFlow<DuplicateMode> = _duplicateMode

    fun setDuplicateMode(mode: DuplicateMode) {
        _duplicateMode.value = mode
        prefs.edit().putString(KEY_DUP_MODE, mode.name).apply()
    }

    /**
     * Carpetas excluidas de los análisis (duplicados y borrosas).
     * Se guardan normalizadas: ruta relativa sin '/' final.
     */
    private val _excludedFolders = MutableStateFlow(
        (prefs.getString(KEY_EXCLUDED_FOLDERS, "") ?: "")
            .split('\n')
            .map { it.trimEnd('/') }
            .filter { it.isNotBlank() }
            .toSet()
    )
    val excludedFolders: StateFlow<Set<String>> = _excludedFolders

    fun setExcludedFolders(folders: Set<String>) {
        val norm = folders.map { it.trimEnd('/') }.filter { it.isNotBlank() }.toSet()
        _excludedFolders.value = norm
        prefs.edit().putString(KEY_EXCLUDED_FOLDERS, norm.joinToString("\n")).apply()
    }

    /** ¿La carpeta (relativePath) está excluida de los análisis? */
    fun isExcluded(relativePath: String): Boolean =
        relativePath.trimEnd('/') in _excludedFolders.value

    private val _sortOrder = MutableStateFlow(
        runCatching { SortOrder.valueOf(prefs.getString(KEY_SORT_ORDER, SortOrder.NEWEST.name)!!) }
            .getOrDefault(SortOrder.NEWEST)
    )
    val sortOrder: StateFlow<SortOrder> = _sortOrder

    fun setSortOrder(order: SortOrder) {
        _sortOrder.value = order
        prefs.edit().putString(KEY_SORT_ORDER, order.name).apply()
    }

    /** Pausar la reproducción de vídeo al pasar la app a segundo plano. */
    private val _pauseVideoInBackground = MutableStateFlow(
        prefs.getBoolean(KEY_PAUSE_VIDEO_BG, true)
    )
    val pauseVideoInBackground: StateFlow<Boolean> = _pauseVideoInBackground

    fun setPauseVideoInBackground(value: Boolean) {
        _pauseVideoInBackground.value = value
        prefs.edit().putBoolean(KEY_PAUSE_VIDEO_BG, value).apply()
    }

    fun setPhotosPerPage(value: Int) {
        val v = normalizePhotosPerPage(value)
        _photosPerPage.value = v
        prefs.edit().putInt(KEY_PHOTOS_PER_PAGE, v).apply()
    }

    fun setBlurSensitivity(value: BlurSensitivity) {
        _blurSensitivity.value = value
        prefs.edit().putString(KEY_BLUR, value.name).apply()
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString(KEY_THEME, mode.name).apply()
    }

    fun setSwipeThreshold(value: Float) {
        _swipeThreshold.value = value
        prefs.edit().putFloat(KEY_SWIPE_THRESHOLD, value).apply()
    }

    companion object {
        // Umbral de swipe como fracción del ancho de la tarjeta
        const val THRESHOLD_LOW = 0.35f   // Baja sensibilidad (más recorrido)
        const val THRESHOLD_MEDIUM = 0.28f
        const val THRESHOLD_HIGH = 0.20f  // Alta sensibilidad (menos recorrido)

        private const val KEY_THEME = "theme_mode"
        private const val KEY_SWIPE_THRESHOLD = "swipe_threshold"
        private const val KEY_BLUR = "blur_sensitivity"
        private const val KEY_PHOTOS_PER_PAGE = "photos_per_page"
        private const val KEY_DUP_MODE = "duplicate_mode"
        private const val KEY_EXCLUDED_FOLDERS = "excluded_folders"
        private const val KEY_SORT_ORDER = "sort_order"
        private const val KEY_PAUSE_VIDEO_BG = "pause_video_bg"

        /** Opciones válidas de fotos por pantalla (1 = modo deslizar). */
        val PHOTOS_PER_PAGE_OPTIONS = listOf(1, 2, 4, 6)

        /** Normaliza valores antiguos (p. ej. 3 -> 4) o inválidos (-> 1). */
        fun normalizePhotosPerPage(value: Int): Int = when {
            value in PHOTOS_PER_PAGE_OPTIONS -> value
            value == 3 -> 4
            else -> 1
        }
    }
}
