package com.soupresso.cashregister.ui.products

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ToggleOff
import androidx.compose.material.icons.filled.ToggleOn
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
import com.soupresso.cashregister.data.model.MenuItem
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class ProductsViewModel : ViewModel() {
    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _items = MutableStateFlow<List<MenuItem>>(emptyList())
    val items = _items.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            val key = "products"
            val cached = AppCache.getStale<List<MenuItem>>(key)
            if (cached != null) {
                _items.value = cached
                _loading.value = false
                _isRefreshing.value = true
            } else {
                _loading.value = true
                _isRefreshing.value = false
            }
            _error.value = null
            try {
                val resp = ApiClient.products().getProducts()
                val items = resp.body()?.items ?: emptyList()
                AppCache.put(key, items)
                _items.value = items
            } catch (e: Exception) {
                if (cached == null) _error.value = "Load failed: ${e.message}"
            } finally {
                _loading.value = false
                _isRefreshing.value = false
            }
        }
    }

    fun toggleActive(item: MenuItem) {
        viewModelScope.launch {
            try {
                ApiClient.products().saveProduct(mapOf("id" to item.id, "active" to !item.active))
                AppCache.invalidate("products"); load()
            } catch (_: Exception) {}
        }
    }

    fun saveNew(name: String, price: String, trackingMode: String) {
        val p = price.toDoubleOrNull() ?: return
        viewModelScope.launch {
            try {
                ApiClient.products().saveProduct(
                    mapOf("name" to name, "price" to p, "trackingMode" to trackingMode, "active" to true)
                )
                AppCache.invalidate("products"); load()
            } catch (_: Exception) {}
        }
    }
}

@Composable
fun ProductsScreen(onOpenDrawer: () -> Unit, vm: ProductsViewModel = viewModel()) {
    val loading by vm.loading.collectAsState()
    val isRefreshing by vm.isRefreshing.collectAsState()
    val error by vm.error.collectAsState()
    val items by vm.items.collectAsState()
    var showAddForm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = "Menu Items",
                onMenuClick = onOpenDrawer,
                actions = { IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, null) } }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddForm = true },
                containerColor = BrandGreen,
                contentColor = androidx.compose.ui.graphics.Color.White,
            ) { Icon(Icons.Default.Add, "Add item") }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val appCovering = LocalAppLoadingCovered.current
        if (loading && items.isEmpty() && !appCovering) { SoupressoLoadingScreen("Loading the menu…"); return@Scaffold }
        if (error != null) { FullScreenError(error!!) { vm.load() }; return@Scaffold }

        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (loading || isRefreshing) {
                item {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                        color = BrandGreen,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }

            val active = items.filter { it.active }
            val inactive = items.filter { !it.active }

            if (active.isNotEmpty()) {
                item { SectionDivider("Active (${active.size})") }
                items(active, key = { it.id }) { item ->
                    ProductCard(item, onToggle = { vm.toggleActive(item) })
                }
            }
            if (inactive.isNotEmpty()) {
                item { SectionDivider("Inactive (${inactive.size})") }
                items(inactive, key = { it.id }) { item ->
                    ProductCard(item, onToggle = { vm.toggleActive(item) })
                }
            }
            if (items.isEmpty()) {
                item { EmptyState("🍲", "No menu items", "Tap + to add one") }
            }
        }
    }

    if (showAddForm) AddProductSheet(
        onSave = { name, price, mode -> vm.saveNew(name, price, mode); showAddForm = false },
        onDismiss = { showAddForm = false },
    )
}

@Composable
private fun ProductCard(item: MenuItem, onToggle: () -> Unit) {
    SoupressoCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                    if (!item.active) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(appColors.borderLight)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            Text("inactive", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(BrandGold.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    ) {
                        Text(item.trackingMode, style = MaterialTheme.typography.labelSmall, color = BrandGold)
                    }
                    Text("· #${item.sortOrder}", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                }
            }
            Text(
                formatTaka(item.price),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = BrandGold,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.width(8.dp))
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
private fun AddProductSheet(onSave: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var trackingMode by remember { mutableStateOf("production") }
    val modes = listOf("production", "simple")
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        NumpadHost {
        Column(Modifier.padding(16.dp).navigationBarsPadding()) {
            Text("Add Menu Item", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Item Name") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
            )
            Spacer(Modifier.height(8.dp))
            NumpadTextField(price, { price = it }, "Price ৳", Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text("Tracking Mode", style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                modes.forEach { mode ->
                    FilterChip(
                        selected = trackingMode == mode,
                        onClick = { trackingMode = mode },
                        label = { Text(mode.replaceFirstChar { it.uppercase() }) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BrandGreen.copy(alpha = 0.15f),
                            selectedLabelColor = BrandGreen,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onSave(name, price, trackingMode) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                enabled = name.isNotBlank() && price.isNotBlank(),
            ) { Text("Add Item") }
        }
        } // end NumpadHost
    }
}
