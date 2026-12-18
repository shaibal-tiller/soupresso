package com.soupresso.cashregister.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.data.cache.AppCache
import com.soupresso.cashregister.data.model.DailyRow
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class HistoryViewModel : ViewModel() {
    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _rows = MutableStateFlow<List<DailyRow>>(emptyList())
    val rows = _rows.asStateFlow()
    private val _range = MutableStateFlow("30d")
    val range = _range.asStateFlow()

    init { load() }

    fun setRange(r: String) { _range.value = r; load() }

    fun load() {
        viewModelScope.launch {
            val key = "history_${_range.value}"
            val cached = AppCache.getStale<List<DailyRow>>(key)
            if (cached != null) {
                _rows.value = cached
                _loading.value = false
                _isRefreshing.value = true
            } else {
                _loading.value = true
                _isRefreshing.value = false
            }
            _error.value = null
            try {
                val resp = ApiClient.dashboard().getDashboard(range = _range.value)
                val rows = resp.body()?.daily?.reversed() ?: emptyList()
                AppCache.put(key, rows)
                _rows.value = rows
            } catch (e: Exception) {
                if (cached == null) _error.value = "Load failed: ${e.message}"
            } finally {
                _loading.value = false
                _isRefreshing.value = false
            }
        }
    }
}

@Composable
fun HistoryScreen(onOpenDrawer: () -> Unit, vm: HistoryViewModel = viewModel()) {
    val loading by vm.loading.collectAsState()
    val isRefreshing by vm.isRefreshing.collectAsState()
    val error by vm.error.collectAsState()
    val rows by vm.rows.collectAsState()
    val range by vm.range.collectAsState()

    val workDays = rows.count { !it.isOffDay }
    val offDays = rows.count { it.isOffDay }
    val totalSales = rows.sumOf { it.totalSales }
    val avgPerDay = if (workDays > 0) totalSales / workDays else 0.0

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = "History",
                onMenuClick = onOpenDrawer,
                actions = { IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, null) } }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { pad ->
        val appCovering = LocalAppLoadingCovered.current
        if (loading && rows.isEmpty() && !appCovering) { SoupressoLoadingScreen("Flipping through the records…"); return@Scaffold }
        if (error != null) { FullScreenError(error!!) { vm.load() }; return@Scaffold }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Period filter chips
            item {
                val ranges = listOf("7d" to "7 Days", "30d" to "30 Days", "90d" to "3 Months", "all" to "All Time")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ranges.forEach { (key, label) ->
                        FilterChip(
                            selected = range == key,
                            onClick = { vm.setRange(key) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BrandGreen.copy(alpha = 0.15f),
                                selectedLabelColor = BrandGreen,
                            ),
                        )
                    }
                }
            }

            // Inline refresh indicator
            if (loading || isRefreshing) {
                item {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                        color = BrandGreen,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }

            // Stats summary card
            if (rows.isNotEmpty()) {
                item {
                    SoupressoCard {
                        CardTitle("Summary")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpiCard("Total Sales", formatTaka(totalSales), positive = true, modifier = Modifier.weight(1f))
                            KpiCard("Avg / Day", formatTaka(avgPerDay), modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpiCard("Work Days", "$workDays days", modifier = Modifier.weight(1f))
                            KpiCard("Off Days", "$offDays days 🌙", modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            if (rows.isEmpty()) {
                item { EmptyState("📋", "No entries in this period") }
            } else {
                item { SectionDivider("Daily Entries") }
                items(rows, key = { it.entryDate }) { row -> HistoryRowCard(row) }
            }
        }
    }
}

@Composable
private fun HistoryRowCard(row: DailyRow) {
    var expanded by remember { mutableStateOf(false) }
    SoupressoCard(modifier = Modifier.clickable { expanded = !expanded }) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(dateNice(row.entryDate), style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
                    if (row.isOffDay) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(appColors.borderLight)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            Text("🌙 Off", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                if (row.isOffDay) {
                    Text("No sales", color = appColors.textTertiary, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(
                        formatTaka(row.totalSales),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        color = GreenPositive,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                if (!row.isOffDay && row.cashTakenHome > 0) {
                    Text(
                        "↑ ${formatTaka(row.cashTakenHome)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = BrandGold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text("taken home", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                }
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    null,
                    tint = appColors.textTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (expanded && !row.isOffDay) {
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = appColors.borderLight)
            Spacer(Modifier.height(8.dp))
            CalcRow("Sales", row.totalSales, isResult = true, isPositive = true)
            CalcRow("Bazar Cost", row.bazarActualCost)
            CalcRow("Cash Taken Home", row.cashTakenHome, isPositive = row.cashTakenHome >= 0)
        }
    }
}
