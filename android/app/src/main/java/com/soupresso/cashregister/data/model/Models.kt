package com.soupresso.cashregister.data.model

import com.google.gson.annotations.SerializedName

// ── Auth ──────────────────────────────────────────────────────────────────────

data class LoginRequest(val email: String, val password: String)
data class LoginResponse(val ok: Boolean?, val error: String?)

// ── Daily Entry ───────────────────────────────────────────────────────────────

data class DailyEntry(
    @SerializedName("entry_date") val entryDate: String,
    @SerializedName("total_counted") val totalCounted: Double = 0.0,
    @SerializedName("opening_bhangti") val openingBhangti: Double = 0.0,
    @SerializedName("bazar_advance_received") val bazarAdvanceReceived: Double = 0.0,
    @SerializedName("bazar_actual_cost") val bazarActualCost: Double = 0.0,
    @SerializedName("bazar_taken_from_box") val bazarTakenFromBox: Double = 0.0,
    @SerializedName("other_cash_out_before_counting") val otherCashOutBeforeCounting: Double = 0.0,
    @SerializedName("next_bazar_advance") val nextBazarAdvance: Double = 0.0,
    @SerializedName("next_bhangti") val nextBhangti: Double = 0.0,
    @SerializedName("total_sales") val totalSales: Double = 0.0,
    @SerializedName("cash_taken_home") val cashTakenHome: Double = 0.0,
    @SerializedName("digital_sales") val digitalSales: Double = 0.0,
    @SerializedName("bhangti_from_home") val bhangtiFromHome: Double = 0.0,
    @SerializedName("is_off_day") val isOffDay: Boolean = false,
    val notes: String? = null,
    @SerializedName("closed_by") val closedBy: List<String> = emptyList(),
    val denominations: Map<String, Int>? = null,
    @SerializedName("next_bhangti_denominations") val nextBhangtiDenominations: Map<String, BhangtiDenomEntry>? = null,
)

data class BhangtiDenomEntry(val marked: Boolean, val qty: Int)

data class EntryApiResponse(
    val entry: DailyEntry? = null,
    val carryForward: CarryForward? = null,
    @SerializedName("accountSales") val accountSales: List<AccountSaleRow> = emptyList(),
)

data class EntryListResponse(val entries: List<DailyEntry> = emptyList())

data class AccountSaleRow(val accountId: Int, val amount: Double)

data class CarryForward(
    val fromDate: String,
    val openingBhangti: Double,
    val bazarAdvanceReceived: Double,
)

data class SaveEntryRequest(
    val entryDate: String,
    val isOffDay: Boolean,
    val denominations: Map<String, Int>?,
    val totalCounted: Double,
    val openingBhangti: Double,
    val bazarAdvanceReceived: Double,
    val bazarActualCost: Double,
    val bazarTakenFromBox: Double,
    val otherCashOutBeforeCounting: Double,
    val nextBazarAdvance: Double,
    val nextBhangti: Double,
    val nextBhangtiDenominations: Map<String, BhangtiDenomEntry>?,
    val bhangtiFromHome: Double,
    val notes: String?,
    val closedBy: List<String>,
    val accountSales: List<AccountSaleRow>,
)

// ── Entry Draft API ───────────────────────────────────────────────────────────

data class SaveServerDraftRequest(
    val entryDate: String,
    val payload: Map<String, Any?>,
    val deviceId: String? = null,
)

data class ServerDraft(
    @SerializedName("entry_date") val entryDate: String,
    val payload: Map<String, Any?>,
    @SerializedName("updated_at") val updatedAt: String,
)

data class ServerDraftResponse(val draft: ServerDraft? = null)

// ── Entry Drafts ──────────────────────────────────────────────────────────────

data class DraftBazarLine(
    val key: String,
    val itemId: Int? = null,
    val name: String = "",
    val unit: String? = null,
    val quantity: String = "",
    val unitPrice: String = "",
)

// Draft is stored in SharedPreferences as JSON. Map keys are stored as Strings
// to survive Gson round-trips (Gson serialises Map<Int,*> with string keys).
data class EntryDraft(
    val date: String,
    val savedAt: Long = 0L,
    val step: String = "BOX_COUNT",
    val isOffDay: Boolean = false,
    val boxMode: String = "denom",
    val totalDirect: String = "",
    val denominations: Map<String, Int> = emptyMap(),
    val openingBhangti: String = "",
    val actualAdjustment: String = "",
    val nextAdjustment: String = "",
    val actualEntryMode: String = "items",
    val actualSimpleAmount: String = "",
    val actualLines: List<DraftBazarLine> = emptyList(),
    val plannedEntryMode: String = "items",
    val nextSimpleAmount: String = "",
    val plannedLines: List<DraftBazarLine> = emptyList(),
    val accountSalesInput: Map<String, String> = emptyMap(),
    val bazarAdvanceReceived: String = "",
    val bazarActualCost: String = "",
    val bazarTakenFromBox: String = "",
    val otherCashOutBeforeCounting: String = "",
    val nextBazarAdvance: String = "",
    val nextBhangti: String = "",
    val nextBhangtiMode: String = "denom",
    val nextBhangtiDenominations: Map<String, BhangtiDenomEntry> = emptyMap(),
    val bhangtiFromHome: String = "",
    val notes: String = "",
    val closedBy: List<String> = emptyList(),
)

// ── Bazar ─────────────────────────────────────────────────────────────────────

data class BazarItem(
    val id: Int,
    val name: String,
    @SerializedName("name_bn") val nameBn: String? = null,
    val category: String,
    val unit: String,
    @SerializedName("unit_options") val unitOptions: List<String>? = null,
    @SerializedName("unit_based") val unitBased: Boolean = true,
    val icon: String? = null,
    val active: Boolean = true,
    @SerializedName("sort_order") val sortOrder: Int = 0,
    @SerializedName("is_frequent") val isFrequent: Boolean = false,
    @SerializedName("expense_type") val expenseType: String? = null,
    // Hidden alternate names (moida / maida for AP Flour) — only used when searching, never shown.
    val aliases: List<String> = emptyList(),
    // Last unit/price actually paid (server-computed) — used to pre-fill a new basket line, like the web picker.
    @SerializedName("recent_unit") val recentUnit: String? = null,
    @SerializedName("recent_price") val recentPrice: Double? = null,
    @SerializedName("usual_price") val usualPrice: Double? = null,
)

data class BazarItemsResponse(val items: List<BazarItem> = emptyList())

data class BazarPlanItem(
    val id: Int? = null,
    @SerializedName("item_id") val itemId: Int? = null,
    val name: String,
    val unit: String? = null,
    val quantity: Double = 0.0,
    @SerializedName("unit_price") val unitPrice: Double = 0.0,
    @SerializedName("line_total") val lineTotal: Double = 0.0,
)

// Mutable line used in the bazar wizard step (mirrors the web's line objects)
data class EditableBazarLine(
    val key: String,
    val itemId: Int? = null,
    val name: String = "",
    val nameBn: String? = null,
    val icon: String? = null,
    val unit: String? = null,
    val unitOptions: List<String> = emptyList(),
    val quantity: String = "",
    val unitPrice: String = "",
    val unitBased: Boolean = true,
) {
    val lineTotal: Double get() = (quantity.toDoubleOrNull() ?: 0.0) * (unitPrice.toDoubleOrNull() ?: 0.0)
}

data class BazarPlanResponse(val items: List<BazarPlanItem> = emptyList())

data class SaveBazarPlanRequest(
    val date: String,
    val kind: String,
    val items: List<BazarPlanItemSave>,
)

data class BazarPlanItemSave(
    val itemId: Int?,
    val name: String,
    val unit: String?,
    val quantity: String,
    val unitPrice: String,
)

data class BazarRecurringItem(
    val id: Int,
    @SerializedName("item_id") val itemId: Int,
    val quantity: Double,
    val unit: String?,
    @SerializedName("total_price") val totalPrice: Double,
)

data class BazarRecurringResponse(val items: List<BazarRecurringItem> = emptyList())

data class BazarCategory(
    val id: Int,
    val name: String,
    val icon: String? = null,
    @SerializedName("sort_order") val sortOrder: Int = 0,
    @SerializedName("group_name") val groupName: String? = null,
    @SerializedName("item_count") val itemCount: Int = 0,
)

data class BazarCategoriesResponse(val categories: List<BazarCategory> = emptyList())

// ── Payment Accounts ──────────────────────────────────────────────────────────

data class AccountMovement(
    val type: String, // "sale" | "transfer" | "relay" | "adjustment"
    val id: Int? = null,
    val date: String,
    @SerializedName("accountId") val accountId: Int? = null,
    val account: String? = null,
    @SerializedName("fromId") val fromId: Int? = null,
    @SerializedName("toId") val toId: Int? = null,
    val from: String? = null,
    val to: String? = null,
    val amount: Double = 0.0,
    val charge: Double = 0.0,
    val note: String? = null,
    val sender: String? = null,
    @SerializedName(value = "trxId", alternate = ["trx_id"]) val trxId: String? = null,
    @SerializedName(value = "balanceAfter", alternate = ["balance_after"]) val balanceAfter: Double? = null,
    val source: String? = null,
    val state: String? = null,
)

/** The latest wallet balance bKash itself reported (SMS), next to what the books say for that day. */
data class BkashAppBalance(
    val amount: Double,
    val date: String,
    val time: String? = null,
    val trxId: String? = null,
    val booksThatDay: Double = 0.0,
    val difference: Double = 0.0,
)

/** A bKash cash-out message; [recorded] = a bKash → cash transfer for it already exists. */
data class BkashCashOut(
    val id: Int,
    val amount: Double,
    val fee: Double? = null,
    val date: String,
    val time: String? = null,
    val recorded: Boolean = false,
)

data class BkashApp(
    val balance: BkashAppBalance? = null,
    val cashOuts: List<BkashCashOut> = emptyList(),
)

data class AccountsNowResponse(
    val accounts: List<PaymentAccount> = emptyList(),
    val movements: List<AccountMovement> = emptyList(),
    @SerializedName("cashTransfersNetToday") val cashTransfersNetToday: Double = 0.0,
    val bkashApp: BkashApp? = null,
)

data class PaymentAccount(
    val id: Int,
    val name: String,
    val kind: String,
    @SerializedName("starting_balance") val startingBalance: Double,
    @SerializedName("starting_date") val startingDate: String,
    val active: Boolean,
    val opening: Double = 0.0,
    // The server sends camelCase (todaySales …); the snake_case names are kept as alternates.
    @SerializedName(value = "todaySales", alternate = ["today_sales"]) val todaySales: Double = 0.0,
    @SerializedName(value = "todayTransfersNet", alternate = ["today_transfers_net"]) val todayTransfersNet: Double = 0.0,
    @SerializedName(value = "todayAdjustments", alternate = ["today_adjustments"]) val todayAdjustments: Double = 0.0,
    @SerializedName("relay_from") val relayFrom: String? = null,
    /** Balance at the end of the day asked for, as the server computed it. */
    val balance: Double? = null,
)

data class PaymentAccountsResponse(
    val accounts: List<PaymentAccount> = emptyList(),
    @SerializedName("cashTransfersNetToday") val cashTransfersNetToday: Double = 0.0,
)

data class BkashRelayResponse(
    val payments: List<BkashPayment> = emptyList(),
    val total: Double = 0.0,
)

data class BkashPayment(
    val id: Int,
    val amount: Double,
    val sender: String,
    val operator: String,
    val time: String? = null,
    @SerializedName("trx_id") val trxId: String? = null,
)

// ── Dashboard ─────────────────────────────────────────────────────────────────

data class DashboardResponse(
    val summary: DashboardSummary? = null,
    val daily: List<DailyRow> = emptyList(),
    val weekly: List<WeeklyRow> = emptyList(),
    val monthly: List<MonthlyRow> = emptyList(),
    @SerializedName("mostRecent") val mostRecent: DailyRow? = null,
    val range: String? = null,
)

data class DashboardSummary(
    @SerializedName("totalSales") val totalSales: Double = 0.0,
    @SerializedName("avgDailySales") val avgDailySales: Double = 0.0,
    @SerializedName("totalExpense") val totalExpense: Double = 0.0,
    @SerializedName("totalTakeHome") val totalTakeHome: Double = 0.0,
    @SerializedName("daysRecorded") val daysRecorded: Int = 0,
    @SerializedName("bestDay") val bestDay: DailyRow? = null,
)

data class DailyRow(
    @SerializedName("entry_date") val entryDate: String,
    @SerializedName("total_sales") val totalSales: Double = 0.0,
    @SerializedName("bazar_actual_cost") val bazarActualCost: Double = 0.0,
    @SerializedName("cash_taken_home") val cashTakenHome: Double = 0.0,
    @SerializedName("is_off_day") val isOffDay: Boolean = false,
)

data class WeeklyRow(
    @SerializedName("week_start") val weekStart: String,
    @SerializedName("days_count") val daysCount: Int = 0,
    @SerializedName("total_sales") val totalSales: Double = 0.0,
    @SerializedName("total_expense") val totalExpense: Double = 0.0,
    @SerializedName("total_take_home") val totalTakeHome: Double = 0.0,
)

data class MonthlyRow(
    val month: String,
    @SerializedName("days_count") val daysCount: Int = 0,
    @SerializedName("total_sales") val totalSales: Double = 0.0,
    @SerializedName("total_expense") val totalExpense: Double = 0.0,
    @SerializedName("total_take_home") val totalTakeHome: Double = 0.0,
)

// ── Cash in Hand ──────────────────────────────────────────────────────────────

data class CashInHandResponse(
    val ledger: List<CashInHandRow> = emptyList(),
    val settings: CashInHandSettings? = null,
    val accounts: List<PaymentAccount> = emptyList(),
)

data class CashInHandRow(
    @SerializedName("entry_date") val entryDate: String,
    @SerializedName("opening_balance") val openingBalance: Double,
    @SerializedName("day_delta") val dayDelta: Double,
    @SerializedName("adjustment_delta") val adjustmentDelta: Double = 0.0,
    @SerializedName("closing_balance") val closingBalance: Double,
    val status: String,
)

data class CashInHandSettings(
    @SerializedName("starting_date") val startingDate: String? = null,
    @SerializedName("starting_balance") val startingBalance: Double? = null,
)

// ── Expenses ──────────────────────────────────────────────────────────────────

data class ExpensesResponse(
    val lines: List<ExpenseRow> = emptyList(),
    val range: String = "",
)

data class ExpenseRow(
    val date: String = "",
    val name: String = "",
    val unit: String? = null,
    val quantity: Double? = null,
    val unitPrice: Double = 0.0,
    val lineTotal: Double = 0.0,
    val category: String? = null,
    val expenseType: String? = null,
)

// ── Investments ───────────────────────────────────────────────────────────────

data class InvestmentsResponse(
    val investments: List<Investment> = emptyList(),
    val total: Double = 0.0,
    val returns: List<InvestmentReturn> = emptyList(),
    val returnsTotal: Double = 0.0,
)

data class InvestmentListResponse(val items: List<Investment> = emptyList())
data class InvestmentReturnListResponse(val items: List<InvestmentReturn> = emptyList())

data class Investment(
    val id: Int,
    @SerializedName("spent_on") val spentOn: String,
    val category: String,
    val description: String,
    val amount: Double,
    val notes: String? = null,
)

data class InvestmentReturn(
    val id: Int,
    @SerializedName("returned_on") val returnedOn: String,
    val amount: Double,
    val notes: String? = null,
)

// ── Sales Tally ───────────────────────────────────────────────────────────────

// The sales-tally API sends camelCase (trackingMode, singleCount …); the snake_case names stay as alternates.
data class TallyEntry(
    val id: Int,
    val quantity: Int,
    @SerializedName(value = "createdAt", alternate = ["created_at"]) val createdAt: String = "",
    @SerializedName(value = "carriedOver", alternate = ["carried_over"]) val carriedOver: Boolean = false,
)

data class TallyItem(
    val id: Int,
    val name: String,
    val price: Double,
    val active: Boolean = true,
    @SerializedName(value = "trackingMode", alternate = ["tracking_mode"]) val trackingMode: String = "production",
    @SerializedName(value = "sortOrder", alternate = ["sort_order"]) val sortOrder: Int = 0,
    @SerializedName(value = "singleCount", alternate = ["single_count"]) val singleCount: Int = 0,
    @SerializedName(value = "doubleCount", alternate = ["double_count"]) val doubleCount: Int = 0,
    @SerializedName(value = "leftoverQty", alternate = ["leftover_qty"]) val leftoverQty: Int = 0,
    @SerializedName(value = "carriedForward", alternate = ["carried_forward"]) val carriedForward: Boolean = false,
    val entries: List<TallyEntry> = emptyList(),
    @SerializedName(value = "quantitySold", alternate = ["quantity_sold"]) val quantitySold: Int = 0,
    val value: Double = 0.0,
)

data class SalesTallyResponse(
    val items: List<TallyItem> = emptyList(),
    val date: String? = null,
    @SerializedName(value = "computedTotal", alternate = ["computed_total"]) val computedTotal: Double = 0.0,
    @SerializedName(value = "hasCashEntry", alternate = ["has_cash_entry"]) val hasCashEntry: Boolean = false,
    @SerializedName(value = "actualSales", alternate = ["actual_sales"]) val actualSales: Double? = null,
    val variance: Double? = null,
    val status: String? = null,
)

data class MenuItem(
    val id: Int,
    val name: String,
    val price: Double,
    val active: Boolean,
    @SerializedName("sort_order") val sortOrder: Int,
    @SerializedName("tracking_mode") val trackingMode: String = "production",
)

data class SalesTallySummaryResponse(
    val summary: List<TallySummaryRow> = emptyList(),
)

data class TallySummaryRow(
    @SerializedName("item_id") val itemId: Int,
    val name: String,
    val produced: Int = 0,
    @SerializedName("bowl_single") val bowlSingle: Int = 0,
    @SerializedName("bowl_double") val bowlDouble: Int = 0,
    @SerializedName("leftover") val leftover: Int = 0,
    val price: Double,
    @SerializedName("tracking_mode") val trackingMode: String,
)

// ── Tasks ─────────────────────────────────────────────────────────────────────

data class TasksResponse(val tasks: List<Task> = emptyList())

data class Task(
    val id: Int,
    val title: String,
    val description: String? = null,
    val assignees: List<String> = emptyList(),
    @SerializedName("due_date") val dueDate: String? = null,
    val status: String,
    @SerializedName("created_at") val createdAt: String,
    val comments: List<TaskComment> = emptyList(),
)

data class TaskComment(
    val id: Int,
    val comment: String,
    @SerializedName("status_at") val statusAt: String? = null,
    @SerializedName("created_at") val createdAt: String,
)

data class SaveTaskRequest(
    val title: String,
    val description: String?,
    val assignees: List<String>,
    val dueDate: String?,
    val status: String,
)

// ── Products / Menu ───────────────────────────────────────────────────────────

data class ProductsResponse(val items: List<MenuItem> = emptyList())
