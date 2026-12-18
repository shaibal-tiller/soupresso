package com.soupresso.cashregister.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.data.cache.AppCache
import com.soupresso.cashregister.data.model.DailyEntry
import com.soupresso.cashregister.data.model.DashboardResponse
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalTime

private data class HomeCached(
    val entries: List<DailyEntry>,
    val weeklySummary: DashboardResponse?,
)

data class HomeUiState(
    val loading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val todayEntry: DailyEntry? = null,
    val todayLoaded: Boolean = false,
    val recentEntries: List<DailyEntry> = emptyList(),
    val weeklySummary: DashboardResponse? = null,
)

class HomeViewModel : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            val key = "home_data"
            val cached = AppCache.getStale<HomeCached>(key)
            if (cached != null) {
                val today = todayStr()
                _state.update { it.copy(
                    loading = false, isRefreshing = true,
                    todayEntry = cached.entries.find { e -> e.entryDate == today },
                    todayLoaded = true,
                    recentEntries = cached.entries.filter { e -> e.entryDate != today }.take(5),
                    weeklySummary = cached.weeklySummary,
                ) }
            } else {
                _state.update { it.copy(loading = true, error = null) }
            }
            try {
                val today = todayStr()
                val from = shiftDateStr(today, -6)
                val entriesDeferred = async { ApiClient.entries().getEntries(from, today) }
                val dashDeferred    = async { ApiClient.dashboard().getDashboard(range = "7d") }

                val entries = (entriesDeferred.await().body()?.entries ?: emptyList())
                    .map { it.copy(entryDate = normalizeDateStr(it.entryDate)) }
                    .sortedByDescending { it.entryDate }
                val dash = dashDeferred.await().body()

                AppCache.put(key, HomeCached(entries, dash))
                _state.update { it.copy(
                    loading = false, isRefreshing = false, error = null,
                    todayEntry = entries.find { e -> e.entryDate == today },
                    todayLoaded = true,
                    recentEntries = entries.filter { e -> e.entryDate != today }.take(5),
                    weeklySummary = dash,
                ) }
            } catch (e: Exception) {
                if (cached == null) _state.update { it.copy(loading = false, error = e.message) }
                else _state.update { it.copy(loading = false, isRefreshing = false) }
            }
        }
    }
}

private fun greeting(): String = when (LocalTime.now().hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToTab: (Int) -> Unit,     // 1=Entry, 2=Dashboard, 3=Cash, 4=Tally
    onNavigateToOverlay: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    vm: HomeViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    val appCovering = LocalAppLoadingCovered.current
    val colors = LocalAppColors.current
    val today = remember { todayStr() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            greeting(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )
                        Text(
                            "Soupresso",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = BrandGreen,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Default.Menu, null, tint = colors.textPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, null, tint = colors.textSecondary) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        if (state.loading && !state.todayLoaded && !appCovering) {
            SoupressoLoadingScreen("Setting up your workstation…")
            return@Scaffold
        }

        if (state.loading || state.isRefreshing) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = BrandGreen, trackColor = BrandGreen.copy(alpha = 0.12f))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Hero card — today's status
            item {
                TodayHeroCard(
                    today = today,
                    entry = state.todayEntry,
                    onAddEntry = { onNavigateToTab(1) },
                    onEditEntry = { onNavigateToTab(1) },
                )
            }

            // Weekly summary chips
            state.weeklySummary?.summary?.let { summary ->
                item {
                    SoupressoCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            SummaryChip("7-day sales", formatTaka(summary.totalSales), GreenPositive)
                            SummaryChip("Avg / day", formatTaka(summary.avgDailySales), colors.textPrimary)
                            SummaryChip("Expenses", formatTaka(summary.totalExpense), RedNegative)
                        }
                    }
                }
            }

            // Quick actions grid
            item {
                Text("QUICK ACTIONS", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary, letterSpacing = 1.5.sp)
                Spacer(Modifier.height(8.dp))
                QuickActionsGrid(onNavigateToTab = onNavigateToTab, onNavigateToOverlay = onNavigateToOverlay)
            }

            // Recent entries
            if (state.recentEntries.isNotEmpty()) {
                item {
                    Text("RECENT ENTRIES", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary, letterSpacing = 1.5.sp)
                }
                items(count = state.recentEntries.size) { i ->
                    val e = state.recentEntries[i]
                    RecentEntryRow(e)
                }
            }
        }
    }
}

@Composable
private fun TodayHeroCard(today: String, entry: DailyEntry?, onAddEntry: () -> Unit, onEditEntry: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(BrandGreen, BrandGreenLight)))
            .padding(20.dp),
    ) {
        Column {
            Text(
                "Today · ${dateNice(today)}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.8f),
            )
            Spacer(Modifier.height(8.dp))
            when {
                entry == null -> {
                    Text("No entry yet", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onAddEntry,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = BrandGreen),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add today's entry", style = MaterialTheme.typography.labelLarge)
                    }
                }
                entry.isOffDay -> {
                    Text("Off day", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
                }
                else -> {
                    Text(
                        formatTaka(entry.totalSales),
                        style = MaterialTheme.typography.headlineLarge.copy(fontSize = 32.sp),
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = Color.White,
                    )
                    Text("in sales today", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        HeroStatPill("Home", formatTaka(entry.cashTakenHome))
                        HeroStatPill("Bazar", formatTaka(entry.bazarActualCost))
                    }
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = onEditEntry,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit entry", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStatPill(label: String, value: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.18f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f), fontSize = 10.sp)
            Text(value, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = Color.White, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SummaryChip(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = valueColor)
        Text(label, style = MaterialTheme.typography.bodySmall, color = LocalAppColors.current.textTertiary)
    }
}

private data class QuickAction(val label: String, val icon: ImageVector, val action: () -> Unit)

@Composable
private fun QuickActionsGrid(onNavigateToTab: (Int) -> Unit, onNavigateToOverlay: (String) -> Unit) {
    val colors = LocalAppColors.current
    val actions = listOf(
        QuickAction("Entry",       Icons.Default.Assignment)    { onNavigateToTab(1) },
        QuickAction("Dashboard",   Icons.Default.BarChart)      { onNavigateToTab(2) },
        QuickAction("Cash",        Icons.Default.AccountBalance) { onNavigateToTab(3) },
        QuickAction("Expenses",    Icons.Default.ShoppingCart)  { onNavigateToOverlay("expenses") },
        QuickAction("History",     Icons.Default.Receipt)       { onNavigateToOverlay("history") },
        QuickAction("Investments", Icons.Default.TrendingUp)    { onNavigateToOverlay("investments") },
        QuickAction("Bazar",       Icons.Default.MenuBook)      { onNavigateToOverlay("bazar_items") },
        QuickAction("Products",    Icons.Default.Inventory)     { onNavigateToOverlay("products") },
    )
    val rows = actions.chunked(4)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { action ->
                    SoupressoCard(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { action.action() },
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(BrandGreen.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(action.icon, null, tint = BrandGreen, modifier = Modifier.size(18.dp))
                            }
                            Text(action.label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, fontSize = 11.sp)
                        }
                    }
                }
                // fill remaining slots in the last row
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RecentEntryRow(entry: DailyEntry) {
    val colors = LocalAppColors.current
    SoupressoCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(dateNice(entry.entryDate), style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                if (entry.isOffDay) {
                    Text("Off day", style = MaterialTheme.typography.bodySmall, color = colors.textTertiary)
                } else {
                    Text("Home: ${formatTaka(entry.cashTakenHome)}", style = MaterialTheme.typography.bodySmall, color = colors.textTertiary)
                }
            }
            if (!entry.isOffDay) {
                Text(
                    formatTaka(entry.totalSales),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = GreenPositive,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}
