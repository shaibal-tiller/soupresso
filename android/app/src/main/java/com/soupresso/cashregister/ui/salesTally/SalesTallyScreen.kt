package com.soupresso.cashregister.ui.salesTally

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.data.cache.AppCache
import com.soupresso.cashregister.data.model.*
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.products.ProductsViewModel
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// ── ViewModel ─────────────────────────────────────────────────────────────────

data class TallyUiState(
    val loading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val date: String = todayStr(),
    val items: List<TallyItem> = emptyList(),
    val computedTotal: Double = 0.0,
    val hasCashEntry: Boolean = false,
    val actualSales: Double? = null,
    val variance: Double? = null,
    val reconcileStatus: String? = null,
    val batchQty: Map<Int, Int> = emptyMap(),
    val savingEntry: Boolean = false,
    val actionOk: String? = null,
    val actionError: String? = null,
)

class SalesTallyViewModel : ViewModel() {
    private val _state = MutableStateFlow(TallyUiState())
    val state = _state.asStateFlow()

    init { load() }

    fun setDate(d: String) {
        _state.update { it.copy(date = d, batchQty = emptyMap()) }
        load()
    }

    fun load() {
        viewModelScope.launch {
            val date = _state.value.date
            val key = "tally_$date"
            val cached = AppCache.getStale<SalesTallyResponse>(key)
            if (cached != null) {
                _state.update { it.copy(
                    loading = false, isRefreshing = true,
                    items = cached.items, computedTotal = cached.computedTotal,
                    hasCashEntry = cached.hasCashEntry, actualSales = cached.actualSales,
                    variance = cached.variance, reconcileStatus = cached.status,
                ) }
            } else {
                _state.update { it.copy(loading = true, error = null) }
            }
            try {
                val resp = ApiClient.salesTally().getTally(date)
                val body = resp.body()
                if (body != null) AppCache.put(key, body)
                _state.update { it.copy(
                    loading = false, isRefreshing = false, error = null,
                    items = body?.items ?: emptyList(),
                    computedTotal = body?.computedTotal ?: 0.0,
                    hasCashEntry = body?.hasCashEntry ?: false,
                    actualSales = body?.actualSales,
                    variance = body?.variance,
                    reconcileStatus = body?.status,
                ) }
            } catch (e: Exception) {
                if (cached == null) _state.update { it.copy(loading = false, error = e.message) }
                else _state.update { it.copy(loading = false, isRefreshing = false) }
            }
        }
    }

    fun setBatchQty(itemId: Int, qty: Int) {
        _state.update { it.copy(batchQty = it.batchQty + (itemId to qty.coerceAtLeast(0))) }
    }

    fun incrementBatch(itemId: Int) {
        val cur = _state.value.batchQty[itemId] ?: 0
        setBatchQty(itemId, cur + 1)
    }

    fun decrementBatch(itemId: Int) {
        val cur = _state.value.batchQty[itemId] ?: 0
        if (cur > 0) setBatchQty(itemId, cur - 1)
    }

    fun saveBatch(itemId: Int) {
        val qty = _state.value.batchQty[itemId] ?: return
        if (qty == 0) return
        viewModelScope.launch {
            _state.update { it.copy(savingEntry = true) }
            try {
                val resp = ApiClient.salesTally().addEntry(mapOf("itemId" to itemId, "quantity" to qty, "entryDate" to _state.value.date))
                if (resp.isSuccessful) {
                    _state.update { it.copy(batchQty = it.batchQty - itemId, actionOk = "Entry saved") }
                    AppCache.invalidate("tally_${_state.value.date}"); load()
                } else {
                    _state.update { it.copy(actionError = "Save failed (${resp.code()})") }
                }
            } catch (e: Exception) {
                _state.update { it.copy(actionError = e.message) }
            } finally {
                _state.update { it.copy(savingEntry = false) }
            }
        }
    }

    fun deleteEntry(entryId: Int) {
        viewModelScope.launch {
            try {
                val resp = ApiClient.salesTally().deleteEntry(entryId)
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Entry deleted") }; AppCache.invalidate("tally_${_state.value.date}"); load() }
                else _state.update { it.copy(actionError = "Delete failed (${resp.code()})") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun saveBowlCount(itemId: Int, single: Int, double_: Int) {
        viewModelScope.launch {
            try {
                val resp = ApiClient.salesTally().saveBowlCount(mapOf("itemId" to itemId, "entryDate" to _state.value.date, "singleCount" to single, "doubleCount" to double_))
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Bowl count saved") }; AppCache.invalidate("tally_${_state.value.date}"); load() }
                else _state.update { it.copy(actionError = "Save failed (${resp.code()})") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun saveLeftover(itemId: Int, qty: Int, carriedForward: Boolean) {
        viewModelScope.launch {
            try {
                val resp = ApiClient.salesTally().saveLeftover(mapOf("itemId" to itemId, "entryDate" to _state.value.date, "leftoverQty" to qty, "carriedForward" to carriedForward))
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Leftover saved") }; AppCache.invalidate("tally_${_state.value.date}"); load() }
                else _state.update { it.copy(actionError = "Save failed (${resp.code()})") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun clearResult() = _state.update { it.copy(actionOk = null, actionError = null) }
}

// ── Screen ────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesTallyScreen(
    onOpenDrawer: () -> Unit,
    vm: SalesTallyViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    var showDatePicker by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }

    LaunchedEffect(state.actionOk) {
        if (state.actionOk != null) { kotlinx.coroutines.delay(2000); vm.clearResult() }
    }

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = "Sales Tally — ${state.date}",
                onMenuClick = onOpenDrawer,
                actions = {
                    IconButton(onClick = { showDatePicker = true }) { Icon(Icons.Default.CalendarToday, contentDescription = "Date") }
                    IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
                }
            )
        },
        snackbarHost = {
            if (state.actionOk != null) {
                Snackbar(modifier = Modifier.padding(8.dp), containerColor = BrandGreen) {
                    Text(state.actionOk!!, color = Color.White)
                }
            }
            if (state.actionError != null) {
                Snackbar(modifier = Modifier.padding(8.dp), containerColor = RedNegative) {
                    Text(state.actionError!!, color = Color.White)
                }
            }
        }
    ) { pad ->
        if (showDatePicker) {
            SoupressoDatePickerDialog(
                currentDate = state.date,
                onConfirm = { d -> vm.setDate(d); showDatePicker = false },
                onDismiss = { showDatePicker = false },
            )
        }

        val appCovering = LocalAppLoadingCovered.current
        if (state.loading && state.items.isEmpty() && !appCovering) {
            SoupressoLoadingScreen("Adding up today's sales…")
            return@Scaffold
        }
        if (state.error != null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(state.error!!, color = RedNegative)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { vm.load() }) { Text("Retry") }
                }
            }
            return@Scaffold
        }
        if (state.loading || state.isRefreshing) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = BrandGreen, trackColor = BrandGreen.copy(alpha = 0.12f))
        }

        Column(Modifier.fillMaxSize().padding(pad).background(MaterialTheme.colorScheme.background)) {
            // Date navigation row
            Row(
                modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.setDate(shiftDateStr(state.date, -1)) }, Modifier.size(36.dp)) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Previous", tint = BrandGreen)
                }
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = appColors.textPrimary),
                    border = androidx.compose.foundation.BorderStroke(1.dp, appColors.borderLight),
                    modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 1.dp),
                ) {
                    Text(dateNice(state.date), style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = { vm.setDate(shiftDateStr(state.date, 1)) }, Modifier.size(36.dp)) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next", tint = BrandGreen)
                }
            }

            // 3-tab segment buttons
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                listOf("Today's tally", "History", "Manage menu").forEachIndexed { i, label ->
                    val selected = selectedTab == i
                    val shape = when (i) {
                        0 -> androidx.compose.foundation.shape.RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp)
                        2 -> androidx.compose.foundation.shape.RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)
                        else -> androidx.compose.foundation.shape.RoundedCornerShape(0.dp)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (selected) BrandGreen else appColors.bgCard)
                            .border(1.dp, if (selected) BrandGreen else appColors.borderLight, shape)
                            .clickable { selectedTab = i }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = if (selected) Color.White else appColors.textSecondary)
                    }
                }
            }
            HorizontalDivider()

            when (selectedTab) {
                0 -> ProductionTab(state, vm)
                1 -> HistoryTabPlaceholder()
                2 -> ManageMenuTabPlaceholder()
                else -> ProductionTab(state, vm)
            }
        }
    }
}

// ── History Tab ───────────────────────────────────────────────────────────────

@Composable
private fun HistoryTabPlaceholder() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState("📋", "Tally History", "Switch date with the arrows above to browse past tallies")
    }
}

// ── Manage Menu Tab ───────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageMenuTabPlaceholder() {
    val vm: ProductsViewModel = viewModel()
    val loading by vm.loading.collectAsState()
    val items by vm.items.collectAsState()
    var showAdd by remember { mutableStateOf(false) }

    if (loading && items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = BrandGreen)
        }
        return
    }

    val active = items.filter { it.active }
    val inactive = items.filter { !it.active }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (active.isNotEmpty()) {
                item { SectionDivider("Active (${active.size})") }
                items(active, key = { it.id }) { item ->
                    MenuItemCard(item, onToggle = { vm.toggleActive(item) })
                }
            }
            if (inactive.isNotEmpty()) {
                item { SectionDivider("Inactive (${inactive.size})") }
                items(inactive, key = { it.id }) { item ->
                    MenuItemCard(item, onToggle = { vm.toggleActive(item) })
                }
            }
            if (items.isEmpty()) {
                item { EmptyState("🍽️", "No menu items", "Add items to track production") }
            }
        }

        FloatingActionButton(
            onClick = { showAdd = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = BrandGreen,
        ) {
            Icon(Icons.Default.Add, null, tint = Color.White)
        }
    }

    if (showAdd) {
        AddMenuItemSheet(
            onSave = { name, price, mode ->
                vm.saveNew(name, price, mode)
                showAdd = false
            },
            onDismiss = { showAdd = false },
        )
    }
}

@Composable
private fun MenuItemCard(item: com.soupresso.cashregister.data.model.MenuItem, onToggle: () -> Unit) {
    SoupressoCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    item.name,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.active) appColors.textPrimary else appColors.textTertiary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.trackingMode.replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelSmall,
                        color = appColors.textTertiary,
                    )
                    if (!item.active) {
                        Text("·", color = appColors.textTertiary, style = MaterialTheme.typography.labelSmall)
                        Text("Inactive", style = MaterialTheme.typography.labelSmall, color = RedNegative)
                    }
                }
            }
            Text(
                formatTaka(item.price),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = BrandGold,
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onToggle, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (item.active) Icons.Default.ToggleOn else Icons.Default.ToggleOff,
                    contentDescription = if (item.active) "Deactivate" else "Activate",
                    tint = if (item.active) BrandGreen else appColors.textTertiary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddMenuItemSheet(onSave: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var trackingMode by remember { mutableStateOf("production") }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        NumpadHost {
        Column(
            Modifier.padding(16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Add Menu Item", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Item Name *") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
            )
            NumpadTextField(
                value = price,
                onValueChange = { price = it },
                label = "Price ৳",
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Tracking Mode", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("production", "single", "double").forEach { mode ->
                    FilterChip(
                        selected = trackingMode == mode,
                        onClick = { trackingMode = mode },
                        label = { Text(mode.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BrandGreen,
                            selectedLabelColor = Color.White,
                        ),
                    )
                }
            }
            Button(
                onClick = { onSave(name, price, trackingMode) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                enabled = name.isNotBlank(),
            ) { Text("Add Item") }
            Spacer(Modifier.height(4.dp))
        }
        } // end NumpadHost
    }
}

// ── Production Tab ────────────────────────────────────────────────────────────

@Composable
private fun ProductionTab(state: TallyUiState, vm: SalesTallyViewModel) {
    if (state.items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState("🍜", "No menu items", "Add menu items to start tracking production")
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        // Table header
        item {
            Row(
                modifier = Modifier.fillMaxWidth().background(appColors.bgCard).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("ITEM", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, modifier = Modifier.weight(1.5f))
                Text("BATCHES", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, modifier = Modifier.weight(2f))
                Text("LEFTOVER", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, modifier = Modifier.weight(1f))
            }
            HorizontalDivider()
        }
        items(state.items) { item -> TallyItemRow(item, state.batchQty[item.id] ?: 0, vm) }
        // Reconciliation section
        item {
            Spacer(Modifier.height(8.dp))
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("RECONCILIATION", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary, modifier = Modifier.padding(bottom = 4.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text("Computed total", style = MaterialTheme.typography.bodySmall)
                    Text(formatTaka(state.computedTotal), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
                if (!state.hasCashEntry) {
                    Text("Cash entry not saved for this day yet.", style = MaterialTheme.typography.bodySmall, color = appColors.textTertiary, modifier = Modifier.padding(top = 4.dp))
                } else if (state.actualSales != null) {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
                        Text("Cash entry sales", style = MaterialTheme.typography.bodySmall)
                        Text(formatTaka(state.actualSales), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun TallyItemRow(item: TallyItem, batchQty: Int, vm: SalesTallyViewModel) {
    var showBowlSheet by remember { mutableStateOf(false) }
    var showLeftoverSheet by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Item name
        Column(Modifier.weight(1.5f)) {
            Text(item.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            Text(formatTaka(item.value), style = MaterialTheme.typography.labelSmall, color = GreenPositive, fontFamily = FontFamily.Monospace)
        }
        // Batches column
        Column(Modifier.weight(2f)) {
            if (item.trackingMode == "production") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = if (batchQty == 0) "" else batchQty.toString(),
                        onValueChange = { newVal -> newVal.toIntOrNull()?.let { v -> vm.setBatchQty(item.id, v) } },
                        modifier = Modifier.width(60.dp),
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        textStyle = LocalTextStyle.current.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                    )
                    Spacer(Modifier.width(4.dp))
                    FilledTonalButton(
                        onClick = { vm.saveBatch(item.id) },
                        enabled = batchQty > 0,
                        modifier = Modifier.height(32.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = BrandGreen.copy(alpha = 0.1f), contentColor = BrandGreen),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) }
                }
                Text("Total: ${item.quantitySold}", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
            } else {
                TextButton(onClick = { showBowlSheet = true }, contentPadding = PaddingValues(0.dp)) {
                    Column {
                        if (item.singleCount > 0) Text("S: ${item.singleCount}", style = MaterialTheme.typography.labelSmall, color = BrandGreen)
                        if (item.doubleCount > 0) Text("D: ${item.doubleCount}", style = MaterialTheme.typography.labelSmall, color = BrandGreen)
                        if (item.singleCount == 0 && item.doubleCount == 0) Text("Set counts", style = MaterialTheme.typography.labelSmall, color = BrandGreen)
                    }
                }
            }
        }
        // Leftover column
        Column(Modifier.weight(1f)) {
            TextButton(onClick = { showLeftoverSheet = true }, contentPadding = PaddingValues(0.dp)) {
                Text(
                    if (item.leftoverQty > 0) "${item.leftoverQty}" else "—",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.leftoverQty > 0) appColors.textPrimary else appColors.textTertiary,
                )
            }
        }
    }
    HorizontalDivider(color = appColors.borderLight)

    if (showBowlSheet) {
        BowlCountSheet(item = item, onSave = { s, d -> vm.saveBowlCount(item.id, s, d); showBowlSheet = false }, onDismiss = { showBowlSheet = false })
    }
    if (showLeftoverSheet) {
        LeftoverSheet(item = item, onSave = { qty, carried -> vm.saveLeftover(item.id, qty, carried); showLeftoverSheet = false }, onDismiss = { showLeftoverSheet = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TallyItemCard(item: TallyItem, batchQty: Int, vm: SalesTallyViewModel) {
    var showBowlSheet by remember { mutableStateOf(false) }
    var showLeftoverSheet by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }

    SoupressoCard {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("Mode: ${item.trackingMode}", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${item.quantitySold}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = BrandGreen)
                Text(formatTaka(item.value), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
            }
        }

        // Production entry (batch count)
        if (item.trackingMode == "production") {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Add batch:", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.decrementBatch(item.id) }, Modifier.size(32.dp)) {
                        Icon(Icons.Default.Remove, null, tint = BrandGreen)
                    }
                    Text(batchQty.toString(), Modifier.padding(horizontal = 8.dp), fontFamily = FontFamily.Monospace)
                    IconButton(onClick = { vm.incrementBatch(item.id) }, Modifier.size(32.dp)) {
                        Icon(Icons.Default.Add, null, tint = BrandGreen)
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = { vm.saveBatch(item.id) },
                        enabled = batchQty > 0,
                        modifier = Modifier.height(32.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = BrandGreen.copy(alpha = 0.1f), contentColor = BrandGreen),
                    ) { Text("Save", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }

        // Bowl count (for bowl_single / bowl_double modes)
        if (item.trackingMode in listOf("bowl_single", "bowl_double")) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column {
                    if (item.singleCount > 0 || item.trackingMode == "bowl_single" || item.trackingMode == "bowl_double") {
                        Text("Single: ${item.singleCount}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (item.trackingMode == "bowl_double" && item.doubleCount > 0) {
                        Text("Double: ${item.doubleCount}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                TextButton(onClick = { showBowlSheet = true }, colors = ButtonDefaults.textButtonColors(contentColor = BrandGreen)) {
                    Text("Edit Bowl Count", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Leftover
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Leftover: ${item.leftoverQty}${if (item.carriedForward) " (carried fwd)" else ""}", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
            TextButton(onClick = { showLeftoverSheet = true }, colors = ButtonDefaults.textButtonColors(contentColor = BrandGreen)) {
                Text("Set Leftover", style = MaterialTheme.typography.labelSmall)
            }
        }

        // Existing entries (expandable)
        if (item.entries.isNotEmpty()) {
            TextButton(onClick = { expanded = !expanded }, colors = ButtonDefaults.textButtonColors(contentColor = appColors.textSecondary)) {
                Text("${if (expanded) "▲" else "▼"} ${item.entries.size} batch${if (item.entries.size > 1) "es" else ""}", style = MaterialTheme.typography.labelSmall)
            }
            if (expanded) {
                item.entries.forEach { entry ->
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text("× ${entry.quantity}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(entry.createdAt.take(16), style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                            IconButton(onClick = { vm.deleteEntry(entry.id) }, Modifier.size(28.dp)) {
                                Icon(Icons.Default.Delete, null, tint = RedNegative, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBowlSheet) {
        BowlCountSheet(
            item = item,
            onSave = { s, d -> vm.saveBowlCount(item.id, s, d); showBowlSheet = false },
            onDismiss = { showBowlSheet = false },
        )
    }
    if (showLeftoverSheet) {
        LeftoverSheet(
            item = item,
            onSave = { qty, cf -> vm.saveLeftover(item.id, qty, cf); showLeftoverSheet = false },
            onDismiss = { showLeftoverSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BowlCountSheet(item: TallyItem, onSave: (Int, Int) -> Unit, onDismiss: () -> Unit) {
    var single by remember { mutableStateOf(item.singleCount.toString()) }
    var double_ by remember { mutableStateOf(item.doubleCount.toString()) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(16.dp).navigationBarsPadding()) {
            Text("Bowl Count — ${item.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            NumberTextField(single, { single = it }, "Single Bowl Count")
            if (item.trackingMode == "bowl_double") {
                Spacer(Modifier.height(8.dp))
                NumberTextField(double_, { double_ = it }, "Double Bowl Count")
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onSave(single.toIntOrNull() ?: 0, double_.toIntOrNull() ?: 0) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
            ) { Text("Save Bowl Count") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeftoverSheet(item: TallyItem, onSave: (Int, Boolean) -> Unit, onDismiss: () -> Unit) {
    var qty by remember { mutableStateOf(item.leftoverQty.toString()) }
    var carriedForward by remember { mutableStateOf(item.carriedForward) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(16.dp).navigationBarsPadding()) {
            Text("Leftover — ${item.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            NumberTextField(qty, { qty = it }, "Leftover Quantity")
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Carry forward to tomorrow?", style = MaterialTheme.typography.bodySmall)
                Switch(checked = carriedForward, onCheckedChange = { carriedForward = it }, colors = SwitchDefaults.colors(checkedThumbColor = BrandGreen, checkedTrackColor = BrandGreenLight))
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onSave(qty.toIntOrNull() ?: 0, carriedForward) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
            ) { Text("Save Leftover") }
        }
    }
}

// ── Summary Tab ───────────────────────────────────────────────────────────────

@Composable
private fun SummaryTab(state: TallyUiState) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SoupressoCard {
                CardTitle("Reconciliation")
                CalcRow("Computed Sales", state.computedTotal, isResult = false)
                if (state.hasCashEntry) {
                    CalcRow("Actual Sales (Entry)", state.actualSales ?: 0.0)
                    val variance = state.variance ?: 0.0
                    CalcRow("Variance", variance, isResult = true, isPositive = variance == 0.0)
                    if (state.reconcileStatus != null) {
                        Spacer(Modifier.height(4.dp))
                        val (statusColor, statusLabel) = when (state.reconcileStatus) {
                            "balanced" -> GreenPositive to "✓ Balanced"
                            "over" -> BrandGold to "▲ Over"
                            "under" -> RedNegative to "▼ Under"
                            else -> appColors.textSecondary to state.reconcileStatus
                        }
                        Text(statusLabel, color = statusColor, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Text("Save today's daily entry to compare with actual sales.", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                }
            }
        }

        if (state.items.isNotEmpty()) {
            item { Text("Per Item", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
            items(state.items) { item ->
                SoupressoCard {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("${item.quantitySold} sold", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatTaka(item.value), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                            Text("${formatTaka(item.price)} each", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                        }
                    }
                    if (item.leftoverQty > 0) {
                        Text("Leftover: ${item.leftoverQty}${if (item.carriedForward) " (carried fwd)" else ""}", style = MaterialTheme.typography.labelSmall, color = BrandGold)
                    }
                }
            }
        }
    }
}
