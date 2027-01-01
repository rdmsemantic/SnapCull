package com.snapcull.app.ui.stats

import android.app.Application
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.annotation.StringRes
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.snapcull.app.R
import com.snapcull.app.SnapCullApplication
import com.snapcull.app.data.db.DailyStatsEntity
import com.snapcull.app.util.formatBytes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.text.DateFormatSymbols
import java.time.temporal.TemporalAdjusters

enum class StatsPeriod(@StringRes val labelRes: Int) { WEEK(R.string.stats_period_week), MONTH(R.string.stats_period_month), YEAR(R.string.stats_period_year) }
enum class StatsMetric(@StringRes val labelRes: Int) { REVIEWED(R.string.stats_metric_reviewed), DELETED(R.string.stats_metric_deleted), SPACE(R.string.stats_metric_space) }

class StatsViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = getApplication<SnapCullApplication>().database.mediaDao()

    data class UiState(
        val loading: Boolean = true,
        val freedBytes: Long = 0L,
        val deletedCount: Int = 0,
        val reviewedCount: Int = 0,
        val daily: List<DailyStatsEntity> = emptyList(),
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    fun refresh() {
        viewModelScope.launch {
            val totals = runCatching { dao.stats() }.getOrNull()
            val reviewed = runCatching { dao.totalReviewed() }.getOrDefault(0)
            val from = LocalDate.now().minusDays(400).toEpochDay()
            val daily = runCatching { dao.dailySince(from) }.getOrDefault(emptyList())
            _state.value = UiState(
                loading = false,
                freedBytes = totals?.freedBytes ?: 0L,
                deletedCount = totals?.deletedCount ?: 0,
                reviewedCount = reviewed,
                daily = daily,
            )
        }
    }
}

private data class Bucket(val label: String, val value: Float, val showLabel: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(onBack: () -> Unit) {
    val vm: StatsViewModel = viewModel()
    LaunchedEffect(Unit) { vm.refresh() }
    val state by vm.state.collectAsState()

    var period by remember { mutableStateOf(StatsPeriod.WEEK) }
    var metric by remember { mutableStateOf(StatsMetric.REVIEWED) }
    val weekStartsOnMonday by (LocalContext.current.applicationContext as SnapCullApplication)
        .settings.weekStartsOnMonday.collectAsState()
    val locale = LocalConfiguration.current.locales[0]
    val shortMonths = remember(locale) { DateFormatSymbols.getInstance(locale).shortMonths }

    val buckets = remember(period, metric, state.daily, weekStartsOnMonday, shortMonths) {
        buildBuckets(state.daily, period, metric, weekStartsOnMonday, shortMonths)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stats_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { inner ->
        if (state.loading) {
            Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            ) {
                // Totales
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TotalCard(stringResource(R.string.stats_total_freed), formatBytes(state.freedBytes), Modifier.weight(1f))
                    TotalCard(stringResource(R.string.stats_metric_deleted), "${state.deletedCount}", Modifier.weight(1f))
                    TotalCard(stringResource(R.string.stats_metric_reviewed), "${state.reviewedCount}", Modifier.weight(1f))
                }

                Spacer(Modifier.height(20.dp))

                Text(stringResource(R.string.stats_evolution), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in StatsPeriod.entries) {
                        FilterChip(
                            selected = period == p,
                            onClick = { period = p },
                            label = { Text(stringResource(p.labelRes)) },
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in StatsMetric.entries) {
                        FilterChip(
                            selected = metric == m,
                            onClick = { metric = m },
                            label = { Text(stringResource(m.labelRes)) },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        BarChart(buckets = buckets, metric = metric)
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.stats_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TotalCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun buildBuckets(
    daily: List<DailyStatsEntity>,
    period: StatsPeriod,
    metric: StatsMetric,
    weekStartsOnMonday: Boolean,
    shortMonths: Array<String>,
): List<Bucket> {
    val byDay = daily.associateBy { it.day }
    val today = LocalDate.now()

    fun dayValue(date: LocalDate): Float {
        val e = byDay[date.toEpochDay()] ?: return 0f
        return when (metric) {
            StatsMetric.REVIEWED -> e.reviewed.toFloat()
            StatsMetric.DELETED -> e.deleted.toFloat()
            StatsMetric.SPACE -> e.freedBytes / (1024f * 1024f)
        }
    }

    return when (period) {
        StatsPeriod.WEEK -> {
            val firstDay = if (weekStartsOnMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
            val start = today.with(TemporalAdjusters.previousOrSame(firstDay))
            (0L..6L).map { offset ->
                val d = start.plusDays(offset)
                Bucket(d.dayOfMonth.toString(), dayValue(d), true)
            }
        }
        StatsPeriod.MONTH -> (29 downTo 0).mapIndexed { idx, offset ->
            val d = today.minusDays(offset.toLong())
            Bucket(d.dayOfMonth.toString(), dayValue(d), idx % 6 == 0 || idx == 29)
        }
        StatsPeriod.YEAR -> (11 downTo 0).map { offset ->
            val first = today.withDayOfMonth(1).minusMonths(offset.toLong())
            val y = first.year
            val m = first.monthValue
            val sum = daily
                .filter {
                    val d = LocalDate.ofEpochDay(it.day)
                    d.year == y && d.monthValue == m
                }
                .sumOf { e ->
                    when (metric) {
                        StatsMetric.REVIEWED -> e.reviewed.toDouble()
                        StatsMetric.DELETED -> e.deleted.toDouble()
                        StatsMetric.SPACE -> e.freedBytes / (1024.0 * 1024.0)
                    }
                }
                .toFloat()
            Bucket(shortMonths.getOrElse(m - 1) { "" }, sum, true)
        }
    }
}

@Composable
private fun BarChart(buckets: List<Bucket>, metric: StatsMetric) {
    val maxValue = buckets.maxOfOrNull { it.value } ?: 0f
    val barColor = MaterialTheme.colorScheme.primary

    if (maxValue <= 0f) {
        Box(
            modifier = Modifier.fillMaxWidth().height(160.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.stats_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val maxLabel = when (metric) {
        StatsMetric.SPACE -> stringResource(R.string.stats_mb_format, maxValue)
        else -> maxValue.toInt().toString()
    }
    Text(
        stringResource(R.string.stats_max, maxLabel),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))

    Canvas(modifier = Modifier.fillMaxWidth().height(180.dp)) {
        val n = buckets.size
        if (n == 0) return@Canvas
        val gap = 4.dp.toPx()
        val barW = ((size.width - gap * (n + 1)) / n).coerceAtLeast(1f)
        val hMax = size.height - 4.dp.toPx()
        for (i in buckets.indices) {
            val v = buckets[i].value
            if (v <= 0f) continue
            val h = (v / maxValue) * hMax
            val left = gap + i * (barW + gap)
            drawRoundRect(
                color = barColor,
                topLeft = Offset(left, size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(4f, 4f),
            )
        }
    }

    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth()) {
        for (b in buckets) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (b.showLabel) {
                    Text(
                        b.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
