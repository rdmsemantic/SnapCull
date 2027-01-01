package com.snapcull.app.ui.review

import android.app.Application
import android.content.IntentSender
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.snapcull.app.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.snapcull.app.SnapCullApplication
import com.snapcull.app.data.db.MediaStateEntity
import com.snapcull.app.data.db.StatsEntity
import com.snapcull.app.data.db.toMediaItem
import com.snapcull.app.data.model.MediaItem
import com.snapcull.app.data.model.MediaStatus
import com.snapcull.app.util.formatBytes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ReviewViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = getApplication<SnapCullApplication>().database.mediaDao()

    data class State(
        val items: List<MediaItem> = emptyList(),
        val selected: Set<Long> = emptySet(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    init { load() }

    fun load() {
        viewModelScope.launch {
            val items = dao.byStatus(MediaStatus.TRASH_QUEUED.name).map { it.toMediaItem() }
            _state.value = State(items = items, selected = items.map { it.id }.toSet())
        }
    }

    fun toggle(id: Long) {
        val s = _state.value
        val sel = if (id in s.selected) s.selected - id else s.selected + id
        _state.value = s.copy(selected = sel)
    }

    fun selectedItems(): List<MediaItem> =
        _state.value.items.filter { it.id in _state.value.selected }

    /** Marca los seleccionados como DELETED y el resto como KEEP, y recarga. */
    fun confirmMarked(selectedIds: Set<Long>) {
        val s = _state.value
        viewModelScope.launch {
            var freedBytes = 0L
            var deletedCount = 0
            for (item in s.items) {
                val deleted = item.id in selectedIds
                val status = if (deleted) MediaStatus.DELETED else MediaStatus.KEEP
                if (deleted) {
                    freedBytes += item.sizeBytes
                    deletedCount++
                }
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
            // Estadísticas acumuladas de ahorro
            if (deletedCount > 0) {
                val cur = dao.stats() ?: StatsEntity()
                dao.upsertStats(
                    cur.copy(
                        freedBytes = cur.freedBytes + freedBytes,
                        deletedCount = cur.deletedCount + deletedCount,
                    )
                )
                runCatching {
                    dao.addDaily(
                        java.time.LocalDate.now().toEpochDay(),
                        0, deletedCount, freedBytes,
                    )
                }
            }
            load()
        }
    }
}

private data class TrashJob(val ids: Set<Long>, val senders: List<IntentSender>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(onBack: () -> Unit) {
    val vm: ReviewViewModel = viewModel()
    val state by vm.state.collectAsState()

    val context = LocalContext.current
    val graph = remember(context) { context.applicationContext as SnapCullApplication }
    val scope = rememberCoroutineScope()

    val totalBytes = state.items.filter { it.id in state.selected }.sumOf { it.sizeBytes }

    var trashJob by remember { mutableStateOf<TrashJob?>(null) }

    val trashLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) {
        val j = trashJob
        if (j != null && j.senders.isNotEmpty()) {
            trashJob = j.copy(senders = j.senders.drop(1))
        }
    }

    // Lanza los diálogos nativos uno tras otro y, al terminar, consolida el estado.
    LaunchedEffect(trashJob) {
        val j = trashJob ?: return@LaunchedEffect
        if (j.senders.isEmpty()) {
            vm.confirmMarked(j.ids)
            trashJob = null
        } else {
            trashLauncher.launch(IntentSenderRequest.Builder(j.senders.first()).build())
        }
    }

    val performTrash: () -> Unit = {
        val selected = vm.selectedItems()
        if (selected.isNotEmpty()) {
            val ids = selected.map { it.id }.toSet()
            if (Build.VERSION.SDK_INT >= 30) {
                val senders = graph.trashRepository.buildTrashIntents(selected).map { it.intentSender }
                trashJob = TrashJob(ids, senders)
            } else {
                scope.launch {
                    val result = graph.trashRepository.deleteDirect(selected)
                    trashJob = TrashJob(ids, result.pendingConsents)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.review_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { inner ->
        if (state.items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.review_empty))
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onBack) { Text(stringResource(R.string.review_back)) }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(inner)) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(state.items, key = { it.id }) { item ->
                        GridItem(
                            item = item,
                            selected = item.id in state.selected,
                            onToggle = { vm.toggle(item.id) },
                            loadThumb = { graph.mediaStore.loadThumbnail(it)?.asImageBitmap() },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val nothingSelected = state.selected.isEmpty()
                Text(
                    if (nothingSelected) {
                        stringResource(R.string.review_keep_all_summary, state.items.size)
                    } else {
                        stringResource(R.string.review_space, formatBytes(totalBytes))
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                Button(
                    onClick = {
                        // Sin nada seleccionado: confirma que no se borra ninguno (todos pasan a KEEP).
                        if (nothingSelected) vm.confirmMarked(emptySet()) else performTrash()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    val count = state.selected.size
                    val total = state.items.size
                    Text(
                        when {
                            nothingSelected -> stringResource(R.string.review_delete_none)
                            count == total -> pluralStringResource(R.plurals.review_delete_count, count, count)
                            else -> stringResource(R.string.review_delete_of, count, total)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun GridItem(
    item: MediaItem,
    selected: Boolean,
    onToggle: () -> Unit,
    loadThumb: suspend (MediaItem) -> ImageBitmap?,
) {
    val thumb by produceState<ImageBitmap?>(initialValue = null, item.id) {
        value = loadThumb(item)
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onToggle() },
    ) {
        val bmp = thumb
        if (bmp != null) {
            androidx.compose.foundation.Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Filled.Image,
                contentDescription = null,
                modifier = Modifier.align(Alignment.Center).size(28.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (item.isVideo) {
            Text(
                "▶",
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
        }

        // Veladura para los no seleccionados (se conservarán)
        if (!selected) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f)),
            )
        }

        Icon(
            imageVector = Icons.Filled.CheckCircle,
            contentDescription = stringResource(if (selected) R.string.selected else R.string.not_selected),
            tint = if (selected) Color(0xFFEF5350) else Color.White.copy(alpha = 0.7f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(22.dp),
        )
    }
}
