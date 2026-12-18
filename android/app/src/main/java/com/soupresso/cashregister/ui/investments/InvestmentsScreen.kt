package com.soupresso.cashregister.ui.investments

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class InvestmentsViewModel : ViewModel() {
    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _data = MutableStateFlow<InvestmentsResponse?>(null)
    val data = _data.asStateFlow()
    private val _saving = MutableStateFlow(false)
    val saving = _saving.asStateFlow()
    private val _snack = MutableStateFlow<String?>(null)
    val snack = _snack.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            val key = "investments"
            val cached = AppCache.getStale<InvestmentsResponse>(key)
            if (cached != null) {
                _data.value = cached
                _loading.value = false
                _isRefreshing.value = true
            } else {
                _loading.value = true
                _isRefreshing.value = false
            }
            _error.value = null
            try {
                val fresh = coroutineScope {
                    val invDeferred = async { ApiClient.investments().getInvestments() }
                    val retDeferred = async { ApiClient.investments().getReturns() }
                    val investments = invDeferred.await().body()?.items ?: emptyList()
                    val returns = retDeferred.await().body()?.items ?: emptyList()
                    InvestmentsResponse(
                        investments = investments,
                        total = investments.sumOf { it.amount },
                        returns = returns,
                        returnsTotal = returns.sumOf { it.amount },
                    )
                }
                AppCache.put(key, fresh)
                _data.value = fresh
            } catch (e: Exception) {
                if (cached == null) _error.value = "Load failed: ${e.message}"
            } finally {
                _loading.value = false
                _isRefreshing.value = false
            }
        }
    }

    fun addInvestment(spentOn: String, category: String, description: String, amount: String, notes: String) {
        val amt = amount.toDoubleOrNull() ?: return
        viewModelScope.launch {
            _saving.value = true
            try {
                val resp = ApiClient.investments().addInvestment(
                    mapOf("spentOn" to spentOn, "category" to category, "description" to description, "amount" to amt, "notes" to notes.ifBlank { null })
                )
                if (resp.isSuccessful) { _snack.value = "Investment added"; AppCache.invalidate("investments"); load() }
                else _snack.value = "Failed (${resp.code()})"
            } catch (e: Exception) {
                _snack.value = "Error: ${e.message}"
            } finally {
                _saving.value = false
            }
        }
    }

    fun addReturn(returnedOn: String, amount: String, notes: String) {
        val amt = amount.toDoubleOrNull() ?: return
        viewModelScope.launch {
            _saving.value = true
            try {
                val resp = ApiClient.investments().addReturn(
                    mapOf("returnedOn" to returnedOn, "amount" to amt, "notes" to notes.ifBlank { null })
                )
                if (resp.isSuccessful) { _snack.value = "Return recorded"; AppCache.invalidate("investments"); load() }
                else _snack.value = "Failed (${resp.code()})"
            } catch (e: Exception) {
                _snack.value = "Error: ${e.message}"
            } finally {
                _saving.value = false
            }
        }
    }

    fun clearSnack() { _snack.value = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvestmentsScreen(onOpenDrawer: () -> Unit, vm: InvestmentsViewModel = viewModel()) {
    val loading by vm.loading.collectAsState()
    val isRefreshing by vm.isRefreshing.collectAsState()
    val error by vm.error.collectAsState()
    val data by vm.data.collectAsState()
    val snack by vm.snack.collectAsState()
    var showAddInvestment by remember { mutableStateOf(false) }
    var showAddReturn by remember { mutableStateOf(false) }
    var fabExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showGoToTop by remember { derivedStateOf { listState.firstVisibleItemIndex >= 2 } }

    // Safe: unconditional, re-fires when snack changes to a non-null value
    LaunchedEffect(snack) {
        if (snack != null) {
            kotlinx.coroutines.delay(2500)
            vm.clearSnack()
        }
    }

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = "Investments",
                onMenuClick = onOpenDrawer,
                actions = { IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, null) } }
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        val appCovering = LocalAppLoadingCovered.current
        if (loading && data == null && !appCovering) { SoupressoLoadingScreen("Checking your portfolio…"); return@Scaffold }
        if (error != null) { FullScreenError(error!!) { vm.load() }; return@Scaffold }
        if (loading || isRefreshing) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = BrandGreen, trackColor = BrandGreen.copy(alpha = 0.12f)) }

        val investments = data?.investments ?: emptyList()
        val returns = data?.returns ?: emptyList()
        val netInvested = (data?.total ?: 0.0) - (data?.returnsTotal ?: 0.0)

        Box(Modifier.fillMaxSize().padding(pad)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    SoupressoCard {
                        CardTitle("Summary")
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KpiCard("Total Invested", formatTaka(data?.total ?: 0.0), modifier = Modifier.weight(1f))
                            KpiCard("Returns", formatTaka(data?.returnsTotal ?: 0.0), positive = true, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        CalcRow("Net Invested", netInvested, isResult = true, isPositive = netInvested <= 0)
                        val snapshot = data
                        if (snapshot != null && snapshot.total > 0 && snapshot.returnsTotal > 0) {
                            val roi = ((snapshot.returnsTotal / snapshot.total) * 100).toInt()
                            Spacer(Modifier.height(6.dp))
                            Box(
                                Modifier.clip(RoundedCornerShape(4.dp)).background(GreenPositive.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("ROI $roi%", style = MaterialTheme.typography.labelSmall, color = GreenPositive, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (investments.isNotEmpty()) {
                    item { SectionDivider("Investments (${investments.size})") }
                    items(investments, key = { it.id }) { inv ->
                        SoupressoCard {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Text(inv.description, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.height(2.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(
                                            Modifier.clip(RoundedCornerShape(4.dp)).background(BrandGold.copy(alpha = 0.15f)).padding(horizontal = 6.dp, vertical = 1.dp)
                                        ) { Text(inv.category, style = MaterialTheme.typography.labelSmall, color = BrandGold) }
                                        Text(dateShort(inv.spentOn), style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                                    }
                                    if (inv.notes != null) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(inv.notes, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                                    }
                                }
                                Text(formatTaka(inv.amount), color = AmberWarn, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                if (returns.isNotEmpty()) {
                    item { SectionDivider("Returns (${returns.size})") }
                    items(returns, key = { it.id }) { ret ->
                        SoupressoCard {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(dateShort(ret.returnedOn), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = GreenPositive)
                                    if (ret.notes != null) Text(ret.notes, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                                }
                                Text(formatTaka(ret.amount), color = GreenPositive, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (investments.isEmpty() && returns.isEmpty()) {
                    item { EmptyState("💰", "No investments yet", "Tap + to record your first investment") }
                }
            }

            // Goto-top FAB — appears after scrolling past row 2
            AnimatedVisibility(
                visible = showGoToTop,
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut(),
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 24.dp),
            ) {
                SmallFloatingActionButton(
                    onClick = { scope.launch { listState.animateScrollToItem(0) } },
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    contentColor = BrandGreen,
                    elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp),
                    shape = androidx.compose.foundation.shape.CircleShape,
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, "Scroll to top", modifier = Modifier.size(20.dp))
                }
            }

            // FAB column — bottom end
            Column(
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(visible = fabExpanded, enter = fadeIn(), exit = fadeOut()) {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Record Return", style = MaterialTheme.typography.labelMedium, color = appColors.textPrimary,
                                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 8.dp, vertical = 4.dp))
                            SmallFloatingActionButton(
                                onClick = { fabExpanded = false; showAddReturn = true },
                                containerColor = GreenPositive,
                                contentColor = Color.White,
                            ) { Icon(Icons.AutoMirrored.Filled.KeyboardReturn, null) }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Add Investment", style = MaterialTheme.typography.labelMedium, color = appColors.textPrimary,
                                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 8.dp, vertical = 4.dp))
                            SmallFloatingActionButton(
                                onClick = { fabExpanded = false; showAddInvestment = true },
                                containerColor = AmberWarn,
                                contentColor = Color.White,
                            ) { Icon(Icons.AutoMirrored.Filled.TrendingUp, null) }
                        }
                    }
                }
                FloatingActionButton(
                    onClick = { fabExpanded = !fabExpanded },
                    containerColor = BrandGreen,
                    contentColor = Color.White,
                ) {
                    Icon(if (fabExpanded) Icons.Default.Close else Icons.Default.Add, null)
                }
            }

            // Snackbar
            AnimatedVisibility(
                visible = snack != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            ) {
                Snackbar(containerColor = BrandGreen) {
                    Text(snack ?: "", color = Color.White)
                }
            }
        }

        if (showAddInvestment) {
            AddInvestmentSheet(
                onSave = { d, cat, desc, amt, notes -> vm.addInvestment(d, cat, desc, amt, notes); showAddInvestment = false },
                onDismiss = { showAddInvestment = false },
            )
        }
        if (showAddReturn) {
            AddReturnSheet(
                onSave = { d, amt, notes -> vm.addReturn(d, amt, notes); showAddReturn = false },
                onDismiss = { showAddReturn = false },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddInvestmentSheet(onSave: (String, String, String, String, String) -> Unit, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(todayStr()) }
    var category by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        NumpadHost {
        Column(Modifier.padding(16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Add Investment", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description *") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category *") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            NumpadTextField(value = amount, onValueChange = { amount = it }, label = "Amount ৳ *", modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 3, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Button(
                onClick = { onSave(date, category, description, amount, notes) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                enabled = description.isNotBlank() && category.isNotBlank() && amount.isNotBlank(),
            ) { Text("Save Investment") }
            Spacer(Modifier.height(4.dp))
        }
        } // end NumpadHost
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddReturnSheet(onSave: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(todayStr()) }
    var amount by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        NumpadHost {
        Column(Modifier.padding(16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Record Return", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            NumpadTextField(value = amount, onValueChange = { amount = it }, label = "Amount Returned ৳ *", modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 3, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Button(
                onClick = { onSave(date, amount, notes) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = GreenPositive),
                enabled = amount.isNotBlank(),
            ) { Text("Record Return") }
            Spacer(Modifier.height(4.dp))
        }
        } // end NumpadHost
    }
}
