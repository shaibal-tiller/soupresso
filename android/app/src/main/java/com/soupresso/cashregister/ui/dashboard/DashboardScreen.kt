package com.soupresso.cashregister.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.data.cache.AppCache
import com.soupresso.cashregister.data.model.*
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.components.LocalAppLoadingCovered
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class PeriodOption(val label: String, val apiValue: String)

val PERIOD_OPTIONS = listOf(
    PeriodOption("7 days", "7d"),
    PeriodOption("14 days", "14d"),
    PeriodOption("30 days", "30d"),
    PeriodOption("This month", "month"),
    PeriodOption("All time", "all"),
)

class DashboardViewModel : ViewModel() {
    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()
    private val _data = MutableStateFlow<DashboardResponse?>(null)
    val data = _data.asStateFlow()
    private val _range = MutableStateFlow("month")
    val range = _range.asStateFlow()
    private var loadJob: Job? = null
    private var requestSeq = 0

    init { load() }

    fun setRange(r: String) { _range.value = r; load() }

    fun load() {
        // Cancel any in-flight load so a slow response for a previously
        // selected range can never overwrite the newly selected range's data.
        loadJob?.cancel()
        val seq = ++requestSeq
        loadJob = viewModelScope.launch {
            val requestedRange = _range.value
            val key = "dashboard_${requestedRange}"
            val cached = AppCache.getStale<DashboardResponse>(key)
            if (cached != null) {
                _data.value = cached
                _loading.value = false
                _isRefreshing.value = true
            } else {
                _loading.value = true
                _isRefreshing.value = false
            }
            _error.value = null
            _notice.value = null
            try {
                val resp = ApiClient.dashboard().getDashboard(range = requestedRange)
                if (seq != requestSeq) return@launch
                if (!resp.isSuccessful) throw Exception("HTTP ${resp.code()}")
                val body = resp.body()
                if (body != null) AppCache.put(key, body)
                _data.value = body
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seq != requestSeq) return@launch
                if (cached == null) _error.value = "Load failed: ${e.message}"
                else _notice.value = "Could not refresh — showing saved numbers"
            } finally {
                if (seq == requestSeq) {
                    _loading.value = false
                    _isRefreshing.value = false
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(onOpenDrawer: () -> Unit, vm: DashboardViewModel = viewModel()) {
    val loading by vm.loading.collectAsState()
    val isRefreshing by vm.isRefreshing.collectAsState()
    val error by vm.error.collectAsState()
    val notice by vm.notice.collectAsState()
    val data by vm.data.collectAsState()
    val range by vm.range.collectAsState()

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = "Dashboard",
                onMenuClick = onOpenDrawer,
                actions = { IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, null) } }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { pad ->
        val appCovering = LocalAppLoadingCovered.current
        if (loading && data == null && !appCovering) { SoupressoLoadingScreen("Crunching the numbers…"); return@Scaffold }
        if (error != null) { FullScreenError(error!!) { vm.load() }; return@Scaffold }
        if (loading || isRefreshing) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = BrandGreen, trackColor = BrandGreen.copy(alpha = 0.12f)) }
        LazyColumn(
                modifier = Modifier.fillMaxSize().padding(pad),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (notice != null) {
                    item {
                        Text(
                            notice!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = appColors.textSecondary,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                    }
                }
                // Period filter buttons
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        PERIOD_OPTIONS.forEach { opt ->
                            val selected = opt.apiValue == range
                            FilterChip(
                                selected = selected,
                                onClick = { vm.setRange(opt.apiValue) },
                                label = { Text(opt.label, style = MaterialTheme.typography.labelMedium) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BrandGreen,
                                    selectedLabelColor = androidx.compose.ui.graphics.Color.White,
                                ),
                            )
                        }
                    }
                }
                // Stat cards 2-column grid
                data?.summary?.let { summary ->
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                KpiCard("TOTAL SALES", formatTaka(summary.totalSales), positive = true, modifier = Modifier.weight(1f))
                                KpiCard("AVG DAILY", formatTaka(summary.avgDailySales), modifier = Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                KpiCard("TOTAL EXPENSE", formatTaka(summary.totalExpense), positive = false, modifier = Modifier.weight(1f))
                                KpiCard("TAKEN HOME", formatTaka(summary.totalTakeHome), positive = summary.totalTakeHome >= 0, modifier = Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                KpiCard("DAYS RECORDED", summary.daysRecorded.toString(), modifier = Modifier.weight(1f))
                                summary.bestDay?.let { best ->
                                    KpiCard("BEST DAY", formatTaka(best.totalSales), positive = true, modifier = Modifier.weight(1f))
                                } ?: Box(Modifier.weight(1f))
                            }
                        }
                    }
                }
                // Most recent entry
                data?.mostRecent?.let { recent ->
                    item {
                        SoupressoCard {
                            CardTitle("Last recorded — ${dateShort(recent.entryDate)}")
                            CalcRow("Sales", recent.totalSales, isResult = true, isPositive = true)
                            CalcRow("Bazar Cost", recent.bazarActualCost)
                            CalcRow("Take Home", recent.cashTakenHome, isPositive = recent.cashTakenHome >= 0)
                        }
                    }
                }
                // Daily breakdown
                val daily = data?.daily ?: emptyList()
                if (daily.isNotEmpty()) {
                    item { SectionDivider("Daily Breakdown") }
                    items(daily.takeLast(14).reversed()) { row ->
                        DailyRowCard(row)
                    }
                }
            }
    }
}

@Composable
private fun DailyRowCard(row: DailyRow) {
    SoupressoCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(dateShort(row.entryDate), style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
                if (row.isOffDay) Text("Off day", style = MaterialTheme.typography.bodySmall, color = appColors.textTertiary)
                else Text(formatTaka(row.totalSales), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = GreenPositive)
            }
            if (!row.isOffDay) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("Bazar: ${formatTaka(row.bazarActualCost)}", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                    Text("Home: ${formatTaka(row.cashTakenHome)}", style = MaterialTheme.typography.bodySmall, color = if (row.cashTakenHome >= 0) GreenPositive else RedNegative)
                }
            }
        }
    }
}
