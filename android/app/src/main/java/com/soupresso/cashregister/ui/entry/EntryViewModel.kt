package com.soupresso.cashregister.ui.entry

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.data.cache.AppCache
import com.soupresso.cashregister.data.model.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val DRAFT_PREFS = "entry_drafts"
private const val DRAFT_TTL_MS = 72L * 60 * 60 * 1000
private val gson = Gson()

enum class WizardStep { BOX_COUNT, BAZAR, SALES, TALLY, BAZAR_ADVANCE, BHANGTI, REVIEW }

data class EntryState(
    val loading: Boolean = true,
    // The Box count opens as soon as the day's own entry arrives; the catalog, accounts, bazar plans, relay and
    // cash balance load behind it. While this is true the later steps show a loading card and Save is blocked.
    val backgroundLoading: Boolean = true,
    val backgroundError: String? = null,
    val saving: Boolean = false,
    val error: String? = null,
    val saveError: String? = null,
    val savedOk: Boolean = false,
    val isDirty: Boolean = false,
    val date: String = todayStr(),
    val isOffDay: Boolean = false,
    val step: WizardStep = WizardStep.BOX_COUNT,

    // Step 1 — Box count
    val boxMode: String = "denom",            // "denom" | "total"
    val denominations: Map<Int, Int> = STANDARD_DENOMINATIONS.associateWith { 0 },
    val totalDirect: String = "",
    val bhangtiFromHome: String = "",

    // Step 2 — Settle yesterday's bazar
    val bazarCatalog: List<BazarItem> = emptyList(),
    val bazarAdvanceReceived: String = "",
    val actualEntryMode: String = "items",    // "items" | "simple"
    val actualLines: List<EditableBazarLine> = emptyList(),
    val actualAdjustment: String = "",
    val actualSimpleAmount: String = "",
    val bazarTakenFromBox: String = "",
    val otherCashOutBeforeCounting: String = "",

    // Step 3 — Sales
    val openingBhangti: String = "",
    val accounts: List<PaymentAccount> = emptyList(),
    val accountSalesInput: Map<Int, String> = emptyMap(),
    val relayPayments: List<BkashPayment> = emptyList(),

    // Step 4 (optional) — Sales tally from the paper slip. Saved to the sales-tally tables with the entry,
    // and only the items the user touched are written.
    val tallyRows: List<TallyRow> = emptyList(),
    val tallyLoading: Boolean = false,
    val tallyError: String? = null,
    val menuItems: List<MenuItem> = emptyList(),   // every menu item incl. hidden ones — the Manage items sheet
    val menuBusy: Boolean = false,
    val menuError: String? = null,

    // Step 5 — Tomorrow's bazar
    val plannedEntryMode: String = "items",   // "items" | "simple"
    val plannedLines: List<EditableBazarLine> = emptyList(),
    val nextAdjustment: String = "",
    val nextSimpleAmount: String = "",

    // Step 6 — Bhangti kept for tomorrow. Only denominations the user touched are stored here;
    // the rest follow the live defaults (marked for ৳20 and under, qty = today's box count).
    val nextBhangtiMode: String = "denom",    // "denom" | "total"
    val nextBhangti: String = "",
    val nextBhangtiDenominations: Map<Int, BhangtiDenomEntry> = emptyMap(),

    // Step 7 — Review
    val notes: String = "",
    val closedBy: Set<String> = emptySet(),
    val cashInHandOpening: Double? = null,
    val cashTransfersToday: Double = 0.0,

    // Carry forward from the previous entry (display only)
    val carryOpeningBhangti: Double = 0.0,
    val carryBazarAdvance: Double = 0.0,
    val carryFromDate: String? = null,

    // Unsaved draft found on load — shown as a restore prompt until acted on
    val pendingDraft: EntryDraft? = null,
) {
    private fun num(s: String) = s.toDoubleOrNull() ?: 0.0

    val totalCounted: Double
        get() = if (boxMode == "denom") denominationTotal(denominations) else num(totalDirect)

    val actualItemsTotal: Double get() = actualLines.sumOf { it.lineTotal }
    val effectiveActualCost: Double
        get() = if (actualEntryMode == "items") actualItemsTotal + num(actualAdjustment) else num(actualSimpleAmount)

    val plannedItemsTotal: Double get() = plannedLines.sumOf { it.lineTotal }
    val effectiveNextAdvance: Double
        get() = if (plannedEntryMode == "items") plannedItemsTotal + num(nextAdjustment) else num(nextSimpleAmount)

    fun bhangtiEntry(d: Int): BhangtiDenomEntry =
        nextBhangtiDenominations[d] ?: BhangtiDenomEntry(marked = d <= 20, qty = denominations[d] ?: 0)

    val nextBhangtiFromDenoms: Double
        get() = STANDARD_DENOMINATIONS.sumOf { d -> bhangtiEntry(d).let { if (it.marked) d.toDouble() * it.qty else 0.0 } }
    val effectiveNextBhangti: Double
        get() = if (nextBhangtiMode == "denom") nextBhangtiFromDenoms else num(nextBhangti)

    val digitalTotal: Double get() = accounts.sumOf { num(accountSalesInput[it.id] ?: "") }

    /** Today's total sales as the Sales step shows it (box + accounts) — what the paper slip is checked against. */
    val todaysSalesAll: Double get() = summary().totalSales + digitalTotal
    val tallyExpected: Double get() = tallyRows.sumOf { it.soldQty() * it.price }
    val tallyHasData: Boolean get() = tallyRows.any { it.soldQty() > 0 }
    val tallyTouched: Boolean get() = tallyRows.any { it.touched }

    fun summary(): CashSummary = computeCashSummary(
        totalCounted = totalCounted,
        openingBhangti = num(openingBhangti),
        bazarAdvanceReceived = num(bazarAdvanceReceived),
        bazarActualCost = effectiveActualCost,
        bazarTakenFromBox = num(bazarTakenFromBox),
        otherCashOutBeforeCounting = num(otherCashOutBeforeCounting),
        nextBazarAdvance = effectiveNextAdvance,
        nextBhangti = effectiveNextBhangti,
    )
}

val STAFF_NAMES = listOf(
    "Ashraful", "Shagor", "Shaibal", "Sadman", "Arman (Josh)", "Arman Mahmud",
    "Himel", "Hridoy", "Zamil", "Ezaz", "Shakil", "Limon", "Nazmul Rabbi",
    "Supto", "Chef (Sujit)",
)

// Cached bundle for a single daily entry page load
private data class EntryCached(
    val entryBody: EntryApiResponse?,
    val accountsBody: PaymentAccountsResponse?,
    val bazarBody: BazarItemsResponse?,
    val relayBody: BkashRelayResponse?,
    val actualPlanBody: BazarPlanResponse?,
    val plannedTodayBody: BazarPlanResponse?,
    val plannedTomorrowBody: BazarPlanResponse?,
    val recurringBody: BazarRecurringResponse?,
)

class EntryViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs by lazy { app.getSharedPreferences(DRAFT_PREFS, Context.MODE_PRIVATE) }
    private val _state = MutableStateFlow(EntryState())
    val state = _state.asStateFlow()
    private var lineCounter = 0

    init { loadEntry(todayStr()) }

    // ── Draft helpers ───────────────────────────────────────────────────────────
    // Drafts live on this device only. The server's draft table is shared with the web app, which
    // stores a different payload shape — writing Android drafts there could break the web wizard.

    private fun buildDraft(s: EntryState) = EntryDraft(
        date = s.date,
        savedAt = System.currentTimeMillis(),
        step = s.step.name,
        isOffDay = s.isOffDay,
        boxMode = s.boxMode,
        totalDirect = s.totalDirect,
        denominations = s.denominations.mapKeys { it.key.toString() },
        actualEntryMode = s.actualEntryMode,
        actualSimpleAmount = s.actualSimpleAmount,
        actualAdjustment = s.actualAdjustment,
        actualLines = s.actualLines.map { DraftBazarLine(it.key, it.itemId, it.name, it.unit, it.quantity, it.unitPrice) },
        plannedEntryMode = s.plannedEntryMode,
        nextSimpleAmount = s.nextSimpleAmount,
        nextAdjustment = s.nextAdjustment,
        plannedLines = s.plannedLines.map { DraftBazarLine(it.key, it.itemId, it.name, it.unit, it.quantity, it.unitPrice) },
        accountSalesInput = s.accountSalesInput.entries.associate { it.key.toString() to it.value },
        openingBhangti = s.openingBhangti,
        bazarAdvanceReceived = s.bazarAdvanceReceived,
        bazarTakenFromBox = s.bazarTakenFromBox,
        otherCashOutBeforeCounting = s.otherCashOutBeforeCounting,
        nextBhangti = s.nextBhangti,
        nextBhangtiMode = s.nextBhangtiMode,
        nextBhangtiDenominations = s.nextBhangtiDenominations.entries.associate { it.key.toString() to it.value },
        bhangtiFromHome = s.bhangtiFromHome,
        notes = s.notes,
        closedBy = s.closedBy.toList(),
    )

    private fun saveDraftToPrefs(draft: EntryDraft) {
        prefs.edit().putString("draft_${draft.date}", gson.toJson(draft)).apply()
    }

    private fun loadDraftFromPrefs(date: String): EntryDraft? {
        val json = prefs.getString("draft_$date", null) ?: return null
        return try {
            val draft = gson.fromJson(json, EntryDraft::class.java)
            if (System.currentTimeMillis() - draft.savedAt > DRAFT_TTL_MS) {
                clearDraftFromPrefs(date); null
            } else draft
        } catch (_: Exception) { null }
    }

    private fun clearDraftFromPrefs(date: String) {
        prefs.edit().remove("draft_$date").apply()
    }

    fun saveDraft() {
        val s = _state.value
        if (!s.isDirty) return
        val draft = buildDraft(s)
        saveDraftToPrefs(draft)
        _state.update { it.copy(isDirty = false, pendingDraft = draft) }
    }

    fun discardDraft() {
        clearDraftFromPrefs(_state.value.date)
        _state.update { it.copy(pendingDraft = null) }
    }

    fun discardChanges() {
        val date = _state.value.date
        clearDraftFromPrefs(date)
        loadEntry(date)
    }

    fun restoreDraft() {
        val draft = _state.value.pendingDraft ?: return
        val catalog = _state.value.bazarCatalog
        val byId = catalog.associateBy { it.id }

        fun draftToLine(d: DraftBazarLine): EditableBazarLine {
            val cat = if (d.itemId != null) byId[d.itemId] else null
            return EditableBazarLine(
                key = d.key, itemId = d.itemId, name = d.name,
                nameBn = cat?.nameBn, icon = cat?.icon,
                unit = d.unit, unitOptions = unitOptionsFor(cat, d.unit),
                quantity = d.quantity, unitPrice = d.unitPrice,
                unitBased = cat?.unitBased ?: true,
            )
        }

        val step = try { WizardStep.valueOf(draft.step) } catch (_: Exception) { WizardStep.BOX_COUNT }
        val denoms = STANDARD_DENOMINATIONS.associateWith { draft.denominations[it.toString()] ?: 0 }
        val bhangtiOverrides = draft.nextBhangtiDenominations.entries
            .mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }.toMap()
        val accountSalesInput = draft.accountSalesInput.entries
            .associate { (k, v) -> (k.toIntOrNull() ?: 0) to v }

        _state.update { s ->
            s.copy(
                pendingDraft = null,
                isDirty = true,
                step = step,
                isOffDay = draft.isOffDay,
                boxMode = draft.boxMode,
                totalDirect = draft.totalDirect,
                denominations = denoms,
                actualEntryMode = draft.actualEntryMode,
                actualSimpleAmount = draft.actualSimpleAmount,
                actualAdjustment = draft.actualAdjustment,
                actualLines = draft.actualLines.map { draftToLine(it) },
                plannedEntryMode = draft.plannedEntryMode,
                nextSimpleAmount = draft.nextSimpleAmount,
                nextAdjustment = draft.nextAdjustment,
                plannedLines = draft.plannedLines.map { draftToLine(it) },
                accountSalesInput = if (accountSalesInput.isEmpty()) s.accountSalesInput else accountSalesInput,
                openingBhangti = draft.openingBhangti.ifBlank { s.openingBhangti },
                bazarAdvanceReceived = draft.bazarAdvanceReceived,
                bazarTakenFromBox = draft.bazarTakenFromBox,
                otherCashOutBeforeCounting = draft.otherCashOutBeforeCounting,
                nextBhangti = draft.nextBhangti,
                nextBhangtiMode = draft.nextBhangtiMode,
                nextBhangtiDenominations = bhangtiOverrides,
                bhangtiFromHome = draft.bhangtiFromHome,
                notes = draft.notes,
                closedBy = draft.closedBy.toSet(),
            )
        }
    }

    // Called from EntryListViewModel to warm the cache for nearby days
    fun prefetchInBackground(date: String) {
        viewModelScope.launch {
            val key = "entry_detail_$date"
            if (AppCache.getStale<EntryCached>(key) != null) return@launch
            try {
                val tomorrow = shiftDateStr(date, 1)
                val entry = async { ApiClient.entries().getEntry(date) }
                val accounts = async { ApiClient.paymentAccounts().getAccounts(date) }
                val bazar = async { ApiClient.bazar().getItems() }
                val relay = async { ApiClient.paymentAccounts().getRelay(date) }
                val actualPlan = async { ApiClient.bazar().getPlan(date, "actual") }
                val plannedToday = async { ApiClient.bazar().getPlan(date, "planned") }
                val plannedTomorrow = async { ApiClient.bazar().getPlan(tomorrow, "planned") }
                val recurring = async { ApiClient.bazar().getRecurring() }
                val bundle = EntryCached(
                    entry.await().body(), accounts.await().body(), bazar.await().body(),
                    relay.await().body(), actualPlan.await().body(), plannedToday.await().body(),
                    plannedTomorrow.await().body(), recurring.await().body(),
                )
                if (bundle.isComplete()) AppCache.put(key, bundle)
            } catch (_: Exception) {}
        }
    }

    // A bundle with a failed request (null body) must never be cached — that is how an expired
    // session or a server hiccup used to turn into "empty" data that stuck around.
    private fun EntryCached.isComplete() =
        entryBody != null && accountsBody != null && bazarBody != null && relayBody != null &&
            actualPlanBody != null && plannedTodayBody != null && plannedTomorrowBody != null && recurringBody != null

    private var loadGeneration = 0

    fun loadEntry(date: String) {
        val generation = ++loadGeneration
        viewModelScope.launch {
            _state.update { it.copy(loading = true, backgroundLoading = true, backgroundError = null, error = null, date = date, isDirty = false) }
            try {
                // Fresh data every time we open a day: the numbers here drive cash decisions, so we never
                // trust an old in-memory copy over the server.
                // Start everything at once, but wait only for the day's own entry before showing the Box count.
                val entryD = async { ApiClient.entries().getEntry(date) }
                val rest = startBackgroundRequests(date)
                val entryBody = entryD.await().body()
                if (entryBody == null) {
                    _state.update { it.copy(loading = false, error = "Could not load this day. Check your connection and retry.") }
                    return@launch
                }
                if (generation != loadGeneration) return@launch
                showEntryNow(date, entryBody)
                loadTally(date)
                finishBackground(date, generation, entryBody, rest)
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = "Failed to load: ${e.message}") }
            }
        }
    }

    /** Everything except the entry itself — fetched in parallel while the Box count is already on screen. */
    private class BackgroundRequests(
        val accounts: kotlinx.coroutines.Deferred<retrofit2.Response<PaymentAccountsResponse>>,
        val bazar: kotlinx.coroutines.Deferred<retrofit2.Response<BazarItemsResponse>>,
        val relay: kotlinx.coroutines.Deferred<retrofit2.Response<BkashRelayResponse>>,
        val actualPlan: kotlinx.coroutines.Deferred<retrofit2.Response<BazarPlanResponse>>,
        val plannedToday: kotlinx.coroutines.Deferred<retrofit2.Response<BazarPlanResponse>>,
        val plannedTomorrow: kotlinx.coroutines.Deferred<retrofit2.Response<BazarPlanResponse>>,
        val recurring: kotlinx.coroutines.Deferred<retrofit2.Response<BazarRecurringResponse>>,
        val cash: kotlinx.coroutines.Deferred<CashInHandResponse?>,
    )

    private fun kotlinx.coroutines.CoroutineScope.startBackgroundRequests(date: String): BackgroundRequests {
        val tomorrow = shiftDateStr(date, 1)
        return BackgroundRequests(
            accounts = async { ApiClient.paymentAccounts().getAccounts(date) },
            bazar = async { ApiClient.bazar().getItems() },
            relay = async { ApiClient.paymentAccounts().getRelay(date) },
            actualPlan = async { ApiClient.bazar().getPlan(date, "actual") },
            plannedToday = async { ApiClient.bazar().getPlan(date, "planned") },
            plannedTomorrow = async { ApiClient.bazar().getPlan(tomorrow, "planned") },
            recurring = async { ApiClient.bazar().getRecurring() },
            cash = async { try { ApiClient.cashInHand().get(shiftDateStr(date, -1), shiftDateStr(date, -1)).body() } catch (_: Exception) { null } },
        )
    }

    private fun money(v: Double?) = v?.takeIf { it != 0.0 }?.let(::fmt2) ?: ""

    /** Phase 1: the fields that come from the day's own entry — enough for the Box count and Bhangti. */
    private fun showEntryNow(date: String, entryBody: EntryApiResponse) {
        val existingEntry = entryBody.entry
        val carry = entryBody.carryForward
        val denoms = STANDARD_DENOMINATIONS.associateWith { d -> existingEntry?.denominations?.get(d.toString()) ?: 0 }
        val boxMode = if (existingEntry != null && existingEntry.denominations == null) "total" else "denom"
        // Saved next-bhangti breakdown becomes the user's explicit choices; with none saved the
        // live defaults apply (marked ≤ ৳20, quantities from today's count).
        val savedBhangti = existingEntry?.nextBhangtiDenominations
        val bhangtiOverrides: Map<Int, BhangtiDenomEntry> = savedBhangti
            ?.entries?.mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v } }?.toMap() ?: emptyMap()
        val nextBhangtiMode = if (existingEntry != null && savedBhangti == null) "total" else "denom"

        _state.update { s ->
            s.copy(
                loading = false,
                isOffDay = existingEntry?.isOffDay ?: false,
                boxMode = boxMode,
                denominations = denoms,
                totalDirect = if (boxMode == "total") money(existingEntry?.totalCounted) else "",
                bhangtiFromHome = money(existingEntry?.bhangtiFromHome),
                bazarAdvanceReceived = money(existingEntry?.bazarAdvanceReceived ?: carry?.bazarAdvanceReceived),
                bazarTakenFromBox = money(existingEntry?.bazarTakenFromBox),
                otherCashOutBeforeCounting = money(existingEntry?.otherCashOutBeforeCounting),
                openingBhangti = money(existingEntry?.openingBhangti ?: carry?.openingBhangti),
                nextBhangtiMode = nextBhangtiMode,
                nextBhangti = money(existingEntry?.nextBhangti),
                nextBhangtiDenominations = bhangtiOverrides,
                notes = existingEntry?.notes ?: "",
                closedBy = existingEntry?.closedBy?.toSet() ?: emptySet(),
                carryOpeningBhangti = carry?.openingBhangti ?: 0.0,
                carryBazarAdvance = carry?.bazarAdvanceReceived ?: 0.0,
                carryFromDate = carry?.fromDate,
                // not known yet — cleared so nothing from the previously open day lingers
                bazarCatalog = emptyList(), actualLines = emptyList(), plannedLines = emptyList(),
                actualEntryMode = "simple", plannedEntryMode = "simple",
                actualAdjustment = "", nextAdjustment = "",
                actualSimpleAmount = money(existingEntry?.bazarActualCost),
                nextSimpleAmount = money(existingEntry?.nextBazarAdvance),
                accounts = emptyList(), accountSalesInput = emptyMap(), relayPayments = emptyList(),
                cashInHandOpening = null, cashTransfersToday = 0.0,
                step = WizardStep.BOX_COUNT,
                isDirty = false,
                pendingDraft = null,
                tallyRows = emptyList(),
                tallyError = null,
            )
        }
    }

    private var backgroundJob: kotlinx.coroutines.Job? = null

    /** Phase 2: wait for the rest and fill in what depends on it. Edits made meanwhile (Box, Bhangti…) are kept. */
    private suspend fun finishBackground(date: String, generation: Int, entryBody: EntryApiResponse, r: BackgroundRequests) {
        try {
            val accountsBody = r.accounts.await().body()
            val bazarBody = r.bazar.await().body()
            val relayBody = r.relay.await().body()
            val actualPlanBody = r.actualPlan.await().body()
            val plannedTodayBody = r.plannedToday.await().body()
            val plannedTomorrowBody = r.plannedTomorrow.await().body()
            val recurringBody = r.recurring.await().body()
            val cash = r.cash.await()
            if (generation != loadGeneration) return
            // A failed request (null body) must never become "empty" data — that is how an expired session
            // once turned into an empty catalog. Show a retry instead and keep Save blocked.
            if (accountsBody == null || bazarBody == null || relayBody == null || actualPlanBody == null ||
                plannedTodayBody == null || plannedTomorrowBody == null || recurringBody == null) {
                _state.update { it.copy(backgroundLoading = false, backgroundError = "Couldn't load the rest of this day (catalog, accounts, bazar lists). Check your connection and retry.") }
                return
            }
            AppCache.put("entry_detail_$date", EntryCached(entryBody, accountsBody, bazarBody, relayBody, actualPlanBody, plannedTodayBody, plannedTomorrowBody, recurringBody))

            val accounts = accountsBody.accounts.filter { it.active || it.todaySales > 0 }
            val catalog = bazarBody.items
            val existingEntry = entryBody.entry
            val prevLedger = cash?.ledger?.firstOrNull()
            val cashOpening: Double? = when {
                prevLedger != null -> prevLedger.closingBalance
                cash?.settings?.startingDate == date -> cash?.settings?.startingBalance
                else -> null
            }
            // Today's actual list: the saved actual list, or yesterday's plan for today to correct
            val actualStartRows = actualPlanBody.items.ifEmpty { plannedTodayBody.items }
            val actualLines = planItemsToLines(actualStartRows, catalog)
            // Tomorrow's plan: saved plan, else the recurring defaults (auto fare, nasta…)
            val plannedSaved = plannedTomorrowBody.items
            val plannedLines = if (plannedSaved.isNotEmpty()) planItemsToLines(plannedSaved, catalog)
            else recurringItemsToLines(recurringBody.items, catalog)
            val savedActual = existingEntry?.bazarActualCost ?: 0.0
            val savedNext = existingEntry?.nextBazarAdvance ?: 0.0
            // Reconstruct the manual adjustment so reopening a saved day shows the saved totals.
            val actualAdjustment = if (existingEntry != null) savedActual - actualLines.sumOf { it.lineTotal } else 0.0
            val nextAdjustment = if (existingEntry != null) savedNext - plannedLines.sumOf { it.lineTotal } else 0.0
            val accountSalesInput = accounts.associate { acc ->
                acc.id to (entryBody.accountSales.firstOrNull { it.accountId == acc.id }?.amount?.takeIf { it != 0.0 }?.let(::fmt2) ?: "")
            }
            val localDraft = loadDraftFromPrefs(date)

            _state.update { s ->
                s.copy(
                    backgroundLoading = false,
                    backgroundError = null,
                    bazarCatalog = catalog,
                    actualLines = actualLines,
                    actualEntryMode = if (actualLines.isNotEmpty()) "items" else "simple",
                    actualAdjustment = money(actualAdjustment.takeIf { Math.abs(it) > 0.004 }),
                    accounts = accounts,
                    accountSalesInput = accountSalesInput,
                    relayPayments = relayBody.payments,
                    plannedLines = plannedLines,
                    plannedEntryMode = if (plannedLines.isNotEmpty()) "items" else "simple",
                    nextAdjustment = money(nextAdjustment.takeIf { Math.abs(it) > 0.004 }),
                    cashInHandOpening = cashOpening,
                    cashTransfersToday = accountsBody.cashTransfersNetToday,
                    // Offer the saved draft only if nothing was typed meanwhile — restoring it would overwrite that.
                    pendingDraft = if (s.isDirty) null else localDraft,
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(backgroundLoading = false, backgroundError = "Couldn't load the rest of this day: ${e.message ?: "network"}") }
        }
    }

    /** Retry after the background part failed. The Box count the user already typed is left alone. */
    fun retryBackground() {
        val s = _state.value
        val generation = loadGeneration
        backgroundJob?.cancel()
        backgroundJob = viewModelScope.launch {
            _state.update { it.copy(backgroundLoading = true, backgroundError = null) }
            try {
                val entryBody = ApiClient.entries().getEntry(s.date).body()
                if (entryBody == null) {
                    _state.update { it.copy(backgroundLoading = false, backgroundError = "Couldn't load the rest of this day. Check your connection and retry.") }
                    return@launch
                }
                val rest = startBackgroundRequests(s.date)
                finishBackground(s.date, generation, entryBody, rest)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(backgroundLoading = false, backgroundError = "Couldn't load the rest of this day: ${e.message ?: "network"}") }
            }
        }
    }

    // ── Bazar line helpers ──────────────────────────────────────────────────────

    private fun unitOptionsFor(cat: BazarItem?, current: String?): List<String> {
        val base = cat?.unitOptions?.takeIf { it.isNotEmpty() } ?: listOfNotNull(cat?.unit)
        val withRecent = if (cat?.recentUnit != null && cat.recentUnit !in base) base + cat.recentUnit else base
        return if (current != null && current !in withRecent) withRecent + current else withRecent
    }

    private fun planItemsToLines(items: List<BazarPlanItem>, catalog: List<BazarItem>): List<EditableBazarLine> {
        val byId = catalog.associateBy { it.id }
        return items.map { p ->
            val cat = if (p.itemId != null) byId[p.itemId] else null
            EditableBazarLine(
                key = "saved-${p.id ?: (++lineCounter)}",
                itemId = p.itemId,
                name = p.name,
                nameBn = cat?.nameBn,
                icon = cat?.icon,
                unit = p.unit,
                unitOptions = unitOptionsFor(cat, p.unit),
                quantity = if (p.quantity != 0.0) fmt2(p.quantity) else "",
                unitPrice = if (p.unitPrice != 0.0) p.unitPrice.toString() else "",
                unitBased = cat?.unitBased ?: true,
            )
        }
    }

    private fun recurringItemsToLines(items: List<BazarRecurringItem>, catalog: List<BazarItem>): List<EditableBazarLine> {
        val byId = catalog.associateBy { it.id }
        return items.mapNotNull { r ->
            val cat = byId[r.itemId] ?: return@mapNotNull null
            val qty = r.quantity
            val total = r.totalPrice
            val unitPrice = if (qty > 0) total / qty else total
            EditableBazarLine(
                key = "recurring-${r.id}",
                itemId = r.itemId,
                name = cat.name,
                nameBn = cat.nameBn,
                icon = cat.icon,
                unit = r.unit ?: cat.unit,
                unitOptions = unitOptionsFor(cat, r.unit ?: cat.unit),
                quantity = fmt2(qty),
                unitPrice = unitPrice.toString(),
                unitBased = cat.unitBased,
            )
        }.filter { it.name.isNotBlank() }
    }

    private fun newLine(prefix: String, item: BazarItem?): EditableBazarLine {
        val key = "$prefix-${++lineCounter}"
        if (item == null) return EditableBazarLine(key = key, icon = "🛒")
        val unit = item.recentUnit ?: item.unit
        return EditableBazarLine(
            key = key, itemId = item.id, name = item.name, nameBn = item.nameBn,
            icon = item.icon, unit = unit, unitOptions = unitOptionsFor(item, unit),
            quantity = if (item.unitBased) "" else "1",
            unitPrice = item.recentPrice?.takeIf { it > 0 }?.toString() ?: "",
            unitBased = item.unitBased,
        )
    }

    // Newest line first, like the web basket; an item already in the basket isn't added twice.
    fun addActualLine(item: BazarItem? = null) =
        dirty { if (item != null && actualLines.any { it.itemId == item.id }) this else copy(actualLines = listOf(newLine("new-actual", item)) + actualLines) }

    fun addPlannedLine(item: BazarItem? = null) =
        dirty { if (item != null && plannedLines.any { it.itemId == item.id }) this else copy(plannedLines = listOf(newLine("new-planned", item)) + plannedLines) }

    fun removeActualLine(key: String) = dirty { copy(actualLines = actualLines.filter { it.key != key }) }
    fun removePlannedLine(key: String) = dirty { copy(plannedLines = plannedLines.filter { it.key != key }) }

    fun updateActualLine(key: String, name: String? = null, unit: String? = null) = dirty {
        copy(actualLines = actualLines.map { l -> if (l.key != key) l else l.copy(name = name ?: l.name, unit = unit ?: l.unit) })
    }
    fun updatePlannedLine(key: String, name: String? = null, unit: String? = null) = dirty {
        copy(plannedLines = plannedLines.map { l -> if (l.key != key) l else l.copy(name = name ?: l.name, unit = unit ?: l.unit) })
    }

    // Editing quantity keeps the line's total fixed and recomputes the unit price (as the web basket does)
    private fun List<EditableBazarLine>.withQty(key: String, qtyStr: String) = map { l ->
        if (l.key != key) l else {
            val oldTotal = l.lineTotal
            val newQty = qtyStr.toDoubleOrNull() ?: 0.0
            val newUnitPrice = if (newQty > 0 && oldTotal > 0) oldTotal / newQty else l.unitPrice.toDoubleOrNull() ?: 0.0
            l.copy(quantity = qtyStr, unitPrice = if (newUnitPrice == 0.0) l.unitPrice else newUnitPrice.toString())
        }
    }

    // Editing total keeps the quantity fixed and recomputes the unit price (quantity defaults to 1)
    private fun List<EditableBazarLine>.withTotal(key: String, totalStr: String) = map { l ->
        if (l.key != key) l else {
            val total = totalStr.toDoubleOrNull() ?: 0.0
            val qty = l.quantity.toDoubleOrNull() ?: 0.0
            when {
                totalStr.isBlank() -> l.copy(unitPrice = "")
                qty > 0 -> l.copy(unitPrice = (total / qty).toString())
                else -> l.copy(quantity = "1", unitPrice = total.toString())
            }
        }
    }

    fun updateActualLineQty(key: String, qtyStr: String) = dirty { copy(actualLines = actualLines.withQty(key, qtyStr)) }
    fun updateActualLineTotal(key: String, totalStr: String) = dirty { copy(actualLines = actualLines.withTotal(key, totalStr)) }
    fun updatePlannedLineQty(key: String, qtyStr: String) = dirty { copy(plannedLines = plannedLines.withQty(key, qtyStr)) }
    fun updatePlannedLineTotal(key: String, totalStr: String) = dirty { copy(plannedLines = plannedLines.withTotal(key, totalStr)) }

    fun setActualEntryMode(mode: String) = dirty { copy(actualEntryMode = mode) }
    fun setPlannedEntryMode(mode: String) = dirty { copy(plannedEntryMode = mode) }
    fun setActualSimpleAmount(v: String) = dirty { copy(actualSimpleAmount = v) }
    fun setNextSimpleAmount(v: String) = dirty { copy(nextSimpleAmount = v) }
    fun setActualAdjustment(v: String) = dirty { copy(actualAdjustment = v) }
    fun setNextAdjustment(v: String) = dirty { copy(nextAdjustment = v) }

    fun setActualTotal(v: String) = dirty {
        val diff = round2((v.toDoubleOrNull() ?: 0.0) - actualItemsTotal)
        copy(actualAdjustment = if (diff == 0.0) "" else fmt2(diff))
    }

    // "Total advance actually given": the typed total defines the adjustment against the item list.
    fun setNextAdvanceTotal(v: String) = dirty {
        val diff = round2((v.toDoubleOrNull() ?: 0.0) - plannedItemsTotal)
        copy(nextAdjustment = if (diff == 0.0) "" else fmt2(diff))
    }

    // ── Catalog actions from inside the wizard ──────────────────────────────────

    fun toggleFrequent(item: BazarItem) {
        val next = !item.isFrequent
        _state.update { s -> s.copy(bazarCatalog = s.bazarCatalog.map { if (it.id == item.id) it.copy(isFrequent = next) else it }) }
        viewModelScope.launch {
            val ok = try { ApiClient.bazar().updateItem(mapOf("id" to item.id, "isFrequent" to next)).isSuccessful } catch (_: Exception) { false }
            if (!ok) _state.update { s -> s.copy(bazarCatalog = s.bazarCatalog.map { if (it.id == item.id) it.copy(isFrequent = !next) else it }) }
            else { AppCache.invalidate("bazar_items"); AppCache.invalidatePrefix("entry_detail_") }
        }
    }

    // Creates a brand-new catalog item (a "unique" item that isn't in the catalog yet) and returns it
    // through onDone so the caller can drop it straight into the basket.
    fun createCatalogItem(
        name: String, nameBn: String, category: String, unit: String, icon: String,
        onDone: (BazarItem?, String?) -> Unit,
    ) {
        viewModelScope.launch {
            try {
                val body = buildMap<String, Any> {
                    put("name", name.trim()); put("category", category.trim()); put("unit", unit.trim())
                    if (nameBn.isNotBlank()) put("nameBn", nameBn.trim())
                    if (icon.isNotBlank()) put("icon", icon.trim())
                }
                val resp = ApiClient.bazar().saveItem(body)
                if (resp.isSuccessful) {
                    // The server returns the new row; re-read the catalog so unit options etc. are exact.
                    val fresh = ApiClient.bazar().getItems().body()?.items
                    AppCache.invalidate("bazar_items"); AppCache.invalidatePrefix("entry_detail_")
                    val created = fresh?.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
                    if (fresh != null) _state.update { it.copy(bazarCatalog = fresh) }
                    onDone(created, null)
                } else {
                    val msg = if (resp.code() == 409) "An item with that name already exists" else "Could not create item (${resp.code()})"
                    onDone(null, msg)
                }
            } catch (e: Exception) { onDone(null, e.message ?: "Network error") }
        }
    }

    // ── Standard mutators ──────────────────────────────────────────────────────

    private fun dirty(block: EntryState.() -> EntryState) =
        _state.update { it.block().copy(isDirty = true) }

    fun setDate(d: String) = loadEntry(d)
    fun setStep(s: WizardStep) = _state.update { it.copy(step = s) }
    fun setOffDay(v: Boolean) = dirty { copy(isOffDay = v) }
    fun setBoxMode(m: String) = dirty { copy(boxMode = m) }
    fun setTotalDirect(v: String) = dirty { copy(totalDirect = v) }
    fun setDenom(denom: Int, qty: Int) = dirty { copy(denominations = denominations + (denom to qty.coerceAtLeast(0))) }
    fun setAccountSale(id: Int, amount: String) = dirty { copy(accountSalesInput = accountSalesInput + (id to amount)) }
    fun setOpeningBhangti(v: String) = dirty { copy(openingBhangti = v) }
    fun setBazarAdvanceReceived(v: String) = dirty { copy(bazarAdvanceReceived = v) }
    fun setBazarTakenFromBox(v: String) = dirty { copy(bazarTakenFromBox = v) }
    fun setOtherCashOutBeforeCounting(v: String) = dirty { copy(otherCashOutBeforeCounting = v) }
    fun setNextBhangti(v: String) = dirty { copy(nextBhangti = v) }
    fun setNextBhangtiMode(mode: String) = dirty { copy(nextBhangtiMode = mode) }
    fun setBhangtiFromHome(v: String) = dirty { copy(bhangtiFromHome = v) }
    fun setNotes(v: String) = dirty { copy(notes = v) }
    fun toggleClosedBy(name: String) = dirty {
        copy(closedBy = if (name in closedBy) closedBy - name else closedBy + name)
    }
    fun setNextBhangtiDenom(denom: Int, entry: BhangtiDenomEntry) = dirty {
        copy(nextBhangtiDenominations = nextBhangtiDenominations + (denom to entry))
    }
    fun clearSavedOk() = _state.update { it.copy(savedOk = false, saveError = null, isDirty = false) }

    fun computeSummary(): CashSummary = _state.value.summary()

    // ── Save ────────────────────────────────────────────────────────────────────

    private fun errorText(resp: retrofit2.Response<*>): String {
        val server = try {
            resp.errorBody()?.string()?.let { Regex("\"error\"\\s*:\\s*\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
        } catch (_: Exception) { null }
        return "Save failed (${resp.code()})" + (server?.let { ": $it" } ?: "")
    }

    fun save() {
        val s = _state.value
        if (s.saving) return
        if (s.backgroundLoading || s.backgroundError != null) {
            // Never save before accounts / bazar lists are in: their absence would be saved as "none".
            _state.update { it.copy(saveError = "Still loading the rest of this day — wait a moment, then save.") }
            return
        }
        if (!s.isOffDay) s.tallyRows.firstOrNull { it.touched && it.error() != null }?.let { bad ->
            _state.update { it.copy(saveError = "Sales tally — ${bad.name}: ${bad.error()}") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, saveError = null) }
            try {
                val off = s.isOffDay
                fun d(v: String) = v.toDoubleOrNull() ?: 0.0
                val accountSales = s.accounts
                    .mapNotNull { a -> d(s.accountSalesInput[a.id] ?: "").takeIf { it > 0 }?.let { AccountSaleRow(a.id, it) } }
                // The next-bhangti breakdown is sent in full (every note, marked or not) like the web does.
                val nextBhangtiDenoms: Map<String, BhangtiDenomEntry>? =
                    if (!off && s.nextBhangtiMode == "denom")
                        STANDARD_DENOMINATIONS.associate { it.toString() to s.bhangtiEntry(it) }
                    else null

                val req = SaveEntryRequest(
                    entryDate = s.date,
                    isOffDay = off,
                    denominations = if (!off && s.boxMode == "denom") s.denominations.mapKeys { it.key.toString() } else null,
                    totalCounted = if (off) 0.0 else s.totalCounted,
                    openingBhangti = if (off) 0.0 else d(s.openingBhangti),
                    bazarAdvanceReceived = if (off) 0.0 else d(s.bazarAdvanceReceived),
                    bazarActualCost = if (off) 0.0 else s.effectiveActualCost,
                    bazarTakenFromBox = if (off) 0.0 else d(s.bazarTakenFromBox),
                    otherCashOutBeforeCounting = if (off) 0.0 else d(s.otherCashOutBeforeCounting),
                    nextBazarAdvance = if (off) 0.0 else s.effectiveNextAdvance,
                    nextBhangti = if (off) 0.0 else s.effectiveNextBhangti,
                    nextBhangtiDenominations = nextBhangtiDenoms,
                    bhangtiFromHome = if (off) 0.0 else d(s.bhangtiFromHome),
                    notes = if (off) s.notes.ifBlank { "Shop closed" } else s.notes.ifBlank { null },
                    closedBy = if (off) emptyList() else s.closedBy.toList(),
                    accountSales = if (off) emptyList() else accountSales,
                )
                val resp = ApiClient.entries().saveEntry(req)
                if (!resp.isSuccessful) {
                    _state.update { it.copy(saving = false, saveError = errorText(resp)) }
                    return@launch
                }

                // The bazar item lists are saved only after the entry is safely stored.
                var planWarning: String? = null
                if (!off) {
                    val planOk = savePlan(s.date, "actual", if (s.actualEntryMode == "items") s.actualLines else emptyList()) &&
                        savePlan(shiftDateStr(s.date, 1), "planned", if (s.plannedEntryMode == "items") s.plannedLines else emptyList())
                    if (!planOk) planWarning = "Entry saved, but the bazar item list could not be saved. Open the entry and save again."
                    val tallyFailed = saveTally(s.date, s.tallyRows)
                    if (tallyFailed.isNotEmpty()) {
                        val msg = "Entry saved, but the sales tally for ${tallyFailed.joinToString(", ")} could not be saved. Open the entry and save again."
                        planWarning = planWarning?.let { "$it $msg" } ?: msg
                    }
                }
                clearDraftFromPrefs(s.date)
                try { ApiClient.drafts().deleteDraft(s.date) } catch (_: Exception) {}
                AppCache.clear() // everything (home, history, dashboard, cash…) depends on this entry
                _state.update { it.copy(saving = false, savedOk = true, pendingDraft = null, saveError = planWarning) }
                if (!off) loadTally(s.date) // pick up what is now on the server
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, saveError = "Save failed: ${e.message}") }
            }
        }
    }

    // ── Sales tally (optional step) ─────────────────────────────────────────────

    /** Loads the day's tally from the server. A failure only affects this optional step. Edits already typed survive a reload. */
    fun loadTally(date: String) {
        viewModelScope.launch {
            _state.update { it.copy(tallyLoading = true, tallyError = null) }
            try {
                val resp = ApiClient.salesTally().getTally(date)
                val body = resp.body()
                if (!resp.isSuccessful || body == null) throw IllegalStateException("HTTP ${resp.code()}")
                _state.update { st ->
                    if (st.date != date) return@update st // the user moved to another day meanwhile
                    val old = st.tallyRows.associateBy { it.id }
                    st.copy(
                        tallyLoading = false,
                        tallyRows = body.items.map { item ->
                            val fresh = tallyRowFrom(item)
                            old[item.id]?.takeIf { it.touched }
                                ?.let { fresh.copy(made = it.made, returned = it.returned, sold = it.sold, totalBowls = it.totalBowls, doubles = it.doubles, touched = true) }
                                ?: fresh
                        },
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(tallyLoading = false, tallyError = "Couldn't load the sales tally (${e.message ?: "network"}).") }
            }
        }
    }

    fun retryTally() = loadTally(_state.value.date)

    fun setTally(id: Int, made: String? = null, returned: String? = null, sold: String? = null, totalBowls: String? = null, doubles: String? = null) = dirty {
        copy(tallyRows = tallyRows.map { r ->
            if (r.id != id) r else r.copy(
                made = made ?: r.made, returned = returned ?: r.returned, sold = sold ?: r.sold,
                totalBowls = totalBowls ?: r.totalBowls, doubles = doubles ?: r.doubles, touched = true,
            )
        })
    }

    /** Writes every touched item through the sales-tally API (only what changed). Returns the names that failed. */
    private suspend fun saveTally(date: String, rows: List<TallyRow>): List<String> {
        val api = ApiClient.salesTally()
        val failed = mutableListOf<String>()
        for (r in rows.filter { it.touched }) {
            try {
                val ok = when (r.mode) {
                    "production" -> {
                        val target = r.made.toIntOrNull() ?: 0
                        val mine = r.serverEntries.filter { !it.carriedOver }
                        var good = true
                        if (mine.sumOf { it.quantity } != target) {
                            // add the new batch first, so a failure never leaves the day with nothing
                            if (target > 0) good = api.addEntry(mapOf("date" to date, "itemId" to r.id, "quantity" to target)).isSuccessful
                            if (good) for (e in mine) good = api.deleteEntry(e.id).isSuccessful && good
                        }
                        val returned = r.returned.toIntOrNull() ?: 0
                        if (good && (returned != r.serverLeftover || mine.sumOf { it.quantity } != target)) {
                            good = api.saveLeftover(mapOf("date" to date, "itemId" to r.id, "leftoverQty" to returned, "carriedForward" to r.carriedForward)).isSuccessful
                        }
                        good
                    }
                    "bowl_double" -> {
                        val total = r.totalBowls.toIntOrNull() ?: 0
                        val doubles = r.doubles.toIntOrNull() ?: 0
                        api.saveBowlCount(mapOf("date" to date, "itemId" to r.id, "singleCount" to (total - doubles).coerceAtLeast(0), "doubleCount" to doubles)).isSuccessful
                    }
                    else -> api.saveBowlCount(mapOf("date" to date, "itemId" to r.id, "singleCount" to (r.sold.toIntOrNull() ?: 0), "doubleCount" to 0)).isSuccessful
                }
                if (!ok) failed += r.name
            } catch (_: Exception) { failed += r.name }
        }
        return failed
    }

    // ── Manage sales items (on / off / order / add / remove) ────────────────────

    fun loadMenu() {
        viewModelScope.launch {
            _state.update { it.copy(menuBusy = true, menuError = null) }
            try {
                val resp = ApiClient.products().getProducts()
                val items = resp.body()?.items
                if (!resp.isSuccessful || items == null) throw IllegalStateException("HTTP ${resp.code()}")
                _state.update { it.copy(menuBusy = false, menuItems = items.sortedWith(compareBy({ m -> m.sortOrder }, { m -> m.name }))) }
            } catch (e: Exception) {
                _state.update { it.copy(menuBusy = false, menuError = "Couldn't load the items (${e.message ?: "network"}).") }
            }
        }
    }

    private fun menuBody(m: MenuItem, name: String = m.name, price: Double = m.price, mode: String = m.trackingMode, active: Boolean = m.active, sort: Int = m.sortOrder) =
        mapOf<String, Any?>("id" to m.id, "name" to name, "price" to price, "trackingMode" to mode, "active" to active, "sortOrder" to sort)

    /** Runs one menu change, then refreshes the item list and the step's cards. */
    private fun menuAction(block: suspend () -> retrofit2.Response<*>) {
        viewModelScope.launch {
            _state.update { it.copy(menuBusy = true, menuError = null) }
            try {
                val resp = block()
                if (!resp.isSuccessful) {
                    _state.update { it.copy(menuBusy = false, menuError = errorText(resp).removePrefix("Save failed ")) }
                    return@launch
                }
                loadMenu()
                loadTally(_state.value.date)
            } catch (e: Exception) {
                _state.update { it.copy(menuBusy = false, menuError = e.message ?: "Failed") }
            }
        }
    }

    fun setMenuActive(m: MenuItem, active: Boolean) = menuAction { ApiClient.products().saveProduct(menuBody(m, active = active)) }

    fun editMenuItem(m: MenuItem, name: String, price: Double, mode: String) =
        menuAction { ApiClient.products().saveProduct(menuBody(m, name = name.trim(), price = price, mode = mode)) }

    fun addMenuItem(name: String, price: Double, mode: String) {
        val next = (_state.value.menuItems.maxOfOrNull { it.sortOrder } ?: -1) + 1
        menuAction {
            ApiClient.products().saveProduct(mapOf("name" to name.trim(), "price" to price, "trackingMode" to mode, "active" to true, "sortOrder" to next))
        }
    }

    fun deleteMenuItem(m: MenuItem) = menuAction { ApiClient.products().deleteProduct(m.id) }

    /** Swaps an item with its neighbour. The whole list is renumbered 0..n so equal/gappy sort orders can't trap it. */
    fun moveMenuItem(m: MenuItem, up: Boolean) {
        val list = _state.value.menuItems.toMutableList()
        val i = list.indexOfFirst { it.id == m.id }
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in list.indices) return
        list[i] = list[j].also { list[j] = list[i] }
        menuAction {
            var last: retrofit2.Response<*>? = null
            list.forEachIndexed { idx, item ->
                if (item.sortOrder != idx) {
                    last = ApiClient.products().saveProduct(menuBody(item, sort = idx))
                    if (!last!!.isSuccessful) return@menuAction last!!
                }
            }
            last ?: ApiClient.products().getProducts()
        }
    }

    private suspend fun savePlan(date: String, kind: String, lines: List<EditableBazarLine>): Boolean = try {
        val items = lines.filter { it.name.isNotBlank() }.map { l ->
            BazarPlanItemSave(
                itemId = l.itemId, name = l.name, unit = l.unit,
                quantity = l.quantity.ifBlank { "0" }, unitPrice = l.unitPrice.ifBlank { "0" },
            )
        }
        ApiClient.bazar().savePlan(SaveBazarPlanRequest(date = date, kind = kind, items = items)).isSuccessful
    } catch (_: Exception) { false }
}


/** One item card of the optional Sales tally step. Strings are what the user typed; blank = nothing entered. */
data class TallyRow(
    val id: Int,
    val name: String,
    val price: Double,
    val mode: String,                 // production | bowl_single | bowl_double
    val carried: Int = 0,             // production: pieces carried over from yesterday's leftovers (read-only)
    val made: String = "",            // production: pieces made today (excluding carried)
    val returned: String = "",        // production: pieces not sold
    val sold: String = "",            // bowl_single: portions sold
    val totalBowls: String = "",      // bowl_double: bowls sold
    val doubles: String = "",         // bowl_double: of which holding two portions
    val touched: Boolean = false,
    // as last read from the server — what a save is compared against
    val serverEntries: List<TallyEntry> = emptyList(),
    val serverLeftover: Int = 0,
    val carriedForward: Boolean = false,
) {
    private fun n(s: String) = s.toIntOrNull() ?: 0
    fun soldQty(): Int = tallySold(mode, carried, n(made), n(returned), n(sold), n(totalBowls), n(doubles))

    fun error(): String? = when (mode) {
        "production" -> if (n(returned) > carried + n(made)) "Returned can't be more than what was made" else null
        "bowl_double" -> if (n(doubles) > n(totalBowls)) "Doubles can't be more than total bowls" else null
        else -> null
    }
}

private fun tallyRowFrom(item: TallyItem): TallyRow {
    fun blankZero(n: Int) = if (n > 0) n.toString() else ""
    val base = TallyRow(
        id = item.id, name = item.name, price = item.price, mode = item.trackingMode,
        serverEntries = item.entries, serverLeftover = item.leftoverQty, carriedForward = item.carriedForward,
    )
    return when (item.trackingMode) {
        "production" -> base.copy(
            carried = item.entries.filter { it.carriedOver }.sumOf { it.quantity },
            made = blankZero(item.entries.filter { !it.carriedOver }.sumOf { it.quantity }),
            returned = blankZero(item.leftoverQty),
        )
        "bowl_double" -> base.copy(totalBowls = blankZero(item.singleCount + item.doubleCount), doubles = blankZero(item.doubleCount))
        else -> base.copy(sold = blankZero(item.singleCount))
    }
}
