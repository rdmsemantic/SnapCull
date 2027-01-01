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
import com.snapcull.app.data.AppPalette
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
    private val _stats = MutableStateFlow<StatsEntity?>(null)
    val stats: StateFlow<StatsEntity?> = _stats
    private val _geoCount = MutableStateFlow(0)
    val geoCount: StateFlow<Int> = _geoCount

    private val _folders = MutableStateFlow<List<FolderEntry>>(emptyList())
    val folders: StateFlow<List<FolderEntry>> = _folders

    val themeMode: StateFlow<ThemeMode> = settings.themeMode
    val appPalette: StateFlow<AppPalette> = settings.appPalette
    val swipeThreshold: StateFlow<Float> = settings.swipeThreshold
    val blurSensitivity: StateFlow<BlurSensitivity> = settings.blurSensitivity
    val photosPerPage: StateFlow<Int> = settings.photosPerPage
    val excludedFolders: StateFlow<Set<String>> = settings.excludedFolders
    val pauseVideoInBackground: StateFlow<Boolean> = settings.pauseVideoInBackground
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
                .groupBy { it.relativePath.trimEnd('/').ifBlank { "(raíz)" } }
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
            _stats.value = runCatching { dao.stats() }.getOrNull()
            _geoCount.value = runCatching { dao.countGeoLocated() }.getOrDefault(0)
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

    fun resetGeo() {
        viewModelScope.launch {
            dao.clearGeo()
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
            refreshCounts()
        }
    }

    fun setThemeMode(mode: ThemeMode) = settings.setThemeMode(mode)
    fun setAppPalette(palette: AppPalette) = settings.setAppPalette(palette)
    fun setSwipeThreshold(value: Float) = settings.setSwipeThreshold(value)
    fun setBlurSensitivity(value: BlurSensitivity) = settings.setBlurSensitivity(value)
    fun setPhotosPerPage(value: Int) = settings.setPhotosPerPage(value)
    fun setPauseVideoInBackground(value: Boolean) = settings.setPauseVideoInBackground(value)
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
    val stats by vm.stats.collectAsState()
    val geoCount by vm.geoCount.collectAsState()
    val themeMode by vm.themeMode.collectAsState()
    val appPalette by vm.appPalette.collectAsState()
    val threshold by vm.swipeThreshold.collectAsState()
    val blurSensitivity by vm.blurSensitivity.collectAsState()
    val photosPerPage by vm.photosPerPage.collectAsState()
    val folders by vm.folders.collectAsState()
    val excludedFolders by vm.excludedFolders.collectAsState()
    val pauseVideoBg by vm.pauseVideoInBackground.collectAsState()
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
                title = { Text("Ajustes") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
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
            SectionTitle("Datos y progreso")
            Card(Modifier.fillMaxWidth()) {
                Column {
                    SettingRow(
                        title = "Estadísticas",
                        subtitle = "Evolución de revisadas, eliminadas y espacio liberado",
                        onClick = onOpenStats,
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = "Reiniciar progreso de revisión",
                        subtitle = "$stateCount decisiones guardadas · todas las fotos volverán a aparecer",
                        onClick = { confirm = ResetConfirmation.REVIEW },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = "Restablecer análisis de duplicados",
                        subtitle = "$hashCount fotos analizadas · se re-escaneará al abrir Duplicados",
                        onClick = { confirm = ResetConfirmation.DUPLICATES },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = "Restablecer análisis de borrosas",
                        subtitle = "$blurCount fotos analizadas · se re-escaneará al abrir la categoría",
                        onClick = { confirm = ResetConfirmation.BLUR },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = "Restablecer análisis de ubicaciones",
                        subtitle = "$geoCount fotos con ubicación · se re-analizará al usar el filtro de país",
                        onClick = { confirm = ResetConfirmation.GEO },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = "Restablecer estadísticas de ahorro",
                        subtitle = "${formatBytes(stats?.freedBytes ?: 0L)} liberados · ${stats?.deletedCount ?: 0} archivos eliminados",
                        onClick = { confirm = ResetConfirmation.STATS },
                    )
                    HorizontalDivider()
                    SettingRow(
                        title = "Restablecer todo",
                        subtitle = "Borra decisiones y todos los análisis (duplicados, borrosas y ubicaciones)",
                        onClick = { confirm = ResetConfirmation.ALL },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // ------------------------------------------------------ Apariencia
            SectionTitle("Apariencia")
            Text("Tema", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = themeMode == ThemeMode.SYSTEM,
                    onClick = { vm.setThemeMode(ThemeMode.SYSTEM) },
                    label = { Text("Sistema") },
                )
                FilterChip(
                    selected = themeMode == ThemeMode.LIGHT,
                    onClick = { vm.setThemeMode(ThemeMode.LIGHT) },
                    label = { Text("Claro") },
                )
                FilterChip(
                    selected = themeMode == ThemeMode.DARK,
                    onClick = { vm.setThemeMode(ThemeMode.DARK) },
                    label = { Text("Oscuro") },
                )
            }

            Spacer(Modifier.height(16.dp))
            Text("Color de la app", style = MaterialTheme.typography.bodyMedium)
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
                            p.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // ----------------------------------------------------------- Swipe
            SectionTitle("Swipe")
            Text("Sensibilidad del deslizamiento", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = threshold == SettingsRepository.THRESHOLD_LOW,
                    onClick = { vm.setSwipeThreshold(SettingsRepository.THRESHOLD_LOW) },
                    label = { Text("Baja") },
                )
                FilterChip(
                    selected = threshold == SettingsRepository.THRESHOLD_MEDIUM,
                    onClick = { vm.setSwipeThreshold(SettingsRepository.THRESHOLD_MEDIUM) },
                    label = { Text("Media") },
                )
                FilterChip(
                    selected = threshold == SettingsRepository.THRESHOLD_HIGH,
                    onClick = { vm.setSwipeThreshold(SettingsRepository.THRESHOLD_HIGH) },
                    label = { Text("Alta") },
                )
            }

            Spacer(Modifier.height(24.dp))

            // ---------------------------------------------------- Reproducción
            SectionTitle("Reproducción")
            Card(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Pausar vídeo en segundo plano", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Los vídeos se pausan al salir de la app y se reanudan al volver.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = pauseVideoBg,
                        onCheckedChange = { vm.setPauseVideoInBackground(it) },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // -------------------------------------------------------- Revisión
            SectionTitle("Revisión")
            Text("Fotos por pantalla", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in SettingsRepository.PHOTOS_PER_PAGE_OPTIONS) {
                    FilterChip(
                        selected = photosPerPage == n,
                        onClick = { vm.setPhotosPerPage(n) },
                        label = { Text(if (n == 1) "1 (deslizar)" else "$n") },
                    )
                }
            }
            Text(
                when (photosPerPage) {
                    1 -> "Modo tarjeta: desliza para decidir."
                    2 -> "Dos fotos apiladas (una arriba y otra abajo) con botones individuales."
                    else -> "Modo rejilla: $photosPerPage fotos a la vez con botones individuales. Solo fotos (los vídeos se revisan en modo 1)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )

            Spacer(Modifier.height(24.dp))

            // --------------------------------------------------------- Análisis
            SectionTitle("Análisis")
            Text("Sensibilidad de fotos borrosas", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = blurSensitivity == BlurSensitivity.LOW,
                    onClick = { vm.setBlurSensitivity(BlurSensitivity.LOW) },
                    label = { Text("Baja") },
                )
                FilterChip(
                    selected = blurSensitivity == BlurSensitivity.MEDIUM,
                    onClick = { vm.setBlurSensitivity(BlurSensitivity.MEDIUM) },
                    label = { Text("Media") },
                )
                FilterChip(
                    selected = blurSensitivity == BlurSensitivity.HIGH,
                    onClick = { vm.setBlurSensitivity(BlurSensitivity.HIGH) },
                    label = { Text("Alta") },
                )
            }

            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth()) {
                Column {
                    SettingRow(
                        title = "Carpetas excluidas",
                        subtitle = if (excludedFolders.isEmpty()) {
                            "Ninguna · todas las carpetas se analizan (duplicados y borrosas)"
                        } else {
                            "${excludedFolders.size} carpetas excluidas de duplicados y borrosas"
                        },
                        onClick = { showFoldersDialog = true },
                    )
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Excluir también de mazos y revisión", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Las carpetas excluidas no aparecerán en la lista de mazos ni al revisar.",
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
            SectionTitle("Estadísticas")
            Card(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("La semana empieza en lunes", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "En el gráfico de evolución, el periodo Semana muestra la semana natural (lunes a domingo).",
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
            SectionTitle("Acerca de")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Snap Cull $versionName", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Limpieza de galería 100% local: tus fotos y metadatos no salen del dispositivo.",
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
                        Text("Permisos de la app")
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showFoldersDialog) {
        AlertDialog(
            onDismissRequest = { showFoldersDialog = false },
            title = { Text("Carpetas excluidas") },
            text = {
                if (folders.isEmpty()) {
                    Text("No hay carpetas de fotos.")
                } else {
                    Column {
                        Text(
                            "Las marcadas no se analizan en Duplicados ni en Posiblemente borrosas.",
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
                                            folder.path,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        Text(
                                            "${folder.photos} fotos",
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
                TextButton(onClick = { showFoldersDialog = false }) { Text("Cerrar") }
            },
            dismissButton = {
                if (excludedFolders.isNotEmpty()) {
                    TextButton(onClick = { vm.clearExcludedFolders() }) { Text("Quitar todas") }
                }
            },
        )
    }

    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(c.title) },
            text = { Text(c.message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (c) {
                            ResetConfirmation.REVIEW -> vm.resetReview()
                            ResetConfirmation.DUPLICATES -> vm.resetDuplicates()
                            ResetConfirmation.BLUR -> vm.resetBlur()
                            ResetConfirmation.GEO -> vm.resetGeo()
                            ResetConfirmation.STATS -> vm.resetStats()
                            ResetConfirmation.ALL -> vm.resetAll()
                        }
                        confirm = null
                    },
                ) { Text("Reiniciar") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("Cancelar") }
            },
        )
    }
}

private enum class ResetConfirmation(val title: String, val message: String) {
    REVIEW(
        "¿Reiniciar progreso de revisión?",
        "Todas las fotos y vídeos volverán a aparecer en los mazos. También se vaciará la cola de borrado pendiente. " +
            "No se borra nada de tu galería.",
    ),
    DUPLICATES(
        "¿Restablecer análisis de duplicados?",
        "Se borrarán los hashes guardados. La próxima vez que abras \"Duplicados\" se volverá a analizar la galería.",
    ),
    BLUR(
        "¿Restablecer análisis de borrosas?",
        "Se borrarán los resultados de nitidez. La próxima vez que abras \"Posiblemente borrosas\" se volverá a analizar.",
    ),
    GEO(
        "¿Restablecer análisis de ubicaciones?",
        "Se borrará la caché de países de las fotos. La próxima vez que uses el filtro de país se volverá a analizar la ubicación.",
    ),
    STATS(
        "¿Restablecer estadísticas de ahorro?",
        "Se pondrán a cero el espacio liberado y los archivos eliminados acumulados. No afecta a tus fotos.",
    ),
    ALL(
        "¿Restablecer todo?",
        "Se borrarán las decisiones de revisión y todos los análisis (duplicados y borrosas). No se borra nada de tu galería.",
    ),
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
