package com.soupresso.cashregister.ui.entry

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class EntryListUiState(
    val loading: Boolean = true,
    val isRefreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val entries: List<DailyEntry> = emptyList(),
    val daysBack: Int = 14,       // how many calendar days we've fetched so far
    val hasMore: Boolean = true,  // whether there might be older days to load
)

class EntryListViewModel : ViewModel() {
    private val _state = MutableStateFlow(EntryListUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            val days = _state.value.daysBack
            val key = "entries_${days}d"
            val cached = AppCache.getStale<List<DailyEntry>>(key)
            if (cached != null) {
                _state.update { it.copy(loading = false, isRefreshing = true, entries = cached) }
            } else {
                _state.update { it.copy(loading = true, error = null) }
            }
            try {
                val today = todayStr()
                val from = shiftDateStr(today, -(days - 1).toLong())
                val resp = ApiClient.entries().getEntries(from, today)
                val entries = (resp.body()?.entries ?: emptyList())
                    .map { it.copy(entryDate = normalizeDateStr(it.entryDate)) }
                    .sortedByDescending { it.entryDate }
                AppCache.put(key, entries)
                _state.update { it.copy(loading = false, isRefreshing = false, entries = entries, error = null) }
            } catch (e: Exception) {
                if (cached == null) _state.update { it.copy(loading = false, error = e.message) }
                else _state.update { it.copy(loading = false, isRefreshing = false) }
            }
        }
    }

    fun loadMore() {
        val newDays = _state.value.daysBack + 14
        _state.update { it.copy(daysBack = newDays, loadingMore = true) }
        viewModelScope.launch {
            try {
                val today = todayStr()
                val from = shiftDateStr(today, -(newDays - 1).toLong())
                val resp = ApiClient.entries().getEntries(from, today)
                val entries = (resp.body()?.entries ?: emptyList())
                    .map { it.copy(entryDate = normalizeDateStr(it.entryDate)) }
                    .sortedByDescending { it.entryDate }
                AppCache.put("entries_${newDays}d", entries)
                // If the new batch didn't add any older entries, we've reached the end
                val prevOldest = _state.value.entries.lastOrNull()?.entryDate
                val newOldest = entries.lastOrNull()?.entryDate
                val hasMore = newOldest != null && newOldest != prevOldest
                _state.update { it.copy(entries = entries, loadingMore = false, hasMore = hasMore) }
            } catch (e: Exception) {
                _state.update { it.copy(loadingMore = false) }
            }
        }
    }

    fun invalidate() { AppCache.invalidatePrefix("entries_") }
}

enum class EntryMode { ADD, EDIT, VIEW }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryListScreen(
    onOpenDrawer: () -> Unit,
    onNavigateToForm: (date: String, mode: EntryMode) -> Unit,
    vm: EntryListViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    val today = remember { todayStr() }
    val appCovering = LocalAppLoadingCovered.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val appColors = LocalAppColors.current

    // Prefetch first 10 days into EntryViewModel cache (shared ViewModel instance)
    val entryVm: EntryViewModel = viewModel()
    LaunchedEffect(state.entries) {
        state.entries.take(10).forEach { entry ->
            entryVm.prefetchInBackground(entry.entryDate)
        }
    }

    // Build display list: today always first even if no entry
    val existingDates = state.entries.map { it.entryDate }.toSet()
    val allDates = buildList {
        if (!existingDates.contains(today)) add(today)
        addAll(state.entries.map { it.entryDate })
    }.distinct()

    // Pagination: start with 10, grow as user loads more
    var visibleCount by remember { mutableStateOf(10) }
    val displayDates = allDates.take(visibleCount)
    val canShowMore = visibleCount < allDates.size
    val canFetchMore = !canShowMore && state.hasMore

    // Show goto-top FAB when scrolled past 2 items
    val showGoToTop by remember { derivedStateOf { listState.firstVisibleItemIndex >= 2 } }

    Scaffold(
        topBar = {
            SoupressoTopBar(title = "Daily Entry", onMenuClick = onOpenDrawer,
                actions = { IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, null) } })
        },
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            AnimatedVisibility(
                visible = showGoToTop,
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut(),
            ) {
                SmallFloatingActionButton(
                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    contentColor = BrandGreen,
                    elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, "Scroll to top", modifier = Modifier.size(20.dp))
                }
            }
        },
        floatingActionButtonPosition = FabPosition.End,
    ) { pad ->
        if (state.loading && state.entries.isEmpty() && !appCovering) {
            SoupressoLoadingScreen("Loading recent entries…")
            return@Scaffold
        }
        if (state.error != null) {
            FullScreenError(state.error!!) { vm.load() }
            return@Scaffold
        }
        if (state.loading || state.isRefreshing) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = BrandGreen, trackColor = BrandGreen.copy(alpha = 0.12f))
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(displayDates) { date ->
                val entry = state.entries.find { it.entryDate == date }
                val editable = isEntryEditable(date, today)
                EntryListRow(
                    date = date,
                    today = today,
                    entry = entry,
                    editable = editable,
                    onClick = { onNavigateToForm(date, if (entry == null || editable) EntryMode.EDIT else EntryMode.VIEW) },
                    onViewClick = { onNavigateToForm(date, EntryMode.VIEW) },
                )
            }

            // Load-more / fetch-more footer
            item {
                Spacer(Modifier.height(4.dp))
                when {
                    canShowMore -> OutlinedButton(
                        onClick = { visibleCount += 14 },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textSecondary),
                    ) {
                        Icon(Icons.Default.ExpandMore, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Show older days", style = MaterialTheme.typography.labelMedium)
                    }
                    canFetchMore -> OutlinedButton(
                        onClick = { vm.loadMore(); visibleCount += 14 },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.loadingMore,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textSecondary),
                    ) {
                        if (state.loadingMore) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = BrandGreen)
                            Spacer(Modifier.width(8.dp))
                        } else {
                            Icon(Icons.Default.ExpandMore, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("Load older days", style = MaterialTheme.typography.labelMedium)
                    }
                    else -> Text(
                        "All entries loaded",
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.textTertiary,
                        modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun EntryListRow(
    date: String,
    today: String,
    entry: DailyEntry?,
    editable: Boolean,
    onClick: () -> Unit,
    onViewClick: () -> Unit = onClick,
) {
    val colors = LocalAppColors.current
    val isToday = date == today
    val isOffDay = entry?.isOffDay == true

    SoupressoCard(
        modifier = Modifier.clickable(onClick = onClick),
        containerColor = if (isOffDay) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Date label column
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (isToday) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(BrandGreen)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text("TODAY", style = MaterialTheme.typography.labelSmall, color = androidx.compose.ui.graphics.Color.White, fontSize = 10.sp)
                        }
                    }
                    Text(
                        dateNice(date),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.SemiBold,
                        color = colors.textPrimary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                when {
                    entry == null -> Text("No entry yet", style = MaterialTheme.typography.bodySmall, color = colors.textTertiary)
                    entry.isOffDay -> Text("Off day", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    else -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            formatTaka(entry.totalSales),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = GreenPositive,
                        )
                        Text("Home: ${formatTaka(entry.cashTakenHome)}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    }
                }
            }

            // Action button(s)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    entry == null && editable -> Button(
                        onClick = onClick,
                        colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add", style = MaterialTheme.typography.labelMedium)
                    }
                    entry != null && editable -> {
                        // Both View and Edit buttons for editable existing entries
                        TextButton(
                            onClick = { onViewClick() },
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.textSecondary),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Default.Visibility, null, modifier = Modifier.size(16.dp))
                        }
                        OutlinedButton(
                            onClick = onClick,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandGreen),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Default.Edit, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Edit", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    entry != null -> TextButton(
                        onClick = onClick,
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.textSecondary),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Default.Visibility, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("View", style = MaterialTheme.typography.labelMedium)
                    }
                    // entry == null && !editable → nothing (old entry with no data)
                }
            }
        }
    }
}
