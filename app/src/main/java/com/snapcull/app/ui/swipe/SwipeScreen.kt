package com.snapcull.app.ui.swipe

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import coil3.compose.AsyncImage
import com.snapcull.app.R
import com.snapcull.app.SnapCullApplication
import com.snapcull.app.data.DuplicateMode
import com.snapcull.app.data.SortOrder
import com.snapcull.app.data.db.MediaStateEntity
import com.snapcull.app.data.model.Deck
import com.snapcull.app.data.model.DeckType
import com.snapcull.app.data.model.DuplicateGroup
import com.snapcull.app.data.model.FilterType
import com.snapcull.app.data.model.MediaFilter
import com.snapcull.app.data.model.MediaItem
import com.snapcull.app.data.model.SIZE_10_MB
import com.snapcull.app.data.model.SIZE_50_MB
import com.snapcull.app.data.model.folderKeyOf
import com.snapcull.app.data.model.MediaStatus
import com.snapcull.app.data.model.ROOT_FOLDER_KEY
import com.snapcull.app.domain.ScanType
import com.snapcull.app.util.formatBytes
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

sealed interface SwipeItem {
    val displayItem: MediaItem
    data class Single(val item: MediaItem) : SwipeItem {
        override val displayItem: MediaItem get() = item
    }
    data class Duplicates(val group: DuplicateGroup) : SwipeItem {
        override val displayItem: MediaItem get() = group.original
    }
}

/** Miembro de un grupo de duplicados tal y como se muestra en la rejilla de comparación. */
data class DuplicateMember(
    val item: MediaItem,
    val decidedStatus: MediaStatus? = null,
)

/** Grupo visible en la rejilla de comparación de duplicados. */
data class DuplicateGroupUi(
    val members: List<DuplicateMember>,
    val suggestedOriginalId: Long,
)

private fun yearOf(millis: Long): Int =
    Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.YEAR)

private fun monthOf(millis: Long): Int =
    Calendar.getInstance().apply { timeInMillis = millis }.get(Calendar.MONTH)

class SwipeViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = getApplication<SnapCullApplication>()
    private val dao = graph.database.mediaDao()
    private val aggregator = graph.deckAggregator
    private val settings = graph.settings
    private val scanManager = graph.scanManager

    private fun scanTypeFor(type: DeckType?): ScanType? = when (type) {
        DeckType.DUPLICATES -> ScanType.DUPLICATES
        DeckType.BLURRY -> ScanType.BLURRY
        DeckType.PORTRAITS, DeckType.GROUPS -> ScanType.FACES
        DeckType.GIF, DeckType.STICKERS, DeckType.SCREENSHOTS,
        DeckType.MEMES, DeckType.DOWNLOADS -> ScanType.TYPES
        else -> null
    }

    val duplicateMode: StateFlow<DuplicateMode> = settings.duplicateMode

    private val _deck = MutableStateFlow<Deck?>(null)
    val deck: StateFlow<Deck?> = _deck
    private val _items = MutableStateFlow<List<SwipeItem>>(emptyList())
    val items: StateFlow<List<SwipeItem>> = _items
    private val _reviewed = MutableStateFlow(0)
    val reviewed: StateFlow<Int> = _reviewed
    private val _total = MutableStateFlow(0)
    val total: StateFlow<Int> = _total
    private val _reviewedPhotos = MutableStateFlow(0)
    val reviewedPhotos: StateFlow<Int> = _reviewedPhotos
    private val _totalPhotos = MutableStateFlow(0)
    val totalPhotos: StateFlow<Int> = _totalPhotos
    private val _finished = MutableStateFlow(false)
    val finished: StateFlow<Boolean> = _finished
    private val _trashQueueCount = MutableStateFlow(0)
    val trashQueueCount: StateFlow<Int> = _trashQueueCount
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning
    private val _scanProgress = MutableStateFlow(0 to 0)
    val scanProgress: StateFlow<Pair<Int, Int>> = _scanProgress
    private val _filter = MutableStateFlow(MediaFilter())
    val filter: StateFlow<MediaFilter> = _filter
    private val _availableYears = MutableStateFlow<List<Int>>(emptyList())
    val availableYears: StateFlow<List<Int>> = _availableYears
    private val _availableMonths = MutableStateFlow<List<Int>>(emptyList())
    val availableMonths: StateFlow<List<Int>> = _availableMonths
    private val _duplicateGroups = MutableStateFlow<List<DuplicateGroupUi>>(emptyList())
    val duplicateGroups: StateFlow<List<DuplicateGroupUi>> = _duplicateGroups
    private val _availableFolders = MutableStateFlow<List<String>>(emptyList())
    val availableFolders: StateFlow<List<String>> = _availableFolders
    val sortOrder: StateFlow<SortOrder> = settings.sortOrder
    val defaultFilter: StateFlow<MediaFilter?> = settings.defaultFilter

    /** Claves aleatorias estables por ítem (modo orden RANDOM) durante la sesión. */
    private val randomKeys = mutableMapOf<Long, Long>()

    /** Grupo tal cual viene del agregador, con los miembros aún pendientes (fuente). */
    private data class DupSourceGroup(val suggestedOriginalId: Long, val members: List<MediaItem>)

    private var duplicateSource: List<DupSourceGroup> = emptyList()
    private val decidedStatus = mutableMapOf<Long, MediaStatus>()

    /**
     * Entrada de deshacer. Puede abarcar un ítem o un lote (decisión en bloque).
     * [status] es el estado aplicado; [revertStatus] al que se vuelve al deshacer
     * (PENDING para decisiones normales, KEEP si se restauró desde "Conservadas").
     */
    private data class UndoEntry(
        val items: List<SwipeItem>,
        val status: MediaStatus,
        val revertStatus: MediaStatus = MediaStatus.PENDING,
    )

    private val undoStack = ArrayDeque<UndoEntry>()
    private var allPending: List<SwipeItem> = emptyList()
    private val decidedIds = mutableSetOf<Long>()
    private var loadedDeckId: String? = null
    private var loadJob: Job? = null

    init {
        // Refleja en la UI el estado del escaneo en segundo plano.
        viewModelScope.launch {
            combine(scanManager.running, scanManager.progress, _deck) { running, progress, deck ->
                Triple(running, progress, deck)
            }.collect { (running, progress, deck) ->
                val t = scanTypeFor(deck?.type)
                _scanning.value = t != null && t in running
                _scanProgress.value = if (t != null) progress[t] ?: (0 to 0) else (0 to 0)
            }
        }
    }

    // Las decisiones se escriben en un scope de aplicación (no en viewModelScope)
    // para que no se cancelen si el usuario sale de la pantalla justo tras el swipe.
    private val appScope = graph.applicationScope
    private val persistMutex = Mutex()

    /** Cambia entre duplicados exactos y similares; si estamos en Duplicados recalcula la lista. */
    fun setDuplicateMode(mode: DuplicateMode) {
        if (settings.duplicateMode.value == mode) return
        settings.setDuplicateMode(mode)
        if (_deck.value?.type != DeckType.DUPLICATES || _scanning.value) return
        viewModelScope.launch {
            val statuses = dao.all().associate { it.mediaId to it.status }
            duplicateSource = buildDuplicateSource(aggregator.duplicateGroups(mode), statuses)
            allPending = duplicateSource.flatMap { it.members }.map { SwipeItem.Single(it) }
            rebuildFiltered()
            refreshDateOptions()
        }
    }

    /** Construye la fuente de grupos descartando las fotos ya decididas en BD o en esta sesión. */
    private fun buildDuplicateSource(
        groups: List<DuplicateGroup>,
        statuses: Map<Long, String>,
    ): List<DupSourceGroup> = groups.mapNotNull { g ->
        val members = (listOf(g.original) + g.duplicates).filter { m ->
            val st = statuses[m.id]
            val dbDecided = st == MediaStatus.KEEP.name ||
                st == MediaStatus.TRASH_QUEUED.name ||
                st == MediaStatus.DELETED.name
            !dbDecided && m.id !in decidedIds
        }
        // Un grupo de duplicados necesita al menos 2 fotos pendientes que comparar;
        // con una sola ya no hay duplicado que decidir.
        if (members.size < 2) null else DupSourceGroup(g.original.id, members)
    }

    /** Recalcula los grupos visibles en la rejilla de comparación (con su estado por foto). */
    private fun rebuildDuplicateGroups() {
        if (_deck.value?.type != DeckType.DUPLICATES) {
            _duplicateGroups.value = emptyList()
            return
        }
        _duplicateGroups.value = duplicateSource.mapNotNull { src ->
            val members = src.members.map { m -> DuplicateMember(m, decidedStatus[m.id]) }
            if (members.size >= 2 && members.any { it.decidedStatus == null }) {
                DuplicateGroupUi(members, src.suggestedOriginalId)
            } else {
                null
            }
        }
    }

    fun setFilterType(type: FilterType) = updateFilter(_filter.value.copy(type = type))

    fun setFilterMinSize(bytes: Long) = updateFilter(_filter.value.copy(minSizeBytes = bytes, maxSizeBytes = null))

    fun setFilterSizeRange(minBytes: Long, maxBytes: Long?) =
        updateFilter(_filter.value.copy(minSizeBytes = minBytes, maxSizeBytes = maxBytes))

    fun setFilterQuery(query: String) = updateFilter(_filter.value.copy(query = query))

    fun setFilterFolder(folder: String?) = updateFilter(_filter.value.copy(folder = folder))

    fun setSortOrder(order: SortOrder) {
        if (settings.sortOrder.value == order) return
        settings.setSortOrder(order)
        rebuildFiltered()
    }

    fun setFilterYear(year: Int?) = updateFilter(_filter.value.copy(year = year, month = null))

    fun setFilterMonth(month: Int?) = updateFilter(_filter.value.copy(month = month))

    fun clearFilters() = updateFilter(MediaFilter())

    /** Guarda el filtro actual como filtro por defecto (se aplicará al abrir un mazo). */
    fun saveDefaultFilter() {
        val f = _filter.value
        if (f.isActive) settings.setDefaultFilter(f)
    }

    fun clearDefaultFilter() {
        settings.setDefaultFilter(null)
    }

    private fun updateFilter(newFilter: MediaFilter) {
        if (_filter.value == newFilter) return
        _filter.value = newFilter
        undoStack.clear()
        _canUndo.value = false
        rebuildFiltered()
        refreshDateOptions()
    }

    private fun refreshDateOptions() {
        val years = allPending
            .map { it.displayItem.dateTaken }
            .filter { it > 0 }
            .map { yearOf(it) }
            .distinct()
            .sortedDescending()
        _availableYears.value = years

        _availableFolders.value = allPending
            .map { folderKeyOf(it.displayItem) }
            .distinct()
            .sorted()

        val selectedYear = _filter.value.year
        _availableMonths.value = if (selectedYear == null) {
            emptyList()
        } else {
            allPending
                .map { it.displayItem.dateTaken }
                .filter { it > 0 && yearOf(it) == selectedYear }
                .map { monthOf(it) }
                .distinct()
                .sortedDescending()
        }
    }

    private fun rebuildFiltered() {
        val f = _filter.value
        val pendingForFilter = allPending.filter { f.matches(it.displayItem) }
        val list = sortList(pendingForFilter.filter { it.displayItem.id !in decidedIds })
        _items.value = list
        _total.value = pendingForFilter.size
        _reviewed.value = pendingForFilter.size - list.size
        val photosInFilter = pendingForFilter.count { !it.displayItem.isVideo }
        _totalPhotos.value = photosInFilter
        _reviewedPhotos.value = photosInFilter - list.count { !it.displayItem.isVideo }
        _finished.value = list.isEmpty()
        rebuildDuplicateGroups()
    }

    private fun sortList(list: List<SwipeItem>): List<SwipeItem> = when (settings.sortOrder.value) {
        SortOrder.NEWEST -> list.sortedByDescending { it.displayItem.dateTaken }
        SortOrder.OLDEST -> list.sortedBy { it.displayItem.dateTaken }
        SortOrder.LARGEST -> list.sortedByDescending { it.displayItem.sizeBytes }
        SortOrder.SMALLEST -> list.sortedBy { it.displayItem.sizeBytes }
        SortOrder.RANDOM -> list.sortedBy {
            randomKeys.getOrPut(it.displayItem.id) { kotlin.random.Random.nextLong() }
        }
    }

    fun load(deckId: String) {
        if (loadedDeckId == deckId) return
        loadedDeckId = deckId
        undoStack.clear()
        decidedIds.clear()
        decidedStatus.clear()
        duplicateSource = emptyList()
        randomKeys.clear()
        _filter.value = settings.defaultFilter.value ?: MediaFilter()
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val d = aggregator.deckById(deckId)
            _deck.value = d
            val statuses = dao.all().associate { it.mediaId to it.status }
            val list: List<SwipeItem> = when (d?.type) {
                DeckType.DUPLICATES -> {
                    if (!aggregator.hasAnalyzedDuplicates()) {
                        scanManager.enqueue(ScanType.DUPLICATES)
                        _scanning.value = true
                        _scanProgress.value = 0 to 0
                        duplicateSource = emptyList()
                        emptyList()
                    } else {
                        // Rejilla de comparación: todos los miembros de cada grupo
                        val groups = aggregator.duplicateGroups(settings.duplicateMode.value)
                        duplicateSource = buildDuplicateSource(groups, statuses)
                        duplicateSource.flatMap { it.members }.map { SwipeItem.Single(it) }
                    }
                }
                DeckType.BLURRY -> {
                    if (!aggregator.hasAnalyzedBlurry()) {
                        scanManager.enqueue(ScanType.BLURRY)
                        _scanning.value = true
                        _scanProgress.value = 0 to 0
                        emptyList()
                    } else {
                        val all = d.let { aggregator.itemsFor(it) }
                        all.filter { m ->
                            when (statuses[m.id]) {
                                MediaStatus.KEEP.name,
                                MediaStatus.TRASH_QUEUED.name,
                                MediaStatus.DELETED.name -> false
                                else -> true
                            }
                        }.map { SwipeItem.Single(it) }
                    }
                }
                DeckType.PORTRAITS, DeckType.GROUPS -> {
                    if (!aggregator.hasAnalyzedFaces()) {
                        scanManager.enqueue(ScanType.FACES)
                        _scanning.value = true
                        _scanProgress.value = 0 to 0
                        emptyList()
                    } else {
                        val all = d.let { aggregator.itemsFor(it) }
                        all.filter { m ->
                            when (statuses[m.id]) {
                                MediaStatus.KEEP.name,
                                MediaStatus.TRASH_QUEUED.name,
                                MediaStatus.DELETED.name -> false
                                else -> true
                            }
                        }.map { SwipeItem.Single(it) }
                    }
                }
                DeckType.GIF, DeckType.STICKERS, DeckType.SCREENSHOTS,
                DeckType.MEMES, DeckType.DOWNLOADS -> {
                    if (!aggregator.hasAnalyzedTypes()) {
                        scanManager.enqueue(ScanType.TYPES)
                        _scanning.value = true
                        _scanProgress.value = 0 to 0
                        emptyList()
                    } else {
                        val all = d.let { aggregator.itemsFor(it) }
                        all.filter { m ->
                            when (statuses[m.id]) {
                                MediaStatus.KEEP.name,
                                MediaStatus.TRASH_QUEUED.name,
                                MediaStatus.DELETED.name -> false
                                else -> true
                            }
                        }.map { SwipeItem.Single(it) }
                    }
                }
                DeckType.KEPT -> {
                    // Las conservadas ya están "decididas": aquí se muestran todas
                    // para poder restaurarlas a pendientes o enviarlas a la papelera.
                    val all = d.let { aggregator.itemsFor(it) }
                    all.map { SwipeItem.Single(it) }
                }
                else -> {
                    val all = d?.let { aggregator.itemsFor(it) } ?: emptyList()
                    all.filter { m ->
                        when (statuses[m.id]) {
                            MediaStatus.KEEP.name,
                            MediaStatus.TRASH_QUEUED.name,
                            MediaStatus.DELETED.name -> false
                            else -> true
                        }
                    }.map { SwipeItem.Single(it) }
                }
            }
            allPending = list
            rebuildFiltered()
            refreshDateOptions()
            _canUndo.value = false
            refreshQueueCount()
        }
    }

    fun cancelScan() {
        scanTypeFor(_deck.value?.type)?.let { scanManager.cancel(it) }
        loadJob?.cancel()
        loadJob = null
        loadedDeckId = null
        _scanning.value = false
        _scanProgress.value = 0 to 0
    }

    /** Recarga el mazo actual (p. ej. al terminar un escaneo en segundo plano). */
    fun reload(deckId: String) {
        loadedDeckId = null
        load(deckId)
    }

    /** Decide el primer ítem pendiente (modo 1 foto: swipe y botones inferiores). */
    fun decision(status: MediaStatus) {
        val first = _items.value.firstOrNull() ?: return
        decisionFor(first, status)
    }

    /** Decide un ítem concreto (botones por tarjeta en modo rejilla). */
    fun decisionFor(item: SwipeItem, status: MediaStatus) {
        val targets = if (item.displayItem.id in decidedIds) emptyList() else listOf(item)
        runBatch(targets, status, MediaStatus.PENDING)
    }

    /** Decide varias fotos a la vez (botones de lote en rejilla); una sola entrada de Undo. */
    fun decideBatch(items: List<SwipeItem>, status: MediaStatus) {
        runBatch(items.filter { it.displayItem.id !in decidedIds }, status, MediaStatus.PENDING)
    }

    /** Restaura una foto conservada: vuelve a estado pendiente (sale de "Conservadas"). */
    fun restore(item: SwipeItem) {
        restoreBatch(listOf(item))
    }

    /** Restaura un lote de fotos conservadas. */
    fun restoreBatch(items: List<SwipeItem>) {
        runBatch(items.filter { it.displayItem.id !in decidedIds }, MediaStatus.PENDING, MediaStatus.KEEP)
    }

    private fun runBatch(targets: List<SwipeItem>, status: MediaStatus, revertStatus: MediaStatus) {
        if (targets.isEmpty()) return
        undoStack.addLast(UndoEntry(targets, status, revertStatus))
        if (undoStack.size > 10) undoStack.removeFirst()
        for (item in targets) {
            decidedIds.add(item.displayItem.id)
            decidedStatus[item.displayItem.id] = status
            applyDecision(item, status)
        }
        if (status == MediaStatus.KEEP || status == MediaStatus.TRASH_QUEUED) {
            recordReviewed(targets.size)
        }
        rebuildFiltered()
        _canUndo.value = true
    }

    /** Suma (o resta, en undo) fotos revisadas en las estadísticas diarias de hoy. */
    private fun recordReviewed(delta: Int) {
        if (delta == 0) return
        appScope.launch {
            persistMutex.withLock {
                runCatching { dao.addDaily(java.time.LocalDate.now().toEpochDay(), delta, 0, 0L) }
            }
        }
    }

    fun undo() {
        val last = undoStack.removeLastOrNull()
        if (last == null) {
            _canUndo.value = false
            return
        }
        for (item in last.items) {
            revertDecision(item, last.revertStatus)
            decidedIds.remove(item.displayItem.id)
            decidedStatus.remove(item.displayItem.id)
        }
        if (last.status == MediaStatus.KEEP || last.status == MediaStatus.TRASH_QUEUED) {
            recordReviewed(-last.items.size)
        }
        rebuildFiltered()
        _canUndo.value = undoStack.isNotEmpty()
    }

    private fun applyDecision(item: SwipeItem, status: MediaStatus) {
        when (item) {
            is SwipeItem.Single -> persist(item.item, status)
            is SwipeItem.Duplicates -> {
                if (status == MediaStatus.TRASH_QUEUED) {
                    item.group.duplicates.forEach { persist(it, MediaStatus.TRASH_QUEUED) }
                    persist(item.group.original, MediaStatus.KEEP)
                } else {
                    persist(item.group.original, MediaStatus.KEEP)
                }
            }
        }
    }

    private fun revertDecision(item: SwipeItem, revertStatus: MediaStatus) {
        when (item) {
            is SwipeItem.Single -> persist(item.item, revertStatus)
            is SwipeItem.Duplicates -> {
                item.group.duplicates.forEach { persist(it, MediaStatus.PENDING) }
                persist(item.group.original, MediaStatus.PENDING)
            }
        }
    }

    private fun persist(item: MediaItem, status: MediaStatus) {
        appScope.launch {
            persistMutex.withLock {
                dao.upsert(
                    MediaStateEntity(
                        mediaId = item.id,
                        uri = item.uri.toString(),
                        sizeBytes = item.sizeBytes,
                        mimeType = item.mimeType,
                        status = status.name,
                    )
                )
            }
            updateQueueCount()
        }
    }

    private suspend fun updateQueueCount() {
        _trashQueueCount.value = dao.byStatus(MediaStatus.TRASH_QUEUED.name).size
    }

    private fun refreshQueueCount() {
        viewModelScope.launch { updateQueueCount() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeScreen(
    deckId: String,
    onBack: () -> Unit,
    onOpenReview: () -> Unit,
) {
    val vm: SwipeViewModel = viewModel()
    LaunchedEffect(deckId) { vm.load(deckId) }

    val context = LocalContext.current
    val deck by vm.deck.collectAsState()
    val items by vm.items.collectAsState()
    val reviewed by vm.reviewed.collectAsState()
    val total by vm.total.collectAsState()
    val reviewedPhotos by vm.reviewedPhotos.collectAsState()
    val totalPhotos by vm.totalPhotos.collectAsState()
    val finished by vm.finished.collectAsState()
    val trashCount by vm.trashQueueCount.collectAsState()
    val canUndo by vm.canUndo.collectAsState()
    val scanning by vm.scanning.collectAsState()
    val scanProgress by vm.scanProgress.collectAsState()
    val filter by vm.filter.collectAsState()
    val availableYears by vm.availableYears.collectAsState()
    val availableMonths by vm.availableMonths.collectAsState()
    val photosPerPage by (context.applicationContext as SnapCullApplication)
        .settings.photosPerPage.collectAsState()
    val duplicateMode by vm.duplicateMode.collectAsState()
    val duplicateGroups by vm.duplicateGroups.collectAsState()
    val sortOrder by vm.sortOrder.collectAsState()
    val availableFolders by vm.availableFolders.collectAsState()
    val defaultFilter by vm.defaultFilter.collectAsState()
    val pauseVideoInBackground by (context.applicationContext as SnapCullApplication)
        .settings.pauseVideoInBackground.collectAsState()
    val loopVideos by (context.applicationContext as SnapCullApplication)
        .settings.loopVideos.collectAsState()

    var infoItem by remember { mutableStateOf<SwipeItem?>(null) }
    var previewItem by remember { mutableStateOf<SwipeItem?>(null) }
    var showFilters by rememberSaveable { mutableStateOf(false) }

    // Permiso de notificaciones (Android 13+) para mostrar el progreso del análisis en segundo plano.
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(scanning) {
        if (scanning && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Al terminar un escaneo en segundo plano, recargar el mazo para mostrar los resultados.
    var scanWasRunning by remember { mutableStateOf(false) }
    LaunchedEffect(scanning) {
        if (scanWasRunning && !scanning) vm.reload(deckId)
        scanWasRunning = scanning
    }

    // Atrás: cierra primero el preview / el detalle; si no, sale del mazo.
    androidx.activity.compose.BackHandler(enabled = previewItem != null || infoItem != null) {
        if (previewItem != null) previewItem = null else infoItem = null
    }

    val gridMode = photosPerPage > 1
    val isDuplicatesDeck = deck?.type == DeckType.DUPLICATES
    val isKeptDeck = deck?.type == DeckType.KEPT
    val showDateFilter = deck?.type != DeckType.ON_THIS_DAY && availableYears.size > 1
    val canFilter = deck != null && !isDuplicatesDeck && !scanning

    val photosProgress = gridMode || isDuplicatesDeck
    val progressText: String? = when {
        scanning || finished -> null
        photosProgress -> if (totalPhotos > 0) "$reviewedPhotos / $totalPhotos" else null
        items.isNotEmpty() -> "${reviewed + 1} / $total"
        else -> null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(deck?.title.orEmpty())
                        if (progressText != null) {
                            Text(
                                progressText,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    if (canFilter) {
                        IconButton(onClick = { showFilters = !showFilters }) {
                            BadgedBox(
                                badge = {
                                    if (filter.isActive) Badge { Text("${filter.activeCount}") }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FilterList,
                                    contentDescription = stringResource(if (showFilters) R.string.hide_filters else R.string.show_filters),
                                )
                            }
                        }
                    }
                    IconButton(onClick = onOpenReview) {
                        BadgedBox(
                            badge = { if (trashCount > 0) Badge { Text("$trashCount") } }
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.review_trash_queue))
                        }
                    }
                },
            )
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(16.dp),
        ) {
            AnimatedVisibility(
                visible = showFilters && canFilter,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                FilterRow(
                    filter = filter,
                    sortOrder = sortOrder,
                    onType = { vm.setFilterType(it) },
                    onSizeRange = { min, max -> vm.setFilterSizeRange(min, max) },
                    showDate = showDateFilter,
                    availableYears = availableYears,
                    availableMonths = availableMonths,
                    availableFolders = availableFolders,
                    onYear = { vm.setFilterYear(it) },
                    onMonth = { vm.setFilterMonth(it) },
                    onSort = { vm.setSortOrder(it) },
                    onQuery = { vm.setFilterQuery(it) },
                    onFolder = { vm.setFilterFolder(it) },
                    defaultFilter = defaultFilter,
                    onSaveDefault = { vm.saveDefaultFilter() },
                    onClearDefault = { vm.clearDefaultFilter() },
                )
            }
            if (!showFilters && canFilter && (filter.isActive || sortOrder != SortOrder.NEWEST)) {
                val summary = listOfNotNull(
                    filter.summary(LocalContext.current.resources).takeIf { it.isNotBlank() },
                    if (sortOrder != SortOrder.NEWEST) stringResource(R.string.sort_label, stringResource(sortOrderLabel(sortOrder))) else null,
                ).joinToString(" · ")
                ActiveFilterSummary(
                    summary = summary,
                    onClear = {
                        vm.clearFilters()
                        vm.setSortOrder(SortOrder.NEWEST)
                    },
                )
            }
            if (isDuplicatesDeck && !scanning && deck != null) {
                DuplicateModeRow(
                    mode = duplicateMode,
                    onChange = { vm.setDuplicateMode(it) },
                )
            }
            if (!finished && !scanning) {
                val progress = if (photosProgress) {
                    if (totalPhotos > 0) reviewedPhotos.toFloat() / totalPhotos else 0f
                } else {
                    if (total > 0) (reviewed + 1f) / total else 0f
                }
                if (!photosProgress || totalPhotos > 0) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    scanning -> ScanningState(
                        done = scanProgress.first,
                        total = scanProgress.second,
                        message = when (deck?.type) {
                            DeckType.BLURRY -> stringResource(R.string.scanning_blur)
                            DeckType.PORTRAITS, DeckType.GROUPS -> stringResource(R.string.scanning_faces)
                            DeckType.GIF, DeckType.STICKERS, DeckType.SCREENSHOTS,
                            DeckType.MEMES, DeckType.DOWNLOADS -> stringResource(R.string.scanning_types)
                            else -> stringResource(R.string.scanning_duplicates)
                        },
                        onCancel = {
                            vm.cancelScan()
                            onBack()
                        },
                    )
                    finished && items.isEmpty() && filter.isActive -> FilterEmptyState(
                        onClear = { vm.clearFilters() },
                    )
                    finished -> FinishedDeck(onOpenReview)
                    isDuplicatesDeck -> {
                        DuplicateGroupsBoard(
                            groups = duplicateGroups,
                            onDecision = { item, status -> vm.decisionFor(SwipeItem.Single(item), status) },
                            onInfo = { infoItem = SwipeItem.Single(it) },
                            onPreview = { previewItem = SwipeItem.Single(it) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    gridMode -> {
                        val photos = items.filter { !it.displayItem.isVideo }.take(photosPerPage)
                        if (photos.isEmpty()) {
                            GridNoPhotosMessage()
                        } else {
                            Column(Modifier.fillMaxSize()) {
                                BatchActionRow(
                                    keptDeck = isKeptDeck,
                                    onRestoreAll = { vm.restoreBatch(photos) },
                                    onKeepAll = { vm.decideBatch(photos, MediaStatus.KEEP) },
                                    onTrashAll = { vm.decideBatch(photos, MediaStatus.TRASH_QUEUED) },
                                )
                                Spacer(Modifier.height(8.dp))
                                PhotoBoard(
                                    entries = photos,
                                    perPage = photosPerPage,
                                    onDecision = { item, status -> vm.decisionFor(item, status) },
                                    onInfo = { infoItem = it },
                                    onPreview = { previewItem = it },
                                    onRestore = { vm.restore(it) },
                                    keptDeck = isKeptDeck,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    else -> {
                        val current = items.firstOrNull()
                        if (current != null) {
                            val display = current.displayItem
                            val dupCount = (current as? SwipeItem.Duplicates)?.group?.duplicateCount
                            SwipeCard(
                                item = display,
                                duplicateCount = dupCount,
                                onSwipe = { vm.decision(it) },
                                onOpenPreview = { previewItem = current },
                                pauseInBackground = pauseVideoInBackground,
                                loopVideos = loopVideos,
                            )
                        }
                    }
                }
                infoItem?.let { target ->
                    InfoOverlay(
                        item = target.displayItem,
                        duplicateCount = (target as? SwipeItem.Duplicates)?.group?.duplicateCount,
                        onClose = { infoItem = null },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.undo() }, enabled = canUndo) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.undo))
                }
                if (!gridMode && !isDuplicatesDeck) {
                    IconButton(
                        onClick = { infoItem = if (infoItem == null) items.firstOrNull() else null },
                        enabled = !finished,
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.info))
                    }
                    FilledIconButton(
                        onClick = { vm.decision(MediaStatus.TRASH_QUEUED) },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                        ),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.send_to_trash))
                    }
                    FilledIconButton(
                        onClick = {
                            if (isKeptDeck) items.firstOrNull()?.let { vm.restore(it) }
                            else vm.decision(MediaStatus.KEEP)
                        },
                    ) {
                        if (isKeptDeck) {
                            Icon(Icons.Filled.Restore, contentDescription = stringResource(R.string.restore))
                        } else {
                            Icon(Icons.Filled.Favorite, contentDescription = stringResource(R.string.keep))
                        }
                    }
                }
            }
        }

        previewItem?.let { target ->
            FullScreenPreview(
                entry = target,
                onClose = { previewItem = null },
                onDecision = { item, status -> vm.decisionFor(item, status) },
            )
        }
    }
}

@Composable
private fun DuplicateModeRow(mode: DuplicateMode, onChange: (DuplicateMode) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == DuplicateMode.EXACT,
                onClick = { onChange(DuplicateMode.EXACT) },
                label = { Text(stringResource(R.string.dup_mode_exact)) },
            )
            FilterChip(
                selected = mode == DuplicateMode.SIMILAR,
                onClick = { onChange(DuplicateMode.SIMILAR) },
                label = { Text(stringResource(R.string.dup_mode_similar)) },
            )
        }
        Text(
            if (mode == DuplicateMode.EXACT) {
                stringResource(R.string.dup_exact_hint)
            } else {
                stringResource(R.string.dup_similar_hint)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun DuplicateGroupsBoard(
    groups: List<DuplicateGroupUi>,
    onDecision: (MediaItem, MediaStatus) -> Unit,
    onInfo: (MediaItem) -> Unit,
    onPreview: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        itemsIndexed(
            groups,
            key = { _, g -> g.members.joinToString(",") { it.item.id.toString() } },
        ) { index, group ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val pendingCount = group.members.count { it.decidedStatus == null }
                val suffix = if (pendingCount < group.members.size) stringResource(R.string.pending_suffix, pendingCount) else ""
                val n = group.members.size
                Text(
                    stringResource(R.string.dup_group_title, index + 1, n, stringResource(if (n == 1) R.string.dup_group_photo else R.string.dup_group_photos), suffix),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                val rows = group.members.chunked(2)
                for (row in rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (member in row) {
                            DuplicatePhotoCard(
                                member = member,
                                suggested = member.item.id == group.suggestedOriginalId,
                                onDecision = onDecision,
                                onInfo = onInfo,
                                onPreview = onPreview,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicatePhotoCard(
    member: DuplicateMember,
    suggested: Boolean,
    onDecision: (MediaItem, MediaStatus) -> Unit,
    onInfo: (MediaItem) -> Unit,
    onPreview: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = member.item
    val decided = member.decidedStatus
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { onPreview(item) },
        ) {
            AsyncImage(
                model = item.uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = if (decided != null) 0.45f else 1f },
            )
            if (suggested) {
                Text(
                    stringResource(R.string.suggested_original),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                            RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (decided != null) {
                val label = when (decided) {
                    MediaStatus.KEEP -> stringResource(R.string.status_kept)
                    MediaStatus.TRASH_QUEUED -> stringResource(R.string.status_queued)
                    MediaStatus.DELETED -> stringResource(R.string.status_deleted)
                    else -> ""
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.25f)),
                )
                Text(
                    label,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onInfo(item) }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Info, contentDescription = stringResource(R.string.detail), modifier = Modifier.size(20.dp))
            }
            FilledIconButton(
                onClick = { onDecision(item, MediaStatus.TRASH_QUEUED) },
                enabled = decided == null,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                ),
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.send_to_trash),
                    modifier = Modifier.size(20.dp),
                )
            }
            FilledIconButton(
                onClick = { onDecision(item, MediaStatus.KEEP) },
                enabled = decided == null,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    Icons.Filled.Favorite,
                    contentDescription = stringResource(R.string.keep),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun GridNoPhotosMessage() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(24.dp),
    ) {
        Text(
            stringResource(R.string.grid_no_photos),
            style = MaterialTheme.typography.titleMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.grid_videos_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/**
 * Tablero responsive: reparte las fotos por filas/columnas ocupando todo el
 * espacio disponible (2 -> 2 filas × 1 col; 4 -> 2×2; 6 -> 3×2).
 */
@Composable
private fun PhotoBoard(
    entries: List<SwipeItem>,
    perPage: Int,
    onDecision: (SwipeItem, MediaStatus) -> Unit,
    onInfo: (SwipeItem) -> Unit,
    onPreview: (SwipeItem) -> Unit,
    onRestore: (SwipeItem) -> Unit,
    keptDeck: Boolean,
    modifier: Modifier = Modifier,
) {
    if (entries.size == 1) {
        BoardCard(
            entry = entries.first(),
            buttonSize = 44.dp,
            onDecision = onDecision,
            onInfo = onInfo,
            onPreview = onPreview,
            onRestore = onRestore,
            keptDeck = keptDeck,
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    val columns = if (perPage == 2) 1 else 2
    val rows = if (perPage == 2) 2 else (perPage / 2).coerceAtLeast(1)
    val buttonSize = if (perPage >= 6) 40.dp else 44.dp

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        var index = 0
        repeat(rows) {
            Row(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                repeat(columns) {
                    val entry = entries.getOrNull(index)
                    index++
                    if (entry != null) {
                        BoardCard(
                            entry = entry,
                            buttonSize = buttonSize,
                            onDecision = onDecision,
                            onInfo = onInfo,
                            onPreview = onPreview,
                            onRestore = onRestore,
                            keptDeck = keptDeck,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    } else {
                        Spacer(Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardCard(
    entry: SwipeItem,
    buttonSize: androidx.compose.ui.unit.Dp,
    onDecision: (SwipeItem, MediaStatus) -> Unit,
    onInfo: (SwipeItem) -> Unit,
    onPreview: (SwipeItem) -> Unit,
    onRestore: (SwipeItem) -> Unit,
    keptDeck: Boolean,
    modifier: Modifier = Modifier,
) {
    val display = entry.displayItem
    val dupCount = (entry as? SwipeItem.Duplicates)?.group?.duplicateCount
    val iconSize = if (buttonSize <= 40.dp) 20.dp else 22.dp

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { onPreview(entry) },
        ) {
            AsyncImage(
                model = display.uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (dupCount != null && dupCount > 0) {
                Text(
                    stringResource(R.string.dup_count, dupCount),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                            RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(top = 4.dp),
        ) {
            IconButton(onClick = { onInfo(entry) }, modifier = Modifier.size(buttonSize)) {
                Icon(
                    Icons.Filled.Info,
                    contentDescription = stringResource(R.string.detail),
                    modifier = Modifier.size(iconSize),
                )
            }
            FilledIconButton(
                onClick = { onDecision(entry, MediaStatus.TRASH_QUEUED) },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                ),
                modifier = Modifier.size(buttonSize),
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.send_to_trash),
                    modifier = Modifier.size(iconSize),
                )
            }
            FilledIconButton(
                onClick = {
                    if (keptDeck) onRestore(entry) else onDecision(entry, MediaStatus.KEEP)
                },
                modifier = Modifier.size(buttonSize),
            ) {
                if (keptDeck) {
                    Icon(
                        Icons.Filled.Restore,
                        contentDescription = stringResource(R.string.restore),
                        modifier = Modifier.size(iconSize),
                    )
                } else {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = stringResource(R.string.keep),
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchActionRow(
    keptDeck: Boolean,
    onRestoreAll: () -> Unit,
    onKeepAll: () -> Unit,
    onTrashAll: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (keptDeck) {
            OutlinedButton(onClick = onRestoreAll, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.restore_batch))
            }
        } else {
            FilledTonalButton(onClick = onKeepAll, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.keep_batch))
            }
        }
        OutlinedButton(
            onClick = onTrashAll,
            modifier = Modifier.weight(1f),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.tertiary,
            ),
        ) {
            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.trash_batch))
        }
    }
}

@Composable
private fun ActiveFilterSummary(summary: String, onClear: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.FilterList,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(R.string.filters_summary, summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = 1,
        )
        TextButton(onClick = onClear, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)) {
            Text(stringResource(R.string.remove))
        }
    }
}

private val SORT_OPTIONS = listOf(
    SortOrder.NEWEST to R.string.sort_newest,
    SortOrder.OLDEST to R.string.sort_oldest,
    SortOrder.LARGEST to R.string.sort_largest,
    SortOrder.SMALLEST to R.string.sort_smallest,
    SortOrder.RANDOM to R.string.sort_random,
)

fun sortOrderLabel(order: SortOrder): Int =
    SORT_OPTIONS.firstOrNull { it.first == order }?.second ?: R.string.sort_newest

@Composable
private fun FilterRow(
    filter: MediaFilter,
    sortOrder: SortOrder,
    onType: (FilterType) -> Unit,
    onSizeRange: (Long, Long?) -> Unit,
    onYear: (Int?) -> Unit,
    onMonth: (Int?) -> Unit,
    onSort: (SortOrder) -> Unit,
    onQuery: (String) -> Unit,
    onFolder: (String?) -> Unit,
    defaultFilter: MediaFilter?,
    onSaveDefault: () -> Unit,
    onClearDefault: () -> Unit,
    showDate: Boolean,
    availableYears: List<Int>,
    availableMonths: List<Int>,
    availableFolders: List<String>,
) {
    var showSizeDialog by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    val shortMonths = remember(locale) { DateFormatSymbols.getInstance(locale).shortMonths }

    Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        // Tipo
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filter.type == FilterType.ALL,
                onClick = { onType(FilterType.ALL) },
                label = { Text(stringResource(R.string.filter_all)) },
            )
            FilterChip(
                selected = filter.type == FilterType.PHOTOS,
                onClick = { onType(FilterType.PHOTOS) },
                label = { Text(stringResource(R.string.photos)) },
            )
            FilterChip(
                selected = filter.type == FilterType.VIDEOS,
                onClick = { onType(FilterType.VIDEOS) },
                label = { Text(stringResource(R.string.videos)) },
            )
        }

        // Orden
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for ((order, labelRes) in SORT_OPTIONS) {
                FilterChip(
                    selected = sortOrder == order,
                    onClick = { onSort(order) },
                    label = { Text(stringResource(labelRes)) },
                )
            }
        }

        // Tamaño
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filter.minSizeBytes == 0L && filter.maxSizeBytes == null,
                onClick = { onSizeRange(0L, null) },
                label = { Text(stringResource(R.string.filter_any_size)) },
            )
            FilterChip(
                selected = filter.minSizeBytes == SIZE_10_MB && filter.maxSizeBytes == null,
                onClick = { onSizeRange(SIZE_10_MB, null) },
                label = { Text(stringResource(R.string.filter_size_10)) },
            )
            FilterChip(
                selected = filter.minSizeBytes == SIZE_50_MB && filter.maxSizeBytes == null,
                onClick = { onSizeRange(SIZE_50_MB, null) },
                label = { Text(stringResource(R.string.filter_size_50)) },
            )
            FilterChip(
                selected = filter.isCustomSize,
                onClick = { showSizeDialog = true },
                label = {
                    Text(
                        if (filter.isCustomSize) {
                            val mb = 1024L * 1024L
                            listOfNotNull(
                                filter.minSizeBytes.takeIf { it > 0 }?.let { "${it / mb} MB" } ?: if (filter.maxSizeBytes != null) "0 MB" else null,
                                filter.maxSizeBytes?.let { "${it / mb} MB" }?.let { if (filter.minSizeBytes > 0) "– $it" else "≤ $it" },
                            ).joinToString("")
                        } else {
                            stringResource(R.string.filter_size_custom)
                        }
                    )
                },
            )
        }

        // Buscar por nombre de archivo
        OutlinedTextField(
            value = filter.query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            singleLine = true,
            placeholder = { Text(stringResource(R.string.filter_search_hint), style = MaterialTheme.typography.bodySmall) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (filter.query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear_search))
                    }
                }
            },
        )

        // Carpeta
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filter.folder != null,
                onClick = { showFolderDialog = true },
                label = {
                    Text(stringResource(R.string.filter_folder_label, filter.folder?.let { if (it == ROOT_FOLDER_KEY) stringResource(R.string.root_folder) else it.substringAfterLast('/').ifBlank { it } } ?: stringResource(R.string.filter_folder_all)))
                },
            )
        }

        if (showDate) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = filter.year == null,
                    onClick = { onYear(null) },
                    label = { Text(stringResource(R.string.filter_all_years)) },
                )
                for (y in availableYears) {
                    FilterChip(
                        selected = filter.year == y,
                        onClick = { onYear(y) },
                        label = { Text(y.toString()) },
                    )
                }
            }
        }
        if (showDate && filter.year != null && availableMonths.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = filter.month == null,
                    onClick = { onMonth(null) },
                    label = { Text(stringResource(R.string.filter_all_months)) },
                )
                for (m in availableMonths) {
                    FilterChip(
                        selected = filter.month == m,
                        onClick = { onMonth(m) },
                        label = { Text(shortMonths.getOrElse(m) { "" }) },
                    )
                }
            }
        }

        // Filtro por defecto
        if (defaultFilter != null && defaultFilter == filter) {
            TextButton(onClick = onClearDefault) { Text(stringResource(R.string.default_filter_remove)) }
        } else {
            TextButton(onClick = onSaveDefault, enabled = filter.isActive) {
                Text(stringResource(R.string.default_filter_save))
            }
        }
    }

    if (showSizeDialog) {
        var minTxt by remember { mutableStateOf(if (filter.minSizeBytes > 0) (filter.minSizeBytes / (1024 * 1024)).toString() else "") }
        var maxTxt by remember { mutableStateOf(filter.maxSizeBytes?.let { (it / (1024 * 1024)).toString() } ?: "") }
        AlertDialog(
            onDismissRequest = { showSizeDialog = false },
            title = { Text(stringResource(R.string.size_dialog_title)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = minTxt,
                        onValueChange = { v -> minTxt = v.filter { it.isDigit() } },
                        label = { Text(stringResource(R.string.size_dialog_min)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = maxTxt,
                        onValueChange = { v -> maxTxt = v.filter { it.isDigit() } },
                        label = { Text(stringResource(R.string.size_dialog_max)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val mb = 1024L * 1024L
                        var minB = (minTxt.toLongOrNull() ?: 0L) * mb
                        var maxB = maxTxt.toLongOrNull()?.times(mb)
                        if (maxB != null && maxB < minB) {
                            val t = minB; minB = maxB; maxB = t
                        }
                        onSizeRange(minB, maxB)
                        showSizeDialog = false
                    },
                ) { Text(stringResource(R.string.apply)) }
            },
            dismissButton = {
                TextButton(onClick = { showSizeDialog = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showFolderDialog) {
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            title = { Text(stringResource(R.string.filter_folder_dialog_title)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.filter_all_folders),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onFolder(null); showFolderDialog = false }
                            .padding(vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(availableFolders) { f ->
                            Text(
                                f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onFolder(f); showFolderDialog = false }
                                    .padding(vertical = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFolderDialog = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
}

@Composable
private fun FilterEmptyState(onClear: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.filter_empty_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onClear) { Text(stringResource(R.string.filter_clear)) }
    }
}

@Composable
private fun ScanningState(done: Int, total: Int, message: String, onCancel: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(message, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            if (total > 0) "$done / $total" else stringResource(R.string.preparing),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (total > 0) {
            LinearProgressIndicator(
                progress = { done.toFloat() / total.toFloat() },
                modifier = Modifier.fillMaxWidth(0.7f).padding(top = 12.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.scan_background_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
    }
}

@Composable
private fun FinishedDeck(onOpenReview: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.deck_finished), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onOpenReview) { Text(stringResource(R.string.review_items_to_delete)) }
    }
}

@Composable
internal fun InfoOverlay(
    item: MediaItem,
    duplicateCount: Int? = null,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(stringResource(R.string.info), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))

            val name = item.fileName.ifBlank { "—" }
            val folder = item.relativePath.trimEnd('/').ifBlank { "—" }

            SelectionContainer {
                Column {
                    InfoRow(stringResource(R.string.info_name), name)
                    InfoRow(stringResource(R.string.info_folder), folder)
                    InfoRow(stringResource(R.string.info_size), formatBytes(item.sizeBytes))
                    InfoRow(stringResource(R.string.info_date), formatDate(item.dateTaken))
                    if (item.width > 0 && item.height > 0) {
                        InfoRow(stringResource(R.string.info_resolution), "${item.width} × ${item.height}")
                    }
                    if (item.isVideo) {
                        InfoRow(stringResource(R.string.info_duration), formatDuration(item.durationMs))
                    }
                    if (duplicateCount != null && duplicateCount > 0) {
                        InfoRow(stringResource(R.string.info_duplicates), duplicateCount.toString())
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            val context = LocalContext.current
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(onClick = onClose) { Text(stringResource(R.string.close)) }
                    OutlinedButton(onClick = { com.snapcull.app.ui.util.shareMedia(context, item) }) {
                        Text(stringResource(R.string.share))
                    }
                }
                OutlinedButton(
                    onClick = { com.snapcull.app.ui.util.openInGallery(context, item) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.open_in_gallery))
                }
            }
        }
    }
}

@Composable
internal fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun SwipeCard(
    item: MediaItem,
    duplicateCount: Int? = null,
    onSwipe: (MediaStatus) -> Unit,
    onOpenPreview: () -> Unit = {},
    pauseInBackground: Boolean = true,
    loopVideos: Boolean = true,
) {
    val context = LocalContext.current
    val swipeThreshold by (context.applicationContext as SnapCullApplication)
        .settings.swipeThreshold.collectAsState()
    val swipeX = remember(item.id) { Animatable(0f) }
    val swipeY = remember(item.id) { Animatable(0f) }
    val scope = rememberCoroutineScope()

    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var imageOffset by remember(item.id) { mutableStateOf(Offset.Zero) }
    val zoomed = scale > 1.01f

    var videoFailed by remember(item.id) { mutableStateOf(false) }
    var isPlaying by remember(item.id) { mutableStateOf(true) }

    val exoPlayer = remember(item.id) {
        if (item.isVideo) {
            ExoPlayer.Builder(context).build().apply {
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        videoFailed = true
                    }

                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }
                })
                setMediaItem(androidx.media3.common.MediaItem.fromUri(item.uri))
                repeatMode = if (loopVideos) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                volume = 0f
                playWhenReady = true
                prepare()
            }
        } else {
            null
        }
    }
    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer?.release() }
    }
    DisposableEffect(exoPlayer, loopVideos) {
        exoPlayer?.repeatMode = if (loopVideos) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        onDispose { }
    }

    // Pausa la reproducción al pasar la app a segundo plano y la reanuda al volver.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(exoPlayer, lifecycleOwner, pauseInBackground) {
        if (exoPlayer == null) {
            onDispose { }
        } else {
            var wasPlaying = false
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_STOP -> {
                        if (pauseInBackground && exoPlayer.playWhenReady) {
                            wasPlaying = true
                            exoPlayer.pause()
                        }
                    }
                    Lifecycle.Event.ON_START -> {
                        if (pauseInBackground && wasPlaying) {
                            wasPlaying = false
                            exoPlayer.play()
                        }
                    }
                    else -> {}
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    var muted by remember(item.id) { mutableStateOf(true) }

    var widthPx = 0f

    val openExternal: () -> Unit = {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(item.uri, item.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(intent)
        } catch (t: Throwable) {
            // sin app para abrirlo
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .fillMaxHeight(0.9f)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .offset { IntOffset(swipeX.value.roundToInt(), swipeY.value.roundToInt()) }
            .graphicsLayer {
                rotationZ = if (widthPx > 0) (swipeX.value / widthPx) * 18f else 0f
                alpha = 1f
            }
            .pointerInput(item.id, item.isVideo, zoomed, swipeThreshold) {
                val zoomActive = !item.isVideo && zoomed
                if (zoomActive) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 4f)
                        imageOffset += pan
                        if (scale <= 1.01f) imageOffset = Offset.Zero
                    }
                } else {
                    detectDragGestures(
                        onDrag = { change, amount ->
                            change.consume()
                            scope.launch {
                                swipeX.snapTo(swipeX.value + amount.x)
                                swipeY.snapTo(swipeY.value + amount.y)
                            }
                        },
                        onDragEnd = {
                            val threshold = widthPx * swipeThreshold
                            when {
                                swipeX.value > threshold -> scope.launch {
                                    swipeX.animateTo(widthPx * 2f)
                                    onSwipe(MediaStatus.KEEP)
                                }
                                swipeX.value < -threshold -> scope.launch {
                                    swipeX.animateTo(-widthPx * 2f)
                                    onSwipe(MediaStatus.TRASH_QUEUED)
                                }
                                else -> {
                                    scope.launch { swipeX.animateTo(0f) }
                                    scope.launch { swipeY.animateTo(0f) }
                                }
                            }
                        },
                    )
                }
            }
            .pointerInput(item.id) {
                if (item.isVideo) {
                    detectTapGestures(onTap = {
                        muted = !muted
                        exoPlayer?.volume = if (muted) 0f else 1f
                    })
                } else {
                    detectTapGestures(
                        onTap = { onOpenPreview() },
                        onDoubleTap = {
                            if (zoomed) {
                                scale = 1f
                                imageOffset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        },
                    )
                }
            },
        shape = RoundedCornerShape(20.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (item.isVideo) {
                if (videoFailed) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Spacer(Modifier.weight(1f))
                        Icon(
                            imageVector = Icons.Filled.Videocam,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.video_error))
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = openExternal) { Text(stringResource(R.string.video_open_external)) }
                        Spacer(Modifier.weight(1f))
                    }
                } else {
                    if (exoPlayer != null) {
                        PlayerSurface(
                            player = exoPlayer,
                            modifier = Modifier.fillMaxSize(),
                            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                        )
                    }
                    Icon(
                        imageVector = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                        contentDescription = stringResource(if (muted) R.string.video_unmute else R.string.video_mute),
                        tint = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .size(24.dp),
                    )
                    Text(
                        stringResource(R.string.video_label, formatDuration(item.durationMs)),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(12.dp)
                            .background(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                RoundedCornerShape(6.dp),
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    // Controles de reproducción: -10 s, Play/Pausa, +10 s
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .background(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                RoundedCornerShape(28.dp),
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = {
                            exoPlayer?.let { p ->
                                p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L))
                            }
                        }) {
                            Icon(
                                Icons.Filled.Replay10,
                                contentDescription = stringResource(R.string.video_rewind_10),
                                tint = Color.White,
                            )
                        }
                        IconButton(onClick = {
                            val p = exoPlayer ?: return@IconButton
                            if (p.isPlaying) {
                                p.pause()
                            } else {
                                if (p.playbackState == Player.STATE_ENDED) p.seekTo(0L)
                                p.play()
                            }
                        }) {
                            Icon(
                                if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(
                                    if (isPlaying) R.string.video_pause else R.string.video_play
                                ),
                                tint = Color.White,
                            )
                        }
                        IconButton(onClick = {
                            exoPlayer?.let { p ->
                                val dur = p.duration
                                val target = p.currentPosition + 10_000L
                                p.seekTo(if (dur > 0) target.coerceAtMost(dur) else target)
                            }
                        }) {
                            Icon(
                                Icons.Filled.Forward10,
                                contentDescription = stringResource(R.string.video_forward_10),
                                tint = Color.White,
                            )
                        }
                    }
                }
            } else {
                AsyncImage(
                    model = item.uri,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = imageOffset.x
                            translationY = imageOffset.y
                        },
                )
            }

            if (duplicateCount != null && duplicateCount > 0) {
                Text(
                    stringResource(R.string.dup_count, duplicateCount),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .background(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                            RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                )
            }

            val swipeRatio = if (widthPx > 0) (swipeX.value / widthPx).coerceIn(-1f, 1f) else 0f
            if (swipeRatio < -0.12f) {
                Text(
                    stringResource(R.string.swipe_delete_overlay),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(16.dp)
                        .graphicsLayer { alpha = (-swipeRatio * 2f).coerceIn(0f, 1f) },
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            if (swipeRatio > 0.12f) {
                Text(
                    stringResource(R.string.swipe_keep_overlay),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(16.dp)
                        .graphicsLayer { alpha = (swipeRatio * 2f).coerceIn(0f, 1f) },
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val total = ms / 1000
    return "%d:%02d".format(total / 60, total % 60)
}

private fun formatDate(millis: Long): String {
    if (millis <= 0) return "—"
    return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(millis))
}
