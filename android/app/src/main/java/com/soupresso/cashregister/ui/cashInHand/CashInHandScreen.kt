package com.soupresso.cashregister.ui.cashInHand

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// ── ViewModel ─────────────────────────────────────────────────────────────────

data class CashInHandUiState(
    val loading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val ledger: List<CashInHandRow> = emptyList(),
    val settings: CashInHandSettings? = null,
    val accounts: List<PaymentAccount> = emptyList(),
    val movements: List<AccountMovement> = emptyList(),
    val bkashApp: BkashApp? = null,
    val period: String = "30d",  // "7d" | "14d" | "30d" | "month" | "all"
    val actionError: String? = null,
    val actionOk: String? = null,
)

class CashInHandViewModel : ViewModel() {
    private val _state = MutableStateFlow(CashInHandUiState())
    val state = _state.asStateFlow()

    init { load() }

    private data class CashCached(
        val ledger: List<CashInHandRow>,
        val settings: CashInHandSettings?,
        val accounts: List<PaymentAccount>,
        val movements: List<AccountMovement>,
        val bkashApp: BkashApp? = null,
    )

    fun load() {
        viewModelScope.launch {
            val key = "cash_in_hand"
            val cached = AppCache.getStale<CashCached>(key)
            if (cached != null) {
                _state.update { it.copy(
                    loading = false, isRefreshing = true,
                    ledger = cached.ledger, settings = cached.settings,
                    accounts = cached.accounts, movements = cached.movements, bkashApp = cached.bkashApp,
                ) }
            } else {
                _state.update { it.copy(loading = true, error = null) }
            }
            try {
                val cashResp = ApiClient.cashInHand().get()
                val acctResp = ApiClient.paymentAccounts().getAccountsNow()
                val cashData = cashResp.body()
                val acctData = acctResp.body()
                val fresh = CashCached(
                    ledger = cashData?.ledger ?: emptyList(),
                    settings = cashData?.settings,
                    accounts = acctData?.accounts ?: cashData?.accounts ?: emptyList(),
                    movements = acctData?.movements ?: emptyList(),
                    bkashApp = acctData?.bkashApp,
                )
                AppCache.put(key, fresh)
                _state.update { it.copy(
                    loading = false, isRefreshing = false, error = null,
                    ledger = fresh.ledger, settings = fresh.settings,
                    accounts = fresh.accounts, movements = fresh.movements, bkashApp = fresh.bkashApp,
                ) }
            } catch (e: Exception) {
                if (cached == null) _state.update { it.copy(loading = false, error = e.message) }
                else _state.update { it.copy(loading = false, isRefreshing = false) }
            }
        }
    }

    fun setPeriod(p: String) = _state.update { it.copy(period = p) }

    fun clearActionResult() = _state.update { it.copy(actionError = null, actionOk = null) }

    fun saveSettings(startingDate: String, startingBalance: String) {
        val amt = startingBalance.toDoubleOrNull() ?: return
        viewModelScope.launch {
            try {
                val resp = ApiClient.cashInHand().setSettings(
                    mapOf("startingDate" to startingDate, "startingBalance" to amt)
                )
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Settings saved") }; AppCache.invalidate("cash_in_hand"); load() }
                else _state.update { it.copy(actionError = "Save failed (${resp.code()})") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun addCashAdjustment(forDate: String, amount: String, note: String) {
        val amt = amount.toDoubleOrNull() ?: return
        viewModelScope.launch {
            try {
                val resp = ApiClient.cashInHand().addAdjustment(
                    mapOf("forDate" to forDate, "amount" to amt, "note" to note.ifBlank { null })
                )
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Adjustment saved") }; AppCache.invalidate("cash_in_hand"); load() }
                else _state.update { it.copy(actionError = "Save failed (${resp.code()})") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun addTransfer(fromId: Int?, toId: Int?, amount: String, charge: String, note: String, date: String) {
        val amt = amount.toDoubleOrNull() ?: return
        val chg = charge.toDoubleOrNull() ?: 0.0
        viewModelScope.launch {
            try {
                val resp = ApiClient.paymentAccounts().addTransfer(
                    mapOf("fromId" to fromId, "toId" to toId, "amount" to amt, "charge" to chg, "note" to note.ifBlank { null }, "date" to date)
                )
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Transfer saved") }; AppCache.invalidate("cash_in_hand"); load() }
                else _state.update { it.copy(actionError = "Save failed (${resp.code()})") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun addAccountAdjustment(accountId: Int, amount: String, note: String, date: String) {
        val amt = amount.toDoubleOrNull() ?: return
        viewModelScope.launch {
            try {
                val resp = ApiClient.paymentAccounts().addAdjustment(
                    mapOf("accountId" to accountId, "amount" to amt, "note" to note.ifBlank { null }, "date" to date)
                )
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Adjustment saved") }; AppCache.invalidate("cash_in_hand"); load() }
                else _state.update { it.copy(actionError = "Save failed (${resp.code()})") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun reconcileAccount(accountId: Int, actualBalance: String, note: String, date: String) {
        val bal = actualBalance.toDoubleOrNull() ?: return
        viewModelScope.launch {
            try {
                val resp = ApiClient.paymentAccounts().reconcile(
                    mapOf("accountId" to accountId, "actualBalance" to bal, "note" to note.ifBlank { null }, "date" to date, "confirm" to true)
                )
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Reconciled") }; AppCache.invalidate("cash_in_hand"); load() }
                else _state.update { it.copy(actionError = "Reconcile failed (${resp.code()})") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }

    fun addAccount(name: String, kind: String, startingBalance: String, startingDate: String) {
        val bal = startingBalance.toDoubleOrNull() ?: 0.0
        viewModelScope.launch {
            try {
                val resp = ApiClient.paymentAccounts().createAccount(
                    mapOf("name" to name, "kind" to kind, "startingBalance" to bal, "startingDate" to startingDate)
                )
                if (resp.isSuccessful) { _state.update { it.copy(actionOk = "Account created") }; AppCache.invalidate("cash_in_hand"); load() }
                else _state.update { it.copy(actionError = "Failed (${resp.code()})") }
            } catch (e: Exception) { _state.update { it.copy(actionError = e.message) } }
        }
    }
}

// ── Screen ────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashInHandScreen(
    onOpenDrawer: () -> Unit,
    vm: CashInHandViewModel = viewModel(),
) {
    val state by vm.state.collectAsState()

    LaunchedEffect(state.actionOk) {
        if (state.actionOk != null) {
            kotlinx.coroutines.delay(2000)
            vm.clearActionResult()
        }
    }

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = "Cash in Hand",
                onMenuClick = onOpenDrawer,
                actions = {
                    IconButton(onClick = { vm.load() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
            )
        },
        snackbarHost = {
            if (state.actionOk != null) {
                Snackbar(modifier = Modifier.padding(8.dp), containerColor = BrandGreen) {
                    Text(state.actionOk!!, color = androidx.compose.ui.graphics.Color.White)
                }
            }
            if (state.actionError != null) {
                Snackbar(modifier = Modifier.padding(8.dp), containerColor = RedNegative) {
                    Text(state.actionError!!, color = androidx.compose.ui.graphics.Color.White)
                }
            }
        }
    ) { pad ->
        val appCovering = LocalAppLoadingCovered.current
        if (state.loading && state.ledger.isEmpty() && state.accounts.isEmpty() && !appCovering) {
            SoupressoLoadingScreen("Counting the cash…")
            return@Scaffold
        }
        if (state.error != null) {
            FullScreenError(state.error!!) { vm.load() }
            return@Scaffold
        }
        if (state.loading || state.isRefreshing) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = BrandGreen, trackColor = BrandGreen.copy(alpha = 0.12f)) }

        val activeAccounts = state.accounts.filter { it.active }
        val tabTitles = listOf("All") + listOf("Cash") + activeAccounts.map { it.name }
        var selectedTab by remember { mutableStateOf(0) }
        var showAddAccountForm by remember { mutableStateOf(false) }
        val latestRow = state.ledger.lastOrNull()
        val cashBalance = latestRow?.closingBalance ?: 0.0
        val accountsTotal = activeAccounts.sumOf { it.opening + it.todaySales + it.todayTransfersNet + it.todayAdjustments }
        val totalBalance = cashBalance + accountsTotal
        var showTransferForm by remember { mutableStateOf(false) }

        Column(Modifier.fillMaxSize().padding(pad).background(MaterialTheme.colorScheme.background)) {
            // Top section (scrollable header cards)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                // Big balance card
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = BrandGreen),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text("CASH IN HAND", style = MaterialTheme.typography.labelMedium, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            formatTaka(cashBalance),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = androidx.compose.ui.graphics.Color.White,
                            fontFamily = FontFamily.Monospace,
                        )
                        if (latestRow != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "as of ${com.soupresso.cashregister.util.dateShort(latestRow.entryDate)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                            )
                        }
                        if (latestRow?.status == "pending") {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                                    .background(AmberWarn.copy(alpha = 0.22f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    "⏳ Pending — locks once tomorrow's entry is saved",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberWarn,
                                )
                            }
                        }
                    }
                }

                // MONEY ACCOUNTS grid — Cash card first, then each active account
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("MONEY ACCOUNTS", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary, modifier = Modifier.padding(bottom = 8.dp))
                    // Build a flat list: [Cash] + each active account; chunk into pairs
                    val accountCount = activeAccounts.size
                    val totalCards = 1 + accountCount // Cash + accounts
                    val rows = (totalCards + 1) / 2
                    var showReconcileFor by remember { mutableStateOf<Int?>(null) }
                    for (rowIdx in 0 until rows) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (colIdx in 0..1) {
                                val cardIdx = rowIdx * 2 + colIdx
                                when {
                                    cardIdx == 0 -> {
                                        // Cash card
                                        Card(
                                            modifier = Modifier.weight(1f),
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            elevation = CardDefaults.cardElevation(1.dp),
                                        ) {
                                            Column(Modifier.padding(12.dp)) {
                                                Text("💵 CASH", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                                                Spacer(Modifier.height(4.dp))
                                                Text(formatTaka(cashBalance), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = BrandGreen)
                                            }
                                        }
                                    }
                                    cardIdx - 1 < accountCount -> {
                                        val account = activeAccounts[cardIdx - 1]
                                        val bal = account.opening + account.todaySales + account.todayTransfersNet + account.todayAdjustments
                                        Card(
                                            modifier = Modifier.weight(1f),
                                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            elevation = CardDefaults.cardElevation(1.dp),
                                        ) {
                                            Column(Modifier.padding(12.dp)) {
                                                val icon = if (account.kind == "bkash") "📱" else "💵"
                                                Text("$icon ${account.name.uppercase()}", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                                                Spacer(Modifier.height(4.dp))
                                                Text(formatTaka(bal), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = BrandGreen)
                                                if (account.kind == "bkash") {
                                                    Spacer(Modifier.height(4.dp))
                                                    TextButton(
                                                        onClick = { showReconcileFor = account.id },
                                                        colors = ButtonDefaults.textButtonColors(contentColor = BrandGold),
                                                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                                                    ) { Text("Reconcile", style = MaterialTheme.typography.labelSmall) }
                                                }
                                            }
                                        }
                                    }
                                    else -> Box(Modifier.weight(1f))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceBetween) {
                        Text("All together (cash + accounts)", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                        Text(formatTaka(totalBalance), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                    }
                    // Reconcile sheet triggered from account card
                    val reconcileAccount = activeAccounts.firstOrNull { it.id == showReconcileFor }
                    if (reconcileAccount != null) {
                        ReconcileSheet(
                            account = reconcileAccount,
                            onSave = { bal2, note, date -> vm.reconcileAccount(reconcileAccount.id, bal2, note, date); showReconcileFor = null },
                            onDismiss = { showReconcileFor = null },
                        )
                    }
                }

                // Transfer + Add account buttons
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { showTransferForm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                        modifier = Modifier.weight(1f),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Default.SwapHoriz, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Transfer", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { showAddAccountForm = true },
                        modifier = Modifier.weight(1f),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandGreen),
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add account", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Tab row
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = BrandGreen,
                edgePadding = 8.dp,
            ) {
                tabTitles.forEachIndexed { i, title ->
                    Tab(
                        selected = selectedTab == i,
                        onClick = { selectedTab = i },
                        text = { Text(title, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
            HorizontalDivider()

            // Tab content
            when (selectedTab) {
                0 -> AllMovementsTab(state)
                1 -> CashTab(state, vm)
                else -> {
                    val account = activeAccounts.getOrNull(selectedTab - 2)
                    if (account != null) AccountTab(account, state, vm)
                }
            }
        }

        // Transfer form
        if (showTransferForm) TransferSheet(
            account = null,
            allAccounts = state.accounts,
            onSave = { from, to, amt, charge, note, date -> vm.addTransfer(from, to, amt, charge, note, date); showTransferForm = false },
            onDismiss = { showTransferForm = false },
        )

        // Add account form
        if (showAddAccountForm) AddAccountSheet(
            onSave = { name, kind, bal, date -> vm.addAccount(name, kind, bal, date); showAddAccountForm = false },
            onDismiss = { showAddAccountForm = false },
        )
    }
}

// ── Cash Tab ──────────────────────────────────────────────────────────────────

@Composable
private fun CashTab(state: CashInHandUiState, vm: CashInHandViewModel) {
    var showSetupForm by remember { mutableStateOf(false) }
    var showAdjustForm by remember { mutableStateOf(false) }
    val hasSetup = state.settings?.startingDate != null

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Starting balance prompt
        if (!hasSetup) {
            item {
                SoupressoCard {
                    CardTitle("Set Up Cash Tracking")
                    Text(
                        "Configure the starting date and balance to begin tracking cash in hand.",
                        style = MaterialTheme.typography.bodySmall,
                        color = appColors.textSecondary,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    Button(
                        onClick = { showSetupForm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Set Starting Balance") }
                }
            }
        } else {
            item {
                SoupressoCard {
                    CardTitle("Cash Ledger")
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text("Started: ${state.settings?.startingDate ?: ""}", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                        TextButton(onClick = { showSetupForm = true }) { Text("Edit", style = MaterialTheme.typography.labelSmall, color = BrandGreen) }
                    }
                }
            }
        }

        // Period filter — matches web: 7d / 14d / 30d / Month / All
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("7d" to "7 days", "14d" to "14 days", "30d" to "30 days", "month" to "This month", "all" to "All time").forEach { (key, label) ->
                    FilterChip(
                        selected = state.period == key,
                        onClick = { vm.setPeriod(key) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = androidx.compose.ui.graphics.Color.White),
                    )
                }
            }
        }

        // Ledger rows
        val today = java.time.LocalDate.now()
        val ledgerRows = when (state.period) {
            "7d" -> state.ledger.takeLast(7)
            "14d" -> state.ledger.takeLast(14)
            "30d" -> state.ledger.takeLast(30)
            "month" -> state.ledger.filter {
                try {
                    val d = if (it.entryDate.length > 10) java.time.ZonedDateTime.parse(it.entryDate).toLocalDate() else java.time.LocalDate.parse(it.entryDate)
                    d.month == today.month && d.year == today.year
                } catch (_: Exception) { false }
            }
            else -> state.ledger
        }

        if (ledgerRows.isEmpty()) {
            item { EmptyState("💵", "No ledger data", "Save daily entries to see cash flow here") }
        } else {
            // Summary card
            item {
                val opening = ledgerRows.first().openingBalance
                val closing = ledgerRows.last().closingBalance
                val cashMoved = ledgerRows.sumOf { it.dayDelta }
                val adjustments = ledgerRows.sumOf { it.adjustmentDelta }
                val avgPerDay = if (ledgerRows.size > 1) (closing - opening) / ledgerRows.size else 0.0
                SoupressoCard {
                    CardTitle("Summary — ${ledgerRows.size} days")
                    CalcRow("Opening", opening)
                    CalcRow("Cash in/out", cashMoved, isPositive = cashMoved >= 0)
                    if (adjustments != 0.0) CalcRow("Adjustments", adjustments, isPositive = adjustments >= 0)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    CalcRow("Closing", closing, isResult = true, isPositive = closing >= 0)
                    if (ledgerRows.size > 1) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${ledgerRows.size} days · avg per day ${if (avgPerDay >= 0) "+" else ""}${formatTaka(avgPerDay)}",
                            style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary,
                        )
                    }
                }
            }
            // Ledger table
            item {
                SoupressoCard {
                    CardTitle("Ledger")
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                        Text("DATE", Modifier.weight(2f), style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, fontFamily = FontFamily.Monospace)
                        Text("OPENING", Modifier.weight(2f), style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, fontFamily = FontFamily.Monospace)
                        Text("DAY", Modifier.weight(1.5f), style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, fontFamily = FontFamily.Monospace)
                        Text("CLOSING", Modifier.weight(2f), style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
                    }
                    HorizontalDivider(color = appColors.borderLight)
                    ledgerRows.takeLast(30).forEach { row ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val isPending = row.status == "pending"
                            Text(row.entryDate.take(10).takeLast(5), Modifier.weight(2f), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = if (isPending) AmberWarn else appColors.textPrimary)
                            Text(formatTaka(row.openingBalance), Modifier.weight(2f), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = appColors.textSecondary)
                            Text(formatDelta(row.dayDelta), Modifier.weight(1.5f), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = if (row.dayDelta >= 0) GreenPositive else RedNegative)
                            Text(
                                formatTaka(row.closingBalance), Modifier.weight(2f),
                                style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                                fontWeight = if (isPending) FontWeight.Bold else FontWeight.Normal,
                                color = if (isPending) AmberWarn else appColors.textPrimary,
                                textAlign = TextAlign.End,
                            )
                        }
                        HorizontalDivider(color = appColors.borderLight.copy(alpha = 0.5f))
                    }
                }
            }
        }

        // Add adjustment button
        item {
            Button(
                onClick = { showAdjustForm = true },
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Add Reconciliation Adjustment")
            }
        }
    }

    if (showSetupForm) SetupBalanceSheet(onSave = { d, b -> vm.saveSettings(d, b); showSetupForm = false }, onDismiss = { showSetupForm = false })
    if (showAdjustForm) CashAdjustSheet(onSave = { d, a, n -> vm.addCashAdjustment(d, a, n); showAdjustForm = false }, onDismiss = { showAdjustForm = false })
}

// ── Account Tab ───────────────────────────────────────────────────────────────

@Composable
private fun AccountTab(account: PaymentAccount, state: CashInHandUiState, vm: CashInHandViewModel) {
    var showTransferForm by remember { mutableStateOf(false) }
    var showAdjustForm by remember { mutableStateOf(false) }
    var showReconcileForm by remember { mutableStateOf(false) }
    var transferPrefill by remember { mutableStateOf<TransferPrefill?>(null) }
    val accountMovements = state.movements.filter { m ->
        when (m.type) {
            "transfer" -> m.fromId == account.id || m.toId == account.id
            else -> m.accountId == account.id
        }
    }.sortedByDescending { it.date }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SoupressoCard {
                CardTitle(account.name)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Column {
                        Text("Opening Today", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                        Text(formatTaka(account.opening), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Balance", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                        val balance = account.balance ?: (account.opening + account.todaySales + account.todayTransfersNet + account.todayAdjustments)
                        Text(formatTaka(balance), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = BrandGreen)
                    }
                }
                if (account.todaySales != 0.0 || account.todayTransfersNet != 0.0 || account.todayAdjustments != 0.0) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    if (account.todaySales != 0.0) CalcRow("Sales", account.todaySales)
                    if (account.todayTransfersNet != 0.0) CalcRow("Transfers Net", account.todayTransfersNet)
                    if (account.todayAdjustments != 0.0) CalcRow("Adjustments", account.todayAdjustments)
                }
            }
        }

        if (account.kind == "bkash" && state.bkashApp != null) item {
            BkashAppCard(state.bkashApp, onRecord = { c ->
                transferPrefill = TransferPrefill(c.date, c.amount.toString(), c.fee?.toString() ?: "", "bKash cash-out")
                showTransferForm = true
            })
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { transferPrefill = null; showTransferForm = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandGreen),
                ) { Text("Transfer", style = MaterialTheme.typography.labelSmall) }
                OutlinedButton(
                    onClick = { showAdjustForm = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandGreen),
                ) { Text("Adjust", style = MaterialTheme.typography.labelSmall) }
                if (account.kind == "bkash") {
                    OutlinedButton(
                        onClick = { showReconcileForm = true },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandGold),
                    ) { Text("Reconcile", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }

        if (accountMovements.isEmpty()) {
            item { EmptyState("📋", "No activity", "No movements recorded for this account") }
        } else {
            item { Text("Activity", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
            items(accountMovements.take(50)) { m ->
                MovementRow(m, account)
            }
        }
    }

    if (showTransferForm) TransferSheet(
        account = account,
        allAccounts = state.accounts,
        prefill = transferPrefill,
        onSave = { from, to, amt, charge, note, date -> vm.addTransfer(from, to, amt, charge, note, date); showTransferForm = false; transferPrefill = null },
        onDismiss = { showTransferForm = false; transferPrefill = null },
    )
    if (showAdjustForm) AccountAdjustSheet(
        account = account,
        onSave = { amt, note, date -> vm.addAccountAdjustment(account.id, amt, note, date); showAdjustForm = false },
        onDismiss = { showAdjustForm = false },
    )
    if (showReconcileForm) ReconcileSheet(
        account = account,
        onSave = { bal, note, date -> vm.reconcileAccount(account.id, bal, note, date); showReconcileForm = false },
        onDismiss = { showReconcileForm = false },
    )
}

@Composable
private fun MovementRow(m: AccountMovement, account: PaymentAccount) {
    val isOut = m.type == "transfer" && m.fromId == account.id
    val amt = if (m.type == "transfer" && isOut) -m.amount else m.amount
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val label = when (m.type) {
                "sale" -> "Sale"
                "transfer" -> if (isOut) "→ ${m.to ?: "Cash"}" else "← ${m.from ?: "Cash"}"
                "relay" -> "Relay${if (m.sender != null) " (${m.sender})" else ""}"
                "adjustment" -> "Adjustment${if (m.note != null) ": ${m.note}" else ""}"
                else -> m.type
            }
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text(m.date, style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
        }
        Text(
            formatTaka(amt),
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            color = if (amt >= 0) GreenPositive else RedNegative,
        )
    }
}

// ── All Movements Tab ─────────────────────────────────────────────────────────

@Composable
private fun AllMovementsTab(state: CashInHandUiState) {
    val sorted = state.movements.sortedByDescending { it.date }.take(100)
    if (sorted.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState("📊", "No movements", "Transfers, sales and adjustments will appear here")
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        items(sorted) { m ->
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    val label = when (m.type) {
                        "sale" -> "Sale — ${m.account ?: "Cash"}"
                        "transfer" -> "${m.from ?: "Cash"} → ${m.to ?: "Cash"}"
                        "relay" -> "Relay — ${m.account ?: ""}"
                        "adjustment" -> "Adj — ${m.account ?: "Cash"}${if (m.note != null) ": ${m.note}" else ""}"
                        else -> m.type
                    }
                    Text(label, style = MaterialTheme.typography.bodySmall, color = appColors.textPrimary)
                    Text(m.date, style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                }
                Text(
                    formatTaka(m.amount),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (m.type == "adjustment") AmberWarn else appColors.textPrimary,
                )
            }
            HorizontalDivider(color = appColors.borderLight)
        }
    }
}

// ── Form Sheets ───────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetupBalanceSheet(onSave: (String, String) -> Unit, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(todayStr()) }
    var balance by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp).navigationBarsPadding()) {
            Text("Starting Balance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Starting Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(8.dp))
            NumberTextField(balance, { balance = it }, "Starting Balance ৳")
            Spacer(Modifier.height(16.dp))
            Button(onClick = { onSave(date, balance) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White), enabled = date.isNotBlank() && balance.isNotBlank()) {
                Text("Save")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CashAdjustSheet(onSave: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var date by remember { mutableStateOf(todayStr()) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp).navigationBarsPadding()) {
            Text("Cash Adjustment", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(8.dp))
            NumberTextField(amount, { amount = it }, "Amount ৳ (use negative for shortfall)")
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (reason)") }, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(16.dp))
            Button(onClick = { onSave(date, amount, note) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White), enabled = amount.isNotBlank()) {
                Text("Save Adjustment")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransferSheet(
    account: PaymentAccount?,
    allAccounts: List<PaymentAccount>,
    onSave: (Int?, Int?, String, String, String, String) -> Unit,
    onDismiss: () -> Unit,
    prefill: TransferPrefill? = null,
) {
    var date by remember { mutableStateOf(prefill?.date ?: todayStr()) }
    var amount by remember { mutableStateOf(prefill?.amount ?: "") }
    var charge by remember { mutableStateOf(prefill?.charge ?: "") }
    var note by remember { mutableStateOf(prefill?.note ?: "") }
    // "in" = Cash→this, "out" = this→Cash. A prefilled one is a cash-out: money leaves the account into cash.
    var direction by remember { mutableStateOf(if (prefill != null) "out" else "in") }
    // Other account options (not this one)
    val others = if (account != null) allAccounts.filter { it.id != account.id } else allAccounts
    // Nothing is picked up front: a pre-selected account that is this very account would send it to itself.
    var selectedOtherId by remember { mutableStateOf<Int?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Text("Transfer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            if (account != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = direction == "in", onClick = { direction = "in" }, label = { Text("Cash → ${account.name}") }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = androidx.compose.ui.graphics.Color.White))
                FilterChip(selected = direction == "out", onClick = { direction = "out" }, label = { Text("${account.name} → Cash") }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = androidx.compose.ui.graphics.Color.White))
            }
            } else {
                Text("From → To", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
            }
            if (others.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Or transfer to/from another account:", style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary)
                others.forEach { acc ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selectedOtherId == acc.id, onClick = { selectedOtherId = if (selectedOtherId == acc.id) null else acc.id }, colors = RadioButtonDefaults.colors(selectedColor = BrandGreen))
                        Text(acc.name, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(8.dp))
            NumberTextField(amount, { amount = it }, "Amount ৳")
            Spacer(Modifier.height(8.dp))
            NumberTextField(charge, { charge = it }, "Charge ৳ (optional)")
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val from = if (selectedOtherId != null) selectedOtherId else if (direction == "out") account?.id else null
                    val to = if (selectedOtherId != null) account?.id else if (direction == "in") account?.id else null
                    onSave(from, to, amount, charge, note, date)
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                enabled = amount.isNotBlank(),
            ) { Text("Save Transfer") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountAdjustSheet(
    account: PaymentAccount,
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var date by remember { mutableStateOf(todayStr()) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp).navigationBarsPadding()) {
            Text("Adjust ${account.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(8.dp))
            NumberTextField(amount, { amount = it }, "Adjustment Amount ৳")
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note / reason") }, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(16.dp))
            Button(onClick = { onSave(amount, note, date) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White), enabled = amount.isNotBlank()) {
                Text("Save Adjustment")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReconcileSheet(
    account: PaymentAccount,
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var date by remember { mutableStateOf(todayStr()) }
    var actualBalance by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val ledgerBalance = account.opening + account.todaySales + account.todayTransfersNet + account.todayAdjustments
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp).navigationBarsPadding()) {
            Text("Reconcile ${account.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text("Ledger balance: ${formatTaka(ledgerBalance)}", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Date (YYYY-MM-DD)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(8.dp))
            NumberTextField(actualBalance, { actualBalance = it }, "Actual Balance in Account ৳")
            if (actualBalance.isNotBlank()) {
                val diff = (actualBalance.toDoubleOrNull() ?: 0.0) - ledgerBalance
                Text("Difference: ${formatTaka(diff)}", style = MaterialTheme.typography.bodySmall, color = if (diff == 0.0) appColors.textSecondary else if (diff > 0) GreenPositive else RedNegative)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note / reason") }, modifier = Modifier.fillMaxWidth(), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen))
            Spacer(Modifier.height(16.dp))
            Button(onClick = { onSave(actualBalance, note, date) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White), enabled = actualBalance.isNotBlank()) {
                Text("Confirm Reconciliation")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddAccountSheet(onSave: (String, String, String, String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("other") }
    var startingBalance by remember { mutableStateOf("0") }
    var startingDate by remember { mutableStateOf(todayStr()) }
    val kinds = listOf("bkash", "bank", "other")
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        NumpadHost {
        Column(Modifier.padding(16.dp).navigationBarsPadding()) {
            Text("Add Payment Account", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Account Name") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
            )
            Spacer(Modifier.height(8.dp))
            Text("Account Type", style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                kinds.forEach { k ->
                    FilterChip(
                        selected = kind == k, onClick = { kind = k },
                        label = { Text(k.replaceFirstChar { it.uppercase() }) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BrandGreen.copy(alpha = 0.15f),
                            selectedLabelColor = BrandGreen,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            NumpadTextField(startingBalance, { startingBalance = it }, "Starting Balance ৳", Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = startingDate, onValueChange = { startingDate = it },
                label = { Text("Starting Date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onSave(name, kind, startingBalance, startingDate) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = androidx.compose.ui.graphics.Color.White),
                enabled = name.isNotBlank() && startingDate.isNotBlank(),
            ) { Text("Create Account") }
        }
        } // end NumpadHost
    }
}

private fun formatDelta(d: Double): String {
    val sign = if (d >= 0) "+" else ""
    return "$sign${formatTaka(d)}"
}


/** Values a transfer sheet starts with (e.g. from a bKash cash-out message). */
private data class TransferPrefill(val date: String, val amount: String, val charge: String, val note: String)

@Composable
private fun BkashAppCard(app: BkashApp, onRecord: (BkashCashOut) -> Unit) {
    val open = app.cashOuts.filter { !it.recorded }
    if (app.balance == null && open.isEmpty()) return
    SoupressoCard {
        CardTitle("📱 What bKash says")
        app.balance?.let { b ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("bKash app balance", style = MaterialTheme.typography.bodyMedium)
                Text(formatTaka(b.amount), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = BrandGreen)
            }
            Text(
                "From the bKash message of ${dateNice(b.date)}${b.time?.let { ", $it" } ?: ""} · books that day ${formatTaka(b.booksThatDay)}",
                style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary,
            )
            if (kotlin.math.abs(b.difference) >= 1.0) {
                Text(
                    "Difference ${if (b.difference > 0) "+" else ""}${formatTaka(b.difference)} — small gaps during the day are normal; one that stays means a missing transfer, fee or correction.",
                    style = MaterialTheme.typography.bodySmall, color = RedNegative,
                )
            } else {
                Text("✓ Matches the books", style = MaterialTheme.typography.bodySmall, color = GreenPositive)
            }
        }
        open.forEach { c ->
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Cash-out ${formatTaka(c.amount)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("${dateNice(c.date)}${c.time?.let { ", $it" } ?: ""} · no transfer entered yet", style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
                }
                OutlinedButton(onClick = { onRecord(c) }, colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandGreen)) {
                    Text("Record", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
