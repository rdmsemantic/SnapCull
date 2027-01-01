package com.snapcull.app.ui.types

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.StickyNote2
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import com.snapcull.app.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.snapcull.app.SnapCullApplication
import com.snapcull.app.data.model.Deck
import com.snapcull.app.data.model.DeckType
import com.snapcull.app.util.formatBytes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class TypesViewModel(app: Application) : AndroidViewModel(app) {
    private val aggregator = getApplication<SnapCullApplication>().deckAggregator

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading

    private val _categories = MutableStateFlow<List<Deck>>(emptyList())
    val categories: StateFlow<List<Deck>> = _categories

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            _categories.value = aggregator.typeDecks()
            _loading.value = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypesScreen(
    onBack: () -> Unit,
    onOpenCategory: (String) -> Unit,
) {
    val vm: TypesViewModel = viewModel()
    LaunchedEffect(Unit) { vm.refresh() }
    com.snapcull.app.ui.util.OnResumeEffect { vm.refresh() }

    val categories by vm.categories.collectAsState()
    val loading by vm.loading.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val graph = remember(context) { context.applicationContext as com.snapcull.app.SnapCullApplication }
    val running by graph.scanManager.running.collectAsState()
    val progressMap by graph.scanManager.progress.collectAsState()
    var wasRunning by remember { mutableStateOf(false) }
    LaunchedEffect(running) {
        if (wasRunning && running.isEmpty()) vm.refresh()
        wasRunning = running.isNotEmpty()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.deck_type)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { inner ->
        Box(modifier = Modifier.fillMaxSize().padding(inner)) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                categories.isEmpty() -> Text(
                    stringResource(R.string.empty_types),
                    Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyLarge,
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(categories, key = { it.id }) { category ->
                        val scanType = when (category.type) {
                            DeckType.BLURRY -> com.snapcull.app.domain.ScanType.BLURRY
                            DeckType.PORTRAITS, DeckType.GROUPS -> com.snapcull.app.domain.ScanType.FACES
                            else -> null
                        }
                        val progress = if (scanType != null && scanType in running) progressMap[scanType] else null
                        val progressText = progress?.let {
                            val pct = if (it.second > 0) it.first * 100 / it.second else 0
                            stringResource(R.string.scanning_progress, pct)
                        }
                        CategoryCard(category, onOpenCategory, progressText)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryCard(deck: Deck, onOpen: (String) -> Unit, progressText: String? = null) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(deck.id) },
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = categoryIcon(deck.type),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(deck.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    progressText ?: stringResource(R.string.deck_subtitle_size, deck.subtitle, formatBytes(deck.totalBytes)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (deck.count > 0 && deck.reviewed > 0) {
                    LinearProgressIndicator(
                        progress = { (deck.reviewed.toFloat() / deck.count).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    Text(
                        stringResource(R.string.reviewed_of, deck.reviewed, deck.count),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

private fun categoryIcon(type: DeckType): ImageVector = when (type) {
    DeckType.GIF -> Icons.Filled.Gif
    DeckType.STICKERS -> Icons.Filled.StickyNote2
    DeckType.SCREENSHOTS -> Icons.Filled.PhotoCamera
    DeckType.MEMES -> Icons.Filled.EmojiEmotions
    DeckType.DOWNLOADS -> Icons.Filled.Download
    DeckType.PORTRAITS -> Icons.Filled.Face
    DeckType.GROUPS -> Icons.Filled.Groups
    DeckType.BLURRY -> Icons.Filled.BlurOn
    else -> Icons.Filled.Category
}
