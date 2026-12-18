package com.soupresso.cashregister.ui.bazarItems

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.data.cache.AppCache
import com.soupresso.cashregister.data.model.BazarCategory
import com.soupresso.cashregister.util.matchesSearch
import com.soupresso.cashregister.data.model.BazarItem
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// Common item icon groups matching the web's ICON_GROUPS
private val ICON_GROUPS = mapOf(
    "Vegetables" to listOf("🥦", "🥬", "🥒", "🧅", "🧄", "🌽", "🍅", "🥕", "🌶️", "🫑", "🫛", "🍠"),
    "Proteins" to listOf("🍗", "🥩", "🐟", "🥚", "🫘", "🐔", "🦐", "🐮"),
    "Spices & Oil" to listOf("🧂", "🫙", "🫒", "🧈", "🍋"),
    "Dairy & Misc" to listOf("🥛", "🧀", "🫙", "🧈"),
    "Grains & Staples" to listOf("🌾", "🍚", "🍞", "🫓"),
    "Misc" to listOf("💧", "🫙", "📦", "🛒", "🧹", "🪣"),
)

// ── ViewModel ─────────────────────────────────────────────────────────────────

data class BazarItemsUiState(
    val loading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val items: List<BazarItem> = emptyList(),
    val categories: List<BazarCategory> = emptyList(),
    val query: String = "",
    val selectedCat: String? = null,
    val showInactive: Boolean = false,
    val actionOk: String? = null,
    val actionError: String? = null,
)

class BazarItemsViewModel : ViewModel() {
    private val _state = MutableStateFlow(BazarItemsUiState())
    val state = _state.asStateFlow()

    val filtered = _state.map { s ->
        s.items.filter { item ->
            (s.showInactive || item.active) &&
            (s.selectedCat == null || item.category == s.selectedCat) &&
            (s.query.isBlank() || matchesSearch(item, s.query))
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    init { load() }

    fun load() {
        viewModelScope.launch {
            val key = "bazar_items"
            val cached = AppCache.getStale<Pair<List<BazarItem>, List<BazarCategory>>>(key)
            if (cached != null) {
                _state.update { it.copy(
                    loading = false, isRefreshing = true,
                    items = cached.first, categories = cached.second,
                ) }
            } else {
                _state.update { it.copy(loading = true, error = null) }
            }
            try {
                val itemsResp = ApiClient.bazar().getAllItems()
                val catResp = ApiClient.bazar().getCategories()
                val items = itemsResp.body()?.items ?: emptyList()
                val cats = catResp.body()?.categories ?: emptyList()
                AppCache.put(key, Pair(items, cats))
                _state.update { it.copy(
                    loading = false, isRefreshing = false, error = null,
                    items = items, categories = cats,
                ) }
            } catch (e: Exception) {
                if (cached == null) _state.update { it.copy(loading = false, error = e.message) }
                else _state.update { it.copy(loading = false, isRefreshing = false) }
            }
        }
    }

    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun setSelectedCat(c: String?) = _state.update { it.copy(selectedCat = c) }
    fun setShowInactive(v: Boolean) = _state.update { it.copy(showInactive = v) }
    fun clearResult() = _state.update { it.copy(actionOk = null, actionError = null) }

    // `aliases` = the comma-separated text from the form, or null to leave the alternate names untouched
    // (the ★ / active toggles, and a form whose alias box wasn't changed).
    fun saveItem(id: Int?, name: String, nameBn: String, unit: String, icon: String, category: String,
                 isFrequent: Boolean, active: Boolean, expenseType: String?, aliases: String? = null) {
        viewModelScope.launch {
            try {
                val body: Map<String, Any?> = mapOf(
                    "id" to id, "name" to name, "nameBn" to nameBn.ifBlank { null },
                    "unit" to unit, "icon" to icon.ifBlank { null }, "category" to category,
                    "isFrequent" to isFrequent, "active" to active,
                    "expenseType" to expenseType?.ifBlank { null },
                    "aliases" to aliases,
                )
                val resp = if (id == null) ApiClient.bazar().saveItem(body.filterValues { it != null }.mapValues { it.value!! })
                           else ApiClient.bazar().updateItem(body.filterValues { it != null }.mapValues { it.value!! })
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = if (id == null) "Item created" else "Item updated") }; AppCache.invalidate("bazar_items"); load() }
                else _state.update { it.copy(actionError = serverError(resp, "Save failed")) }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    // ── Categories (add / rename / re-icon / remove / reorder) ──────────────────

    private fun serverError(resp: retrofit2.Response<*>, fallback: String): String =
        try { resp.errorBody()?.string()?.let { Regex("\"error\"\\s*:\\s*\"([^\"]+)\"").find(it)?.groupValues?.get(1) } } catch (_: Exception) { null }
            ?: "$fallback (${resp.code()})"

    /** Runs one category change; on success the lists are reloaded, on failure the reason is shown. */
    private fun categoryAction(ok: String?, fallback: String, block: suspend () -> retrofit2.Response<*>) {
        viewModelScope.launch {
            try {
                val resp = block()
                if (resp.isSuccessful) {
                    AppCache.invalidate("bazar_items")
                    _state.update { it.copy(actionOk = ok) }
                    load()
                } else {
                    _state.update { it.copy(actionError = serverError(resp, fallback)) }
                    load() // put the list back as the server has it
                }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message ?: fallback) }; load() }
        }
    }

    fun addCategory(name: String, icon: String) = categoryAction("Category added", "Couldn't add the category") {
        ApiClient.bazar().createCategory(buildMap { put("name", name.trim()); if (icon.isNotBlank()) put("icon", icon.trim()) })
    }

    fun editCategory(cat: BazarCategory, name: String, icon: String) = categoryAction("Category updated", "Couldn't update the category") {
        ApiClient.bazar().updateCategory(mapOf("id" to cat.id, "name" to name.trim(), "icon" to icon.trim()))
    }

    fun deleteCategory(cat: BazarCategory) = categoryAction("Category removed", "Couldn't remove the category") {
        ApiClient.bazar().deleteCategory(cat.id)
    }

    /** Moves a category one place up or down and saves the whole order (shown at once, reloaded if the save fails). */
    fun moveCategory(cat: BazarCategory, up: Boolean) {
        val list = _state.value.categories.toMutableList()
        val i = list.indexOfFirst { it.id == cat.id }
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in list.indices) return
        list[i] = list[j].also { list[j] = list[i] }
        _state.update { it.copy(categories = list) }
        categoryAction(null, "Couldn't save the order") { ApiClient.bazar().updateCategory(mapOf("order" to list.map { it.id })) }
    }

    fun toggleFrequent(item: BazarItem) {
        saveItem(item.id, item.name, item.nameBn ?: "", item.unit, item.icon ?: "", item.category,
            !item.isFrequent, item.active, item.expenseType)
    }

    fun toggleActive(item: BazarItem) {
        saveItem(item.id, item.name, item.nameBn ?: "", item.unit, item.icon ?: "", item.category,
            item.isFrequent, !item.active, item.expenseType)
    }
}

// ── Screen ────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BazarItemsScreen(
    onOpenDrawer: () -> Unit,
    vm: BazarItemsViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()
    val filtered by vm.filtered.collectAsState()
    var showAddForm by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<BazarItem?>(null) }
    var showCategories by remember { mutableStateOf(false) }

    LaunchedEffect(state.actionOk) {
        if (state.actionOk != null) { kotlinx.coroutines.delay(2000); vm.clearResult() }
    }

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = "Bazar Catalog",
                onMenuClick = onOpenDrawer,
                actions = {
                    IconButton(onClick = { showCategories = true }) { Icon(Icons.Default.Category, contentDescription = "Categories") }
                    IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddForm = true }, containerColor = BrandGreen) {
                Icon(Icons.Default.Add, contentDescription = "Add Item", tint = Color.White)
            }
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
        val appCovering = LocalAppLoadingCovered.current
        if (state.loading && state.items.isEmpty() && !appCovering) {
            SoupressoLoadingScreen("Stocking the shelves…")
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
            // Search bar
            OutlinedTextField(
                value = state.query, onValueChange = { vm.setQuery(it) },
                label = { Text("Search…") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
            )
            // Category filter
            val cats = state.categories.map { it.name }.distinct()
            if (cats.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(selected = state.selectedCat == null, onClick = { vm.setSelectedCat(null) }, label = { Text("All", style = MaterialTheme.typography.labelSmall, maxLines = 1) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = Color.White))
                    cats.forEach { cat ->
                        FilterChip(selected = state.selectedCat == cat, onClick = { vm.setSelectedCat(if (state.selectedCat == cat) null else cat) }, label = { Text(cat, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = Color.White))
                    }
                }
            }
            // Show inactive toggle
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Show inactive", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                Spacer(Modifier.width(8.dp))
                Switch(checked = state.showInactive, onCheckedChange = { vm.setShowInactive(it) }, colors = SwitchDefaults.colors(checkedThumbColor = BrandGreen, checkedTrackColor = BrandGreenLight))
            }
            HorizontalDivider()

            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState("🛒", "No items", if (state.query.isBlank()) "Add items with the + button" else "No items match your search")
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.id }) { item ->
                        BazarItemCard(item = item, onEdit = { editingItem = item }, onToggleFrequent = { vm.toggleFrequent(item) }, onToggleActive = { vm.toggleActive(item) })
                    }
                }
            }
        }

        if (showCategories) ManageCategoriesSheet(state, vm, onDismiss = { showCategories = false })

        if (showAddForm) {
            ItemFormSheet(
                item = null,
                categories = state.categories.map { it.name }.distinct(),
                onSave = { name, nameBn, unit, icon, cat, frequent, active, expType, aliases ->
                    vm.saveItem(null, name, nameBn, unit, icon, cat, frequent, active, expType, aliases)
                    showAddForm = false
                },
                onDismiss = { showAddForm = false },
            )
        }
        editingItem?.let { item ->
            ItemFormSheet(
                item = item,
                categories = state.categories.map { it.name }.distinct(),
                onSave = { name, nameBn, unit, icon, cat, frequent, active, expType, aliases ->
                    vm.saveItem(item.id, name, nameBn, unit, icon, cat, frequent, active, expType, aliases)
                    editingItem = null
                },
                onDismiss = { editingItem = null },
            )
        }
    }
}

// ── Item Card ─────────────────────────────────────────────────────────────────

@Composable
private fun BazarItemCard(
    item: BazarItem,
    onEdit: () -> Unit,
    onToggleFrequent: () -> Unit,
    onToggleActive: () -> Unit,
) {
    SoupressoCard(onClick = onEdit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // Icon badge
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (item.active) BrandGreen.copy(alpha = 0.1f) else appColors.borderLight),
                contentAlignment = Alignment.Center,
            ) {
                Text(item.icon ?: "🛒", fontSize = 24.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.active) appColors.textPrimary else appColors.textTertiary,
                    )
                    if (!item.active) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(appColors.borderLight)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text("inactive", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                        }
                    }
                }
                if (item.nameBn != null) {
                    Text(item.nameBn, style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(BrandGreen.copy(alpha = 0.1f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text(item.category, style = MaterialTheme.typography.labelSmall, color = BrandGreen)
                    }
                    Text("· ${item.unit}", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                    if (item.expenseType != null) {
                        Text("· ${item.expenseType}", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Frequent star
                IconButton(onClick = onToggleFrequent, Modifier.size(32.dp)) {
                    Text(
                        if (item.isFrequent) "★" else "☆",
                        color = if (item.isFrequent) BrandGold else appColors.textTertiary,
                        fontSize = 18.sp,
                    )
                }
                // Active toggle
                IconButton(onClick = onToggleActive, Modifier.size(32.dp)) {
                    Icon(
                        if (item.active) Icons.Default.ToggleOn else Icons.Default.ToggleOff,
                        contentDescription = if (item.active) "Active" else "Inactive",
                        tint = if (item.active) BrandGreen else appColors.textTertiary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

// ── Item Form Sheet ───────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemFormSheet(
    item: BazarItem?,
    categories: List<String>,
    onSave: (String, String, String, String, String, Boolean, Boolean, String?, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(item?.name ?: "") }
    var nameBn by remember { mutableStateOf(item?.nameBn ?: "") }
    val originalAliases = item?.aliases?.joinToString(", ") ?: ""
    var aliases by remember { mutableStateOf(originalAliases) }
    var unit by remember { mutableStateOf(item?.unit ?: "") }
    var icon by remember { mutableStateOf(item?.icon ?: "") }
    var category by remember { mutableStateOf(item?.category ?: categories.firstOrNull() ?: "") }
    var isFrequent by remember { mutableStateOf(item?.isFrequent ?: false) }
    var active by remember { mutableStateOf(item?.active ?: true) }
    var expenseType by remember { mutableStateOf(item?.expenseType ?: "") }
    var showIconPicker by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Text(if (item == null) "Add Item" else "Edit Item", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = nameBn, onValueChange = { nameBn = it }, label = { Text("Bangla Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = aliases, onValueChange = { aliases = it },
                label = { Text("Also known as (hidden)") },
                placeholder = { Text("moida, maida, ময়দা") },
                supportingText = { Text("Comma-separated. Only used when searching — never shown.") },
                modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unit (kg, pcs, ltr…)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(8.dp))

            // Icon picker
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = icon, onValueChange = { icon = it }, label = { Text("Icon") }, modifier = Modifier.weight(1f), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { showIconPicker = !showIconPicker }) { Text("Pick") }
            }
            if (showIconPicker) {
                ICON_GROUPS.forEach { (groupName, icons) ->
                    Text(groupName, style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        icons.forEach { emoji ->
                            Text(emoji, modifier = Modifier.clickable { icon = emoji; showIconPicker = false }.padding(4.dp), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            // Category
            Text("Category", style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
            Spacer(Modifier.height(4.dp))
            if (categories.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat, style = MaterialTheme.typography.labelSmall) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = Color.White))
                    }
                }
            } else {
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            }
            Spacer(Modifier.height(8.dp))

            // Expense type
            OutlinedTextField(value = expenseType, onValueChange = { expenseType = it }, label = { Text("Expense Type (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(8.dp))

            // Toggles
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Frequent (★)", style = MaterialTheme.typography.bodySmall)
                Switch(checked = isFrequent, onCheckedChange = { isFrequent = it }, colors = SwitchDefaults.colors(checkedThumbColor = BrandGold, checkedTrackColor = BrandGold.copy(alpha = 0.4f)))
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Active", style = MaterialTheme.typography.bodySmall)
                Switch(checked = active, onCheckedChange = { active = it }, colors = SwitchDefaults.colors(checkedThumbColor = BrandGreen, checkedTrackColor = BrandGreenLight))
            }

            Spacer(Modifier.height(16.dp))
            Button(
                // only send the alternate names when they were touched, so an untouched form never depends on them
                onClick = { onSave(name, nameBn, unit, icon, category, isFrequent, active, expenseType.ifBlank { null },
                    if (aliases.trim() == originalAliases.trim()) null else aliases) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                enabled = name.isNotBlank() && unit.isNotBlank() && category.isNotBlank(),
            ) { Text(if (item == null) "Add Item" else "Save Changes") }
        }
    }
}


// ── Manage categories ─────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageCategoriesSheet(state: BazarItemsUiState, vm: BazarItemsViewModel, onDismiss: () -> Unit) {
    var editing by remember { mutableStateOf<BazarCategory?>(null) }
    var adding by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Categories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Button(
                    onClick = { adding = true },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Add") }
            }
            Text(
                "The order here is the order of the category buttons everywhere (this screen and the bazar picker). " +
                    "A category can only be removed once it has no items.",
                style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, modifier = Modifier.padding(vertical = 6.dp),
            )
            state.actionError?.let { InsightBanner(it, InsightType.Error); Spacer(Modifier.height(6.dp)) }

            state.categories.forEachIndexed { i, c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        IconButton(onClick = { vm.moveCategory(c, up = true) }, enabled = i > 0, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.KeyboardArrowUp, "Move up")
                        }
                        IconButton(onClick = { vm.moveCategory(c, up = false) }, enabled = i < state.categories.lastIndex, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.KeyboardArrowDown, "Move down")
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(c.icon?.takeIf { it.isNotBlank() } ?: "🗂️", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontWeight = FontWeight.SemiBold)
                        Text("${c.itemCount} item${if (c.itemCount == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                    }
                    IconButton(onClick = { editing = c }) { Icon(Icons.Default.Edit, "Edit", tint = appColors.textSecondary) }
                }
                HorizontalDivider()
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (adding) CategoryDialog(null, state, onDismiss = { adding = false }, onSave = { n, ic -> vm.addCategory(n, ic); adding = false }, onDelete = null)
    editing?.let { c ->
        CategoryDialog(c, state, onDismiss = { editing = null },
            onSave = { n, ic -> vm.editCategory(c, n, ic); editing = null },
            onDelete = { vm.deleteCategory(c); editing = null })
    }
}

@Composable
private fun CategoryDialog(cat: BazarCategory?, state: BazarItemsUiState, onDismiss: () -> Unit, onSave: (String, String) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember { mutableStateOf(cat?.name ?: "") }
    var icon by remember { mutableStateOf(cat?.icon ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }
    val taken = state.categories.any { it.id != cat?.id && it.name.equals(name.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (cat == null) "Add category" else "Edit category") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, isError = taken, modifier = Modifier.fillMaxWidth(),
                    supportingText = if (taken) ({ Text("A category with that name already exists") }) else null)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(icon, { icon = it }, label = { Text("Icon (an emoji)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (cat != null) {
                    Text("Renaming also renames it on all ${cat.itemCount} of its items.", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, modifier = Modifier.padding(top = 6.dp))
                }
                if (cat != null && onDelete != null) {
                    Spacer(Modifier.height(10.dp))
                    when {
                        cat.itemCount > 0 -> Text("Can't remove — it still has ${cat.itemCount} item${if (cat.itemCount == 1) "" else "s"}. Move or remove them first.", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                        confirmDelete -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Remove this category?", Modifier.weight(1f), color = RedNegative)
                            TextButton(onClick = { confirmDelete = false }) { Text("No") }
                            TextButton(onClick = onDelete) { Text("Remove", color = RedNegative) }
                        }
                        else -> TextButton(onClick = { confirmDelete = true }) { Text("Remove category", color = RedNegative) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim(), icon.trim()) }, enabled = name.isNotBlank() && !taken) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
