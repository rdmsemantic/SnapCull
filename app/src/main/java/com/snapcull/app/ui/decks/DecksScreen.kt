package com.snapcull.app.ui.decks

import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.snapcull.app.R
import com.snapcull.app.SnapCullApplication
import android.os.SystemClock
import com.snapcull.app.data.db.CatalogCacheEntity
import com.snapcull.app.data.db.StatsEntity
import com.snapcull.app.data.model.Deck
import com.snapcull.app.data.model.DeckType
import com.snapcull.app.data.model.MediaStatus
import com.snapcull.app.domain.ScanType
import com.snapcull.app.ui.onboarding.MediaPermissions
import com.snapcull.app.util.formatBytes
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class DecksViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = getApplication<SnapCullApplication>()
    private val aggregator = graph.deckAggregator
    private val dao = graph.database.mediaDao()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading

    private val _decks = MutableStateFlow<List<Deck>>(emptyList())
    val decks: StateFlow<List<Deck>> = _decks

    private val _trashCount = MutableStateFlow(0)
    val trashCount: StateFlow<Int> = _trashCount

    private val _stats = MutableStateFlow<StatsEntity?>(null)
    val stats: StateFlow<StatsEntity?> = _stats

    private var refreshJob: Job? = null
    private var lastRefreshStart = 0L

    init {
        // Al terminar un escaneo en segundo plano (tipos, caras, etc.) refrescar los mazos.
        viewModelScope.launch {
            var wasRunning = false
            graph.scanManager.running.collect { running ->
                if (wasRunning && running.isEmpty()) refresh(force = true)
                wasRunning = running.isNotEmpty()
            }
        }
    }

    fun refresh(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force) {
            if (refreshJob?.isActive == true) return
            if (now - lastRefreshStart < 800L) return
        }
        lastRefreshStart = now
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (_decks.value.isEmpty()) _loading.value = true
            val cached = runCatching { dao.catalogCache() }.getOrNull()
            val fingerprint = runCatching { aggregator.catalogFingerprint() }.getOrNull().orEmpty()

            // 1) Caché válida: pintar al instante sin consultar toda la galería.
            if (fingerprint.isNotEmpty() && cached != null && cached.fingerprint == fingerprint) {
                val decoded = decodeDecks(cached.payload)
                if (decoded != null) {
                    _decks.value = decoded
                    _loading.value = false
                    updateAuxCounts()
                    return@launch
                }
            }

            // 2) Si hay caché antigua, mostrarla mientras se recalcula.
            if (cached != null && _decks.value.isEmpty()) {
                decodeDecks(cached.payload)?.let {
                    _decks.value = it
                    _loading.value = false
                }
            }

            // 3) Cálculo fresco (una sola consulta a MediaStore).
            val decks = runCatching { aggregator.getDecks() }.getOrDefault(_decks.value)
            _decks.value = decks
            _loading.value = false
            if (fingerprint.isNotEmpty()) {
                runCatching {
                    dao.upsertCatalogCache(
                        CatalogCacheEntity(1, fingerprint, encodeDecks(decks), System.currentTimeMillis())
                    )
                }
            }
            updateAuxCounts()
            // Encolar clasificación por tipo si aún no se ha hecho (solo en cálculo fresco).
            runCatching {
                if (!aggregator.hasAnalyzedTypes()) graph.scanManager.enqueue(ScanType.TYPES)
            }
        }
    }

    private fun updateAuxCounts() {
        viewModelScope.launch {
            _trashCount.value = runCatching { dao.byStatus(MediaStatus.TRASH_QUEUED.name).size }.getOrDefault(0)
            _stats.value = runCatching { dao.stats() }.getOrNull()
        }
        // Limpieza de huérfanos en segundo plano, una vez por proceso.
        if (!prunedThisSession) {
            prunedThisSession = true
            graph.applicationScope.launch { runCatching { aggregator.pruneOrphans() } }
        }
    }

    private fun encodeDecks(decks: List<Deck>): String {
        val arr = JSONArray()
        for (d in decks) {
            arr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("title", d.title)
                    put("subtitle", d.subtitle)
                    put("type", d.type.name)
                    put("count", d.count)
                    put("totalBytes", d.totalBytes)
                    put("reviewed", d.reviewed)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeDecks(payload: String): List<Deck>? = runCatching {
        val arr = JSONArray(payload)
        val out = ArrayList<Deck>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                Deck(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    subtitle = o.getString("subtitle"),
                    type = DeckType.valueOf(o.getString("type")),
                    count = o.getInt("count"),
                    totalBytes = o.getLong("totalBytes"),
                    reviewed = o.optInt("reviewed", 0),
                )
            )
        }
        out
    }.getOrNull()

    companion object {
        @Volatile
        private var prunedThisSession = false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DecksScreen(
    onOpenDeck: (String) -> Unit,
    onOpenReview: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStats: () -> Unit,
) {
    val vm: DecksViewModel = viewModel()
    val decks by vm.decks.collectAsState()
    val loading by vm.loading.collectAsState()
    val trashCount by vm.trashCount.collectAsState()
    val stats by vm.stats.collectAsState()

    val context = LocalContext.current
    var partial by remember { mutableStateOf(MediaPermissions.hasPartialAccess(context)) }

    // Refresca al entrar a la pantalla (tras escanear, borrar, etc.) y al volver
    // desde segundo plano, para detectar fotos nuevas de MediaStore.
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refresh() }
    com.snapcull.app.ui.util.OnResumeEffect { vm.refresh() }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        partial = MediaPermissions.hasPartialAccess(context)
        vm.refresh()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(R.drawable.ic_logo),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.app_name))
                    }
                },
                actions = {
                    IconButton(onClick = onOpenReview) {
                        BadgedBox(
                            badge = {
                                if (trashCount > 0) Badge { Text("$trashCount") }
                            }
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.review_trash_queue))
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
    ) { inner ->
        Box(modifier = Modifier.fillMaxSize().padding(inner)) {
            when {
                loading -> {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
                decks.isEmpty() -> {
                    Text(
                        stringResource(R.string.no_media),
                        Modifier.align(Alignment.Center),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "header") {
                            Column(Modifier.padding(bottom = 4.dp)) {
                                Text(stringResource(R.string.decks_tagline), style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    stringResource(R.string.decks_tagline_sub),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (partial) {
                            item(key = "partial_banner") {
                                PartialAccessBanner(
                                    onExpand = {
                                        permissionLauncher.launch(MediaPermissions.required().toTypedArray())
                                    },
                                )
                            }
                        }
                        val saved = stats
                        if (saved != null && saved.freedBytes > 0) {
                            item(key = "stats") {
                                StatsCard(saved, onClick = onOpenStats)
                            }
                        }
                        items(decks, key = { it.id }) { deck ->
                            DeckCard(deck, onOpenDeck)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsCard(stats: StatsEntity, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.CleaningServices,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    stringResource(R.string.stats_card_freed, formatBytes(stats.freedBytes)),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    pluralStringResource(R.plurals.deleted_files_count, stats.deletedCount, stats.deletedCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PartialAccessBanner(onExpand: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.partial_access_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.partial_access_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onExpand, modifier = Modifier.padding(top = 8.dp)) {
                Text(stringResource(R.string.partial_access_button))
            }
        }
    }
}

@Composable
private fun DeckCard(deck: Deck, onOpen: (String) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(deck.id) },
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        RoundedCornerShape(14.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = deckIcon(deck.type),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(deck.title, style = MaterialTheme.typography.titleLarge)
                Text(
                    if (deck.totalBytes > 0) {
                        stringResource(R.string.deck_subtitle_size, deck.subtitle, formatBytes(deck.totalBytes))
                    } else {
                        deck.subtitle
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (deck.count > 0 && deck.reviewed > 0 && deck.type != DeckType.KEPT) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (deck.reviewed.toFloat() / deck.count).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        stringResource(R.string.reviewed_of, deck.reviewed, deck.count),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun deckIcon(type: DeckType): ImageVector = when (type) {
    DeckType.ALL -> Icons.Filled.PhotoLibrary
    DeckType.DATE -> Icons.Filled.DateRange
    DeckType.MONTH -> Icons.Filled.DateRange
    DeckType.TYPE -> Icons.Filled.Category
    DeckType.SCREENSHOTS -> Icons.Filled.PhotoCamera
    DeckType.HEAVY_VIDEOS -> Icons.Filled.VideoLibrary
    DeckType.ON_THIS_DAY -> Icons.Filled.Event
    DeckType.WHATSAPP -> Icons.Filled.Chat
    DeckType.DUPLICATES -> Icons.Filled.ContentCopy
    DeckType.GIF -> Icons.Filled.Gif
    DeckType.STICKERS -> Icons.Filled.StickyNote2
    DeckType.MEMES -> Icons.Filled.EmojiEmotions
    DeckType.DOWNLOADS -> Icons.Filled.Download
    DeckType.BLURRY -> Icons.Filled.BlurOn
    DeckType.KEPT -> Icons.Filled.Favorite
    DeckType.FOLDERS -> Icons.Filled.Folder
    DeckType.FOLDER -> Icons.Filled.Folder
    DeckType.PORTRAITS -> Icons.Filled.Face
    DeckType.GROUPS -> Icons.Filled.Groups
}
