package com.soupresso.cashregister.ui.expenses

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.data.cache.AppCache
import com.soupresso.cashregister.data.model.ExpenseRow
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

private fun typeLabel(t: String?) = when (t?.lowercase()) {
    "cost_of_goods", "cog" -> "Cost of Goods"
    "overhead" -> "Overhead"
    "operational" -> "Operational"
    else -> "Other"
}

@Composable
private fun typeColor(t: String?): Color = when (t?.lowercase()) {
    "cost_of_goods", "cog" -> RedNegative
    "overhead" -> AmberWarn
    "operational" -> BrandGreen
    else -> appColors.textTertiary
}

class ExpensesViewModel : ViewModel() {
    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _expenses = MutableStateFlow<List<ExpenseRow>>(emptyList())
    val expenses = _expenses.asStateFlow()
    private val _total = MutableStateFlow(0.0)
    val total = _total.asStateFlow()
    private val _range = MutableStateFlow("30d")
    val range = _range.asStateFlow()

    init { load() }

    fun setRange(r: String) { _range.value = r; load() }

    fun load() {
        viewModelScope.launch {
            val key = "expenses_${_range.value}"
            val cached = AppCache.getStale<Pair<List<ExpenseRow>, Double>>(key)
            if (cached != null) {
                _expenses.value = cached.first
                _total.value = cached.second
                _loading.value = false
                _isRefreshing.value = true
            } else {
                _loading.value = true
                _isRefreshing.value = false
            }
            _error.value = null
            try {
                val resp = ApiClient.expenses().getExpenses(range = _range.value)
                val body = resp.body()
                val rows = body?.lines ?: emptyList()
                val tot = rows.sumOf { it.lineTotal }
                AppCache.put(key, Pair(rows, tot))
                _expenses.value = rows
                _total.value = tot
            } catch (e: Exception) {
                if (cached == null) _error.value = "Load failed: ${e.message}"
            } finally {
                _loading.value = false
                _isRefreshing.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(onOpenDrawer: () -> Unit, vm: ExpensesViewModel = viewModel()) {
    val loading by vm.loading.collectAsState()
    val isRefreshing by vm.isRefreshing.collectAsState()
    val error by vm.error.collectAsState()
    val expenses by vm.expenses.collectAsState()
    val total by vm.total.collectAsState()
    val range by vm.range.collectAsState()
    var tab by remember { mutableStateOf(0) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = "Expenses",
                onMenuClick = onOpenDrawer,
                actions = { IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, null) } },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val appCovering = LocalAppLoadingCovered.current
        if (loading && expenses.isEmpty() && !appCovering) {
            SoupressoLoadingScreen("Reviewing the costs…")
            return@Scaffold
        }
        if (error != null) {
            FullScreenError(error!!) { vm.load() }
            return@Scaffold
        }
        if (loading || isRefreshing) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = BrandGreen, trackColor = BrandGreen.copy(alpha = 0.12f))
        }

        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Period filter chips
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "7d" to "7 days",
                        "14d" to "14 days",
                        "30d" to "30 days",
                        "month" to "This month",
                        "all" to "All time",
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = range == key,
                            onClick = { vm.setRange(key) },
                            label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BrandGreen,
                                selectedLabelColor = Color.White,
                            ),
                        )
                    }
                }
            }

            if (expenses.isEmpty()) {
                item { EmptyState("🛒", "No expenses", "Bazar costs for the selected period") }
                return@LazyColumn
            }

            // KPI summary cards row
            item {
                val byType = expenses.groupBy { typeLabel(it.expenseType) }
                val typeOrder = listOf("Cost of Goods", "Overhead", "Operational", "Other")
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = BrandGreen),
                        elevation = CardDefaults.cardElevation(0.dp),
                        modifier = Modifier.width(130.dp),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("TOTAL", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                            Spacer(Modifier.height(4.dp))
                            Text(formatTaka(total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Color.White)
                        }
                    }
                    typeOrder.forEach { typeName ->
                        val rows = byType[typeName] ?: return@forEach
                        val typeTotal = rows.sumOf { it.lineTotal }
                        val pct = if (total > 0) (typeTotal / total * 100).toInt() else 0
                        val color = typeColor(rows.firstOrNull()?.expenseType)
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(1.dp),
                            modifier = Modifier.width(130.dp),
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(typeName.uppercase(), style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, maxLines = 1)
                                Spacer(Modifier.height(4.dp))
                                Text(formatTaka(typeTotal), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = color)
                                Text("$pct%", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                            }
                        }
                    }
                }
            }

            // Stacked bar breakdown
            item {
                val byType = expenses.groupBy { typeLabel(it.expenseType) }
                val typeOrder = listOf("Cost of Goods", "Overhead", "Operational", "Other")
                SoupressoCard {
                    CardTitle("Breakdown")
                    Row(
                        Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(6.dp)),
                    ) {
                        typeOrder.forEach { typeName ->
                            val rows = byType[typeName]
                            if (rows != null && total > 0) {
                                val frac = (rows.sumOf { it.lineTotal } / total).toFloat()
                                Box(Modifier.fillMaxHeight().weight(frac).background(typeColor(rows.firstOrNull()?.expenseType)))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        typeOrder.forEach { typeName ->
                            val rows = byType[typeName]
                            if (rows != null) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(typeColor(rows.firstOrNull()?.expenseType)))
                                    Text(typeName, style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                                }
                            }
                        }
                    }
                }
            }

            // View tabs
            item {
                TabRow(
                    selectedTabIndex = tab,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = BrandGreen,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)),
                ) {
                    listOf("By Category", "By Item", "By Day").forEachIndexed { i, label ->
                        Tab(
                            selected = tab == i,
                            onClick = { tab = i },
                            text = { Text(label, style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
            }

            when (tab) {
                0 -> {
                    // By Category
                    val grouped = expenses.groupBy { it.category ?: "Uncategorized" }
                        .entries.sortedByDescending { (_, rows) -> rows.sumOf { it.lineTotal } }
                    items(grouped, key = { (cat, _) -> "cat_$cat" }) { (cat, rows) ->
                        val catTotal = rows.sumOf { it.lineTotal }
                        val frac = if (total > 0) (catTotal / total).toFloat() else 0f
                        SoupressoCard(onClick = { selectedCategory = cat }) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(cat, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text("${rows.size} items", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                                }
                                Text(formatTaka(catTotal), color = RedNegative, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            }
                            Spacer(Modifier.height(6.dp))
                            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(appColors.borderLight)) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(frac).clip(RoundedCornerShape(3.dp)).background(RedNegative))
                            }
                        }
                    }
                }

                1 -> {
                    // By Item
                    val grouped = expenses.groupBy { it.date }
                    grouped.entries.sortedByDescending { it.key }.forEach { (date, rows) ->
                        item(key = "byitem_hdr_$date") { SectionDivider(dateShort(date)) }
                        items(rows, key = { "${date}_${it.name}_${it.lineTotal}_${rows.indexOf(it)}" }) { row ->
                            SoupressoCard {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(row.name, style = MaterialTheme.typography.bodyMedium)
                                        if (row.unit != null && (row.quantity ?: 0.0) != 0.0) {
                                            Text("${row.quantity} ${row.unit}", style = MaterialTheme.typography.bodySmall, color = appColors.textTertiary)
                                        }
                                        if (row.category != null) {
                                            Text(row.category, style = MaterialTheme.typography.labelSmall, color = BrandGold)
                                        }
                                    }
                                    Text(formatTaka(row.lineTotal), color = RedNegative, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }

                2 -> {
                    // By Day
                    val grouped = expenses.groupBy { it.date }
                    items(grouped.entries.sortedByDescending { it.key }, key = { (date, _) -> "byday_$date" }) { (date, rows) ->
                        val dayTotal = rows.sumOf { it.lineTotal }
                        SoupressoCard {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(dateShort(date), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text("${rows.size} items", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                                }
                                Text(formatTaka(dayTotal), color = RedNegative, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }

        // Category detail bottom sheet
        selectedCategory?.let { cat ->
            val catRows = expenses.filter { it.category == cat }.sortedByDescending { it.lineTotal }
            val catTotal = catRows.sumOf { it.lineTotal }
            ModalBottomSheet(
                onDismissRequest = { selectedCategory = null },
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    Modifier
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 32.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(cat, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("${catRows.size} items", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                        }
                        Text(
                            formatTaka(catTotal),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = RedNegative,
                        )
                    }
                    HorizontalDivider(color = appColors.borderLight)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text("ITEM", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                        Text("QTY", Modifier.width(72.dp), style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                        Text(
                            "TOTAL",
                            Modifier.width(80.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = appColors.textTertiary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                        )
                    }
                    HorizontalDivider(color = appColors.borderLight)
                    catRows.forEach { row ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(row.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            val qty = row.quantity ?: 0.0
                            val qtyText = when {
                                qty > 0 && row.unit != null -> "${qty.toInt()} ${row.unit}"
                                qty > 0 -> qty.toInt().toString()
                                else -> "—"
                            }
                            Text(qtyText, Modifier.width(72.dp), style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                            Text(
                                formatTaka(row.lineTotal),
                                Modifier.width(80.dp),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = RedNegative,
                                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                            )
                        }
                        HorizontalDivider(color = appColors.borderLight.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }
}
