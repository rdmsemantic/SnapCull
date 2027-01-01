package com.snapcull.app.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.snapcull.app.data.model.FilterType
import com.snapcull.app.data.model.MediaFilter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.util.Calendar

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Paleta de color de la app (independiente del modo claro/oscuro). */
enum class AppPalette(val label: String) {
    VERDE("Verde"), MORADO("Morado"), NARANJA("Naranja"), AZUL("Azul"),
}

/** Idioma de la app. SYSTEM usa el idioma del dispositivo. */
enum class AppLanguage(val tag: String) {
    SYSTEM(""), SPANISH("es"), ENGLISH("en"), FRENCH("fr"), BASQUE("eu"), GERMAN("de"),
}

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

    private val _appPalette = MutableStateFlow(
        runCatching { AppPalette.valueOf(prefs.getString(KEY_PALETTE, AppPalette.VERDE.name)!!) }
            .getOrDefault(AppPalette.VERDE)
    )
    val appPalette: StateFlow<AppPalette> = _appPalette

    fun setAppPalette(palette: AppPalette) {
        _appPalette.value = palette
        prefs.edit().putString(KEY_PALETTE, palette.name).apply()
    }

    private val _appLanguage = MutableStateFlow(
        runCatching { AppLanguage.valueOf(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.name)!!) }
            .getOrDefault(AppLanguage.SYSTEM)
    )
    val appLanguage: StateFlow<AppLanguage> = _appLanguage

    fun setAppLanguage(language: AppLanguage) {
        _appLanguage.value = language
        prefs.edit().putString(KEY_LANGUAGE, language.name).apply()
        applyAppLanguage()
    }

    /** Aplica el idioma guardado a toda la app (AppCompat recrea la actividad si cambia). */
    fun applyAppLanguage() {
        val tag = _appLanguage.value.tag
        val locales = if (tag.isBlank()) LocaleListCompat.getEmptyLocaleList()
        else LocaleListCompat.forLanguageTags(tag)
        if (AppCompatDelegate.getApplicationLocales() != locales) {
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }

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

    /** Aplicar también las carpetas excluidas a la lista de mazos y a la revisión. */
    private val _excludeFoldersFromDecks = MutableStateFlow(
        prefs.getBoolean(KEY_EXCLUDE_FROM_DECKS, false)
    )
    val excludeFoldersFromDecks: StateFlow<Boolean> = _excludeFoldersFromDecks

    fun setExcludeFoldersFromDecks(value: Boolean) {
        _excludeFoldersFromDecks.value = value
        prefs.edit().putBoolean(KEY_EXCLUDE_FROM_DECKS, value).apply()
    }

    /** Filtro por defecto aplicado al abrir un mazo (null = sin filtro). */
    private val _defaultFilter = MutableStateFlow(readDefaultFilter())
    val defaultFilter: StateFlow<MediaFilter?> = _defaultFilter

    fun setDefaultFilter(filter: MediaFilter?) {
        _defaultFilter.value = filter
        if (filter == null) {
            prefs.edit().remove(KEY_DEFAULT_FILTER).apply()
        } else {
            val o = JSONObject()
            o.put("type", filter.type.name)
            o.put("min", filter.minSizeBytes)
            filter.maxSizeBytes?.let { o.put("max", it) }
            filter.year?.let { o.put("year", it) }
            filter.month?.let { o.put("month", it) }
            o.put("query", filter.query)
            filter.folder?.let { o.put("folder", it) }
            prefs.edit().putString(KEY_DEFAULT_FILTER, o.toString()).apply()
        }
    }

    private fun readDefaultFilter(): MediaFilter? {
        val s = prefs.getString(KEY_DEFAULT_FILTER, null) ?: return null
        return runCatching {
            val o = JSONObject(s)
            MediaFilter(
                type = FilterType.valueOf(o.optString("type", FilterType.ALL.name)),
                minSizeBytes = o.optLong("min", 0L),
                maxSizeBytes = if (o.has("max")) o.getLong("max") else null,
                year = if (o.has("year")) o.getInt("year") else null,
                month = if (o.has("month")) o.getInt("month") else null,
                query = o.optString("query", ""),
                folder = if (o.has("folder")) o.getString("folder") else null,
            )
        }.getOrNull()
    }

    /** Reproducir vídeos en bucle al terminar. */
    private val _loopVideos = MutableStateFlow(prefs.getBoolean(KEY_LOOP_VIDEOS, true))
    val loopVideos: StateFlow<Boolean> = _loopVideos

    fun setLoopVideos(value: Boolean) {
        _loopVideos.value = value
        prefs.edit().putBoolean(KEY_LOOP_VIDEOS, value).apply()
    }

    /** En Estadísticas, mostrar la semana natural empezando en lunes. */
    private val _weekStartsOnMonday = MutableStateFlow(
        prefs.getBoolean(KEY_WEEK_MONDAY, Calendar.getInstance().firstDayOfWeek == Calendar.MONDAY)
    )
    val weekStartsOnMonday: StateFlow<Boolean> = _weekStartsOnMonday

    fun setWeekStartsOnMonday(value: Boolean) {
        _weekStartsOnMonday.value = value
        prefs.edit().putBoolean(KEY_WEEK_MONDAY, value).apply()
    }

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
        private const val KEY_EXCLUDE_FROM_DECKS = "exclude_folders_from_decks"
        private const val KEY_DEFAULT_FILTER = "default_filter"
        private const val KEY_WEEK_MONDAY = "week_starts_monday"
        private const val KEY_PALETTE = "theme_palette"
        private const val KEY_LANGUAGE = "app_language"
        private const val KEY_LOOP_VIDEOS = "loop_videos"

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
