package com.snapcull.app.ui.settings

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.snapcull.app.SnapCullApplication
import androidx.annotation.StringRes
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.snapcull.app.R
import com.snapcull.app.data.AppLanguage
import com.snapcull.app.data.AppPalette
import com.snapcull.app.data.model.ROOT_FOLDER_KEY
import com.snapcull.app.data.BlurSensitivity
import com.snapcull.app.data.db.StatsEntity
import com.snapcull.app.ui.theme.swatchColor
import com.snapcull.app.util.formatBytes
import com.snapcull.app.data.SettingsRepository
import com.snapcull.app.data.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class FolderEntry(val path: String, val photos: Int)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = getApplication<SnapCullApplication>()
    private val dao = graph.database.mediaDao()
    private val settings = graph.settings
    private val mediaStore = graph.mediaStore

    private val _stateCount = MutableStateFlow(0)
    val stateCount: StateFlow<Int> = _stateCount
    private val _hashCount = MutableStateFlow(0)
    val hashCount: StateFlow<Int> = _hashCount
    private val _blurCount = MutableStateFlow(0)
    val blurCount: StateFlow<Int> = _blurCount
    private val _faceCount = MutableStateFlow(0)
    val faceCount: StateFlow<Int> = _faceCount
    private val _typeCount = MutableStateFlow(0)
    val typeCount: StateFlow<Int> = _typeCount
    private val _stats = MutableStateFlow<StatsEntity?>(null)
    val stats: StateFlow<StatsEntity?> = _stats

    private val _folders = MutableStateFlow<List<FolderEntry>>(emptyList())
    val folders: StateFlow<List<FolderEntry>> = _folders

    val themeMode: StateFlow<ThemeMode> = settings.themeMode
    val appPalette: StateFlow<AppPalette> = settings.appPalette
    val appLanguage: StateFlow<AppLanguage> = settings.appLanguage
    val swipeThreshold: StateFlow<Float> = settings.swipeThreshold
    val blurSensitivity: StateFlow<BlurSensitivity> = settings.blurSensitivity
    val photosPerPage: StateFlow<Int> = settings.photosPerPage
    val excludedFolders: StateFlow<Set<String>> = settings.excludedFolders
    val pauseVideoInBackground: StateFlow<Boolean> = settings.pauseVideoInBackground
    val loopVideos: StateFlow<Boolean> = settings.loopVideos
    val excludeFoldersFromDecks: StateFlow<Boolean> = settings.excludeFoldersFromDecks
    val weekStartsOnMonday: StateFlow<Boolean> = settings.weekStartsOnMonday

    init {
        refreshCounts()
        loadFolders()
    }

    private fun loadFolders() {
        viewModelScope.launch {
            val items = runCatching { mediaStore.allItems() }.getOrDefault(emptyList())
            _folders.value = items
                .filter { !it.isVideo }
                .groupBy { it.relativePath.trimEnd('/').ifBlank { ROOT_FOLDER_KEY } }
                .map { (path, list) -> FolderEntry(path, list.size) }
                .sortedByDescending { it.photos }
        }
    }

    fun toggleExcludedFolder(path: String) {
        val cur = settings.excludedFolders.value
        val next = if (path in cur) cur - path else cur + path
        settings.setExcludedFolders(next)
    }

    fun clearExcludedFolders() {
        settings.setExcludedFolders(emptySet())
    }

    private fun refreshCounts() {
        viewModelScope.launch {
            _stateCount.value = dao.countStates()
            _hashCount.value = dao.countHashes()
            _blurCount.value = dao.countBlur()
            _faceCount.value = runCatching { dao.countFaces() }.getOrDefault(0)
            _typeCount.value = runCatching { dao.countTypes() }.getOrDefault(0)
            _stats.value = runCatching { dao.stats() }.getOrNull()
        }
    }

    fun resetReview() {
        viewModelScope.launch {
            dao.clearStates()
            refreshCounts()
        }
    }

    fun resetDuplicates() {
        viewModelScope.launch {
            dao.clearHashes()
            refreshCounts()
        }
    }

    fun resetBlur() {
        viewModelScope.launch {
            dao.clearBlur()
            refreshCounts()
        }
    }

    fun resetFaces() {
        viewModelScope.launch {
            dao.clearFaces()
            refreshCounts()
        }
    }

    fun resetTypes() {
        viewModelScope.launch {
            dao.clearTypes()
            dao.clearCatalogCache()
            refreshCounts()
        }
    }

    fun resetStats() {
        viewModelScope.launch {
            dao.clearStats()
            dao.clearDaily()
            refreshCounts()
        }
    }

    fun resetAll() {
        viewModelScope.launch {
            dao.clearStates()
            dao.clearHashes()
            dao.clearBlur()
            dao.clearGeo()
            dao.clearFaces()
            dao.clearTypes()
            dao.clearCatalogCache()
            refreshCounts()
        }
    }

    fun setThemeMode(mode: ThemeMode) = settings.setThemeMode(mode)
    fun setAppPalette(palette: AppPalette) = settings.setAppPalette(palette)
    fun setAppLanguage(language: AppLanguage) = settings.setAppLanguage(language)
    fun setSwipeThreshold(value: Float) = settings.setSwipeThreshold(value)
    fun setBlurSensitivity(value: BlurSensitivity) = settings.setBlurSensitivity(value)
    fun setPhotosPerPage(value: Int) = settings.setPhotosPerPage(value)
    fun setPauseVideoInBackground(value: Boolean) = settings.setPauseVideoInBackground(value)
    fun setLoopVideos(value: Boolean) = settings.setLoopVideos(value)
    fun setExcludeFoldersFromDecks(value: Boolean) = settings.setExcludeFoldersFromDecks(value)
    fun setWeekStartsOnMonday(value: Boolean) = settings.setWeekStartsOnMonday(value)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenStats: () -> Unit) {
    val vm: SettingsViewModel = viewModel()
    val context = LocalContext.current

    val stateCount by vm.stateCount.collectAsState()
    val hashCount by vm.hashCount.collectAsState()
    val blurCount by vm.blurCount.collectAsState()
    val faceCount by vm.faceCount.collectAsState()
    val typeCount by vm.typeCount.collectAsState()
    val stats by vm.stats.collectAsState()
    val themeMode by vm.themeMode.collectAsState()
    val appPalette by vm.appPalette.collectAsState()
    val appLanguage by vm.appLanguage.collectAsState()
    val threshold by vm.swipeThreshold.collectAsState()
    val blurSensitivity by vm.blurSensitivity.collectAsState()
    val photosPerPage by vm.photosPerPage.collectAsState()
    val folders by vm.folders.collectAsState()
    val excludedFolders by vm.excludedFolders.collectAsState()
    val pauseVideoBg by vm.pauseVideoInBackground.collectAsState()
    val loopVideos by vm.loopVideos.collectAsState()
    val excludeFromDecks by vm.excludeFoldersFromDecks.collectAsState()
    val weekMonday by vm.weekStartsOnMonday.collectAsState()

    var confirm by remember { mutableStateOf<ResetConfirmation?>(null) }
    var showFoldersDialog by remember { mutableStateOf(false) }

    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "—"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            // ------------------------------------------------ Datos y progreso
            SectionTitle(stringResource(R.string.settings_data))
            Card(Modifier.fillMaxWidth()) {
                Column {
                    SettingRow(
                        title = stringResource(R.string.settings_stats_row),
                        subtitle = stringResource(R.string.settings_stats_row_sub),
                        onClick = onOpenStats,
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_reset_review),
                        subtitle = stringResource(R.string.settings_reset_review_sub, pluralStringResource(R.plurals.decisions_count, stateCount, stateCount)),
                        onClick = { confirm = ResetConfirmation.REVIEW },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_reset_duplicates),
                        subtitle = stringResource(R.string.settings_reset_duplicates_sub, pluralStringResource(R.plurals.analyzed_photos_count, hashCount, hashCount)),
                        onClick = { confirm = ResetConfirmation.DUPLICATES },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_reset_blur),
                        subtitle = stringResource(R.string.settings_reset_blur_sub, pluralStringResource(R.plurals.analyzed_photos_count, blurCount, blurCount)),
                        onClick = { confirm = ResetConfirmation.BLUR },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_reset_faces),
                        subtitle = stringResource(R.string.settings_reset_faces_sub, pluralStringResource(R.plurals.analyzed_photos_count, faceCount, faceCount)),
                        onClick = { confirm = ResetConfirmation.FACES },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_reset_types),
                        subtitle = stringResource(R.string.settings_reset_types_sub, pluralStringResource(R.plurals.analyzed_photos_count, typeCount, typeCount)),
                        onClick = { confirm = ResetConfirmation.TYPES },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_reset_stats),
                        subtitle = stringResource(R.string.settings_reset_stats_sub, formatBytes(stats?.freedBytes ?: 0L), pluralStringResource(R.plurals.deleted_files_count, stats?.deletedCount ?: 0, stats?.deletedCount ?: 0)),
                        onClick = { confirm = ResetConfirmation.STATS },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = stringResource(R.string.settings_reset_all),
                        subtitle = stringResource(R.string.settings_reset_all_sub), // incluye caras
                        onClick = { confirm = ResetConfirmation.ALL },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // ------------------------------------------------------ Apariencia
            SectionTitle(stringResource(R.string.settings_appearance))
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = themeMode == ThemeMode.SYSTEM,
                    onClick = { vm.setThemeMode(ThemeMode.SYSTEM) },
                    label = { Text(stringResource(R.string.theme_system)) },
                )
                FilterChip(
                    selected = themeMode == ThemeMode.LIGHT,
                    onClick = { vm.setThemeMode(ThemeMode.LIGHT) },
                    label = { Text(stringResource(R.string.theme_light)) },
                )
                FilterChip(
                    selected = themeMode == ThemeMode.DARK,
                    onClick = { vm.setThemeMode(ThemeMode.DARK) },
                    label = { Text(stringResource(R.string.theme_dark)) },
                )
            }

            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.settings_color), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (p in AppPalette.entries) {
                    val selected = appPalette == p
                    Column(
                        modifier = Modifier.clickable { vm.setAppPalette(p) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(p.swatchColor, CircleShape)
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            3.dp,
                                            MaterialTheme.colorScheme.onSurface,
                                            CircleShape,
                                        )
                                    } else {
                                        Modifier.border(
                                            1.dp,
                                            MaterialTheme.colorScheme.outline,
                                            CircleShape,
                                        )
                                    }
                                ),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(
                                when (p) {
                                    AppPalette.VERDE -> R.string.palette_green
                                    AppPalette.MORADO -> R.string.palette_purple
                                    AppPalette.NARANJA -> R.string.palette_orange
                                    AppPalette.AZUL -> R.string.palette_blue
                                }
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LanguageChip(AppLanguage.SYSTEM, appLanguage, R.string.lang_system, vm)
                    LanguageChip(AppLanguage.SPANISH, appLanguage, R.string.lang_spanish, vm)
                    LanguageChip(AppLanguage.ENGLISH, appLanguage, R.string.lang_english, vm)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LanguageChip(AppLanguage.FRENCH, appLanguage, R.string.lang_french, vm)
                    LanguageChip(AppLanguage.BASQUE, appLanguage, R.string.lang_basque, vm)
                    LanguageChip(AppLanguage.GERMAN, appLanguage, R.string.lang_german, vm)
                }
            }

            Spacer(Modifier.height(24.dp))

            // ----------------------------------------------------------- Swipe
            SectionTitle(stringResource(R.string.settings_swipe))
            Text(stringResource(R.string.settings_sensitivity), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = threshold == SettingsRepository.THRESHOLD_LOW,
                    onClick = { vm.setSwipeThreshold(SettingsRepository.THRESHOLD_LOW) },
                    label = { Text(stringResource(R.string.level_low)) },
                )
                FilterChip(
                    selected = threshold == SettingsRepository.THRESHOLD_MEDIUM,
                    onClick = { vm.setSwipeThreshold(SettingsRepository.THRESHOLD_MEDIUM) },
                    label = { Text(stringResource(R.string.level_medium)) },
                )
                FilterChip(
                    selected = threshold == SettingsRepository.THRESHOLD_HIGH,
                    onClick = { vm.setSwipeThreshold(SettingsRepository.THRESHOLD_HIGH) },
                    label = { Text(stringResource(R.string.level_high)) },
                )
            }

            Spacer(Modifier.height(24.dp))

            // ---------------------------------------------------- Reproducción
            SectionTitle(stringResource(R.string.settings_playback))
            Card(Modifier.fillMaxWidth()) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_pause_bg), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.settings_pause_bg_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = pauseVideoBg,
                            onCheckedChange = { vm.setPauseVideoInBackground(it) },
                        )
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_loop_videos), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.settings_loop_videos_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = loopVideos,
                            onCheckedChange = { vm.setLoopVideos(it) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // -------------------------------------------------------- Revisión
            SectionTitle(stringResource(R.string.settings_review))
            Text(stringResource(R.string.settings_photos_per_screen), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in SettingsRepository.PHOTOS_PER_PAGE_OPTIONS) {
                    FilterChip(
                        selected = photosPerPage == n,
                        onClick = { vm.setPhotosPerPage(n) },
                        label = { Text(if (n == 1) stringResource(R.string.settings_per_page_swipe) else "$n") },
                    )
                }
            }
            Text(
                when (photosPerPage) {
                    1 -> stringResource(R.string.settings_mode_card)
                    2 -> stringResource(R.string.settings_mode_two)
                    else -> stringResource(R.string.settings_mode_grid, photosPerPage)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )

            Spacer(Modifier.height(24.dp))

            // --------------------------------------------------------- Análisis
            SectionTitle(stringResource(R.string.settings_analysis))
            Text(stringResource(R.string.settings_blur_sensitivity), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = blurSensitivity == BlurSensitivity.LOW,
                    onClick = { vm.setBlurSensitivity(BlurSensitivity.LOW) },
                    label = { Text(stringResource(R.string.level_low)) },
                )
                FilterChip(
                    selected = blurSensitivity == BlurSensitivity.MEDIUM,
                    onClick = { vm.setBlurSensitivity(BlurSensitivity.MEDIUM) },
                    label = { Text(stringResource(R.string.level_medium)) },
                )
                FilterChip(
                    selected = blurSensitivity == BlurSensitivity.HIGH,
                    onClick = { vm.setBlurSensitivity(BlurSensitivity.HIGH) },
                    label = { Text(stringResource(R.string.level_high)) },
                )
            }

            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth()) {
                Column {
                    SettingRow(
                        title = stringResource(R.string.settings_excluded_folders),
                        subtitle = if (excludedFolders.isEmpty()) {
                            stringResource(R.string.settings_excluded_none)
                        } else {
                            pluralStringResource(R.plurals.excluded_folders_count, excludedFolders.size, excludedFolders.size)
                        },
                        onClick = { showFoldersDialog = true },
                    )
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_exclude_decks), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.settings_exclude_decks_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = excludeFromDecks,
                            onCheckedChange = { vm.setExcludeFoldersFromDecks(it) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // ---------------------------------------------------- Estadísticas
            SectionTitle(stringResource(R.string.settings_stats))
            Card(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_week_monday), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.settings_week_monday_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = weekMonday,
                        onCheckedChange = { vm.setWeekStartsOnMonday(it) },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // -------------------------------------------------------- Acerca de
            SectionTitle(stringResource(R.string.settings_about))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.settings_version, versionName), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.settings_about_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    TextButton(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            )
                            runCatching { context.startActivity(intent) }
                        },
                    ) {
                        Text(stringResource(R.string.settings_permissions))
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showFoldersDialog) {
        AlertDialog(
            onDismissRequest = { showFoldersDialog = false },
            title = { Text(stringResource(R.string.settings_excluded_folders)) },
            text = {
                if (folders.isEmpty()) {
                    Text(stringResource(R.string.settings_folders_empty))
                } else {
                    Column {
                        Text(
                            stringResource(R.string.settings_folders_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        LazyColumn(Modifier.heightIn(max = 380.dp)) {
                            items(folders, key = { it.path }) { folder ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { vm.toggleExcludedFolder(folder.path) }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = folder.path in excludedFolders,
                                        onCheckedChange = { vm.toggleExcludedFolder(folder.path) },
                                    )
                                    Column(Modifier.padding(start = 4.dp)) {
                                        Text(
                                            if (folder.path == ROOT_FOLDER_KEY) stringResource(R.string.root_folder) else folder.path,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        Text(
                                            pluralStringResource(R.plurals.photos_count, folder.photos, folder.photos),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFoldersDialog = false }) { Text(stringResource(R.string.close)) }
            },
            dismissButton = {
                if (excludedFolders.isNotEmpty()) {
                    TextButton(onClick = { vm.clearExcludedFolders() }) { Text(stringResource(R.string.settings_clear_all)) }
                }
            },
        )
    }

    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(c.titleRes)) },
            text = { Text(stringResource(c.msgRes)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (c) {
                            ResetConfirmation.REVIEW -> vm.resetReview()
                            ResetConfirmation.DUPLICATES -> vm.resetDuplicates()
                            ResetConfirmation.BLUR -> vm.resetBlur()
                            ResetConfirmation.FACES -> vm.resetFaces()
                            ResetConfirmation.TYPES -> vm.resetTypes()
                            ResetConfirmation.STATS -> vm.resetStats()
                            ResetConfirmation.ALL -> vm.resetAll()
                        }
                        confirm = null
                    },
                ) { Text(stringResource(R.string.reset)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private enum class ResetConfirmation(@StringRes val titleRes: Int, @StringRes val msgRes: Int) {
    REVIEW(R.string.dialog_reset_review_title, R.string.dialog_reset_review_msg),
    DUPLICATES(R.string.dialog_reset_duplicates_title, R.string.dialog_reset_duplicates_msg),
    BLUR(R.string.dialog_reset_blur_title, R.string.dialog_reset_blur_msg),
    FACES(R.string.dialog_reset_faces_title, R.string.dialog_reset_faces_msg),
    TYPES(R.string.dialog_reset_types_title, R.string.dialog_reset_types_msg),
    STATS(R.string.dialog_reset_stats_title, R.string.dialog_reset_stats_msg),
    ALL(R.string.dialog_reset_all_title, R.string.dialog_reset_all_msg),
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun LanguageChip(
    language: AppLanguage,
    current: AppLanguage,
    @StringRes labelRes: Int,
    vm: SettingsViewModel,
) {
    FilterChip(
        selected = current == language,
        onClick = { vm.setAppLanguage(language) },
        label = { Text(stringResource(labelRes)) },
    )
}

@Composable
private fun SettingRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
