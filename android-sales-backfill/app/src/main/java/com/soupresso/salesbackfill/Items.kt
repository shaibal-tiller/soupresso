package com.soupresso.salesbackfill

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import java.time.LocalDate

/** First date the backfill covers (calendar minimum). Declared before DEFAULT_ITEMS: top-level vals init in order. */
val MIN_DATE: LocalDate = LocalDate.of(2026, 9, 1)

/** First recorded trading day (daily_entries) — the default launch date for the built-in items. */
val SHOP_OPENING_DATE: LocalDate = LocalDate.of(2026, 8, 11)

/** Earliest launch date the picker allows. */
val EARLIEST_LAUNCH_DATE: LocalDate = LocalDate.of(2026, 1, 1)

/** How an item is counted on the paper sheet. */
enum class EntryKind {
    /** Batch items: pieces made + pieces returned (leftover). Sold = made - returned. */
    MADE_RETURNED,
    /** Sold-only items: one number, the quantity sold. */
    SOLD,
    /**
     * Soup, one card: dokan (dine-in) bowls sold, plus parcel total bowls and how many
     * of those were doubles (parcel sold = total + double). Exported as two menu items.
     */
    SOUP,
    /** Bowls with doubles (bowl_double): total bowls + how many were doubles. Sold = total + double. */
    BOWLS_DOUBLE,
}

/** Entry types offered when adding an item (SOUP is the built-in soup card only). */
enum class ItemType(val label: String, val help: String, val kind: EntryKind, val trackingMode: String) {
    MADE_RETURNED("Made + Returned", "Batch item: pieces made and returned → production_entries + production_leftovers",
        EntryKind.MADE_RETURNED, "production"),
    SOLD_PRODUCTION("Sold count (production)", "One number sold → production_entries",
        EntryKind.SOLD, "production"),
    SOLD_BOWL("Sold count (bowl count)", "One number sold → bowl_counts.single_count",
        EntryKind.SOLD, "bowl_single"),
    BOWLS_DOUBLE("Bowls + doubles", "Total bowls and how many were double → bowl_counts (bowl_double)",
        EntryKind.BOWLS_DOUBLE, "bowl_double");

    companion object {
        fun of(kind: EntryKind, trackingMode: String): ItemType? =
            values().firstOrNull { it.kind == kind && it.trackingMode == trackingMode }
    }
}

/** The local column an input field writes to. Names mirror the production DB columns. */
enum class FieldKey { QUANTITY, LEFTOVER_QTY, SINGLE_COUNT, TOTAL_BOWLS, DOUBLE_COUNT }

data class FieldSpec(val key: FieldKey, val label: String)

/**
 * One card in the day grid.
 * [menuItemName] must match `menu_items.name` in the production DB; the import
 * looks items up by name because ids differ between databases.
 * [trackingMode] mirrors `menu_items.tracking_mode`.
 */
data class SalesItem(
    val key: String,
    val label: String,
    val emoji: String,
    val kind: EntryKind,
    val menuItemName: String,
    val trackingMode: String,
    val color: Color,
    val sortOrder: Int = 0,
    val active: Boolean = true,
    val isDefault: Boolean = false,
    /** Date the item started selling. Its card only appears (and only counts as missing) from this date. */
    val launchDate: LocalDate = SHOP_OPENING_DATE,
) {
    fun availableOn(date: LocalDate) = active && !date.isBefore(launchDate)

    val typeLabel: String
        get() = if (kind == EntryKind.SOUP) "Soup (dokan + parcel)" else ItemType.of(kind, trackingMode)?.label ?: kind.name

    val fields: List<FieldSpec>
        get() = when (kind) {
            EntryKind.MADE_RETURNED -> listOf(
                FieldSpec(FieldKey.QUANTITY, "Made"),
                FieldSpec(FieldKey.LEFTOVER_QTY, "Returned"),
            )
            EntryKind.SOLD -> listOf(FieldSpec(FieldKey.QUANTITY, "Sold"))
            EntryKind.SOUP -> listOf(
                FieldSpec(FieldKey.SINGLE_COUNT, "Dokan – bowls sold"),
                FieldSpec(FieldKey.TOTAL_BOWLS, "Parcel – total bowls"),
                FieldSpec(FieldKey.DOUBLE_COUNT, "Parcel – of which double"),
            )
            EntryKind.BOWLS_DOUBLE -> listOf(
                FieldSpec(FieldKey.TOTAL_BOWLS, "Total bowls"),
                FieldSpec(FieldKey.DOUBLE_COUNT, "Of which double"),
            )
        }
}

/** The soup card feeds two production menu_items. */
const val SOUP_DOKAN_NAME = "Thai Soup (Chicken & Mushroom)"   // bowl_single
const val SOUP_PARCEL_NAME = "Parcel Soup (Thai Soup, to go)"  // bowl_double

/** The built-in items, seeded into the on-device items table on first run. */
val DEFAULT_ITEMS = listOf(
    SalesItem("wonton", "Wonton", "🥠", EntryKind.MADE_RETURNED, "Chicken Onthon (per pc)", "production", Color(0xFFF3D9A4)),
    SalesItem("roll", "Roll", "🌯", EntryKind.MADE_RETURNED, "Chicken Spring Roll", "production", Color(0xFFEFC9A0)),
    SalesItem("taquitos", "Taquitos (Twisted Roll)", "🌮", EntryKind.MADE_RETURNED, "Taquitos (per pc)", "production", Color(0xFFF5E1B8)),
    SalesItem("fried_chicken", "Fried Chicken", "🍗", EntryKind.MADE_RETURNED, "Fried Chicken", "production", Color(0xFFF0C38E)),
    SalesItem("meatbox", "Meat Box", "🍱", EntryKind.SOLD, "Chicken Meat Box", "bowl_single", Color(0xFFD9E7D0)),
    SalesItem("nachos", "Nachos", "🧀", EntryKind.SOLD, "Nachos", "bowl_single", Color(0xFFF7E7A1)),
    SalesItem("momos", "Momos", "🥟", EntryKind.SOLD, "Momo (per pc)", "production", Color(0xFFE6DCCF)),
    SalesItem("soup", "Soup", "🍲", EntryKind.SOUP, SOUP_DOKAN_NAME, "bowl_single", Color(0xFFF2CDB8)),
).mapIndexed { i, it -> it.copy(sortOrder = i, isDefault = true) }

/** Production menu_items names (checked 2026-11-26) — offered as suggestions when adding an item. */
val KNOWN_MENU_NAMES = listOf(
    "Chicken Spring Roll", "Fried Chicken", "Momo (per pc)", "Chicken Onthon (per pc)", "Taquitos (per pc)",
    "Parcel Soup (Thai Soup, to go)", "Thai Soup (Chicken & Mushroom)", "Nachos", "Chicken Meat Box",
)

val CARD_COLORS = listOf(
    0xFFF3D9A4, 0xFFD6E4EC, 0xFFE3D5EE, 0xFFD9E7D0, 0xFFF7E7A1, 0xFFF2CDB8, 0xFFE6DCCF, 0xFFCFE3DF,
)

/**
 * The managed item list. Compose state, so every screen that reads it recomposes when items
 * are added, edited, hidden or reordered. Loaded from / saved to SQLite by the ViewModel.
 */
object ItemCatalog {
    var all: List<SalesItem> by mutableStateOf(DEFAULT_ITEMS)

    fun find(key: String) = all.firstOrNull { it.key == key }
}

/** Items shown for a date (active and available on that date), in display order. */
fun itemsFor(date: LocalDate): List<SalesItem> = ItemCatalog.all.filter { it.availableOn(date) }


/** Values typed for one item on one date. null = not entered yet. */
data class ItemEntry(
    val quantity: Int? = null,
    val leftoverQty: Int? = null,
    val singleCount: Int? = null,
    val totalBowls: Int? = null,
    val doubleCount: Int? = null,
) {
    operator fun get(key: FieldKey): Int? = when (key) {
        FieldKey.QUANTITY -> quantity
        FieldKey.LEFTOVER_QTY -> leftoverQty
        FieldKey.SINGLE_COUNT -> singleCount
        FieldKey.TOTAL_BOWLS -> totalBowls
        FieldKey.DOUBLE_COUNT -> doubleCount
    }

    fun with(key: FieldKey, value: Int?): ItemEntry = when (key) {
        FieldKey.QUANTITY -> copy(quantity = value)
        FieldKey.LEFTOVER_QTY -> copy(leftoverQty = value)
        FieldKey.SINGLE_COUNT -> copy(singleCount = value)
        FieldKey.TOTAL_BOWLS -> copy(totalBowls = value)
        FieldKey.DOUBLE_COUNT -> copy(doubleCount = value)
    }

    val isEmpty: Boolean
        get() = FieldKey.values().all { this[it] == null }

    fun isComplete(item: SalesItem) = item.fields.all { this[it.key] != null }

    fun validationError(item: SalesItem): String? = when (item.kind) {
        EntryKind.MADE_RETURNED ->
            if ((leftoverQty ?: 0) > (quantity ?: Int.MAX_VALUE)) "Returned can't be more than made" else null
        EntryKind.SOUP, EntryKind.BOWLS_DOUBLE ->
            if ((doubleCount ?: 0) > (totalBowls ?: Int.MAX_VALUE)) "Doubles can't be more than total bowls" else null
        else -> null
    }

    /** Units sold, matching lib/sales-tally.js quantitySoldForItem. */
    fun sold(item: SalesItem): Int? = when (item.kind) {
        EntryKind.MADE_RETURNED -> quantity?.let { (it - (leftoverQty ?: 0)).coerceAtLeast(0) }
        EntryKind.SOLD -> quantity
        EntryKind.SOUP -> if (singleCount == null && totalBowls == null) null
            else (singleCount ?: 0) + (parcelSold() ?: 0)
        EntryKind.BOWLS_DOUBLE -> parcelSold()
    }

    /** Parcel portions sold = total bowls + doubles. */
    fun parcelSold(): Int? = totalBowls?.let { it + (doubleCount ?: 0) }

    /** bowl_counts.single_count for parcel soup: bowls holding one portion. */
    fun parcelSingleCount(): Int? = totalBowls?.let { (it - (doubleCount ?: 0)).coerceAtLeast(0) }

    /** Fill secondary fields left blank with 0 once the primary one is entered. */
    fun withBlankSecondaryAsZero(item: SalesItem): ItemEntry = when (item.kind) {
        EntryKind.MADE_RETURNED -> if (quantity != null && leftoverQty == null) copy(leftoverQty = 0) else this
        EntryKind.SOUP, EntryKind.BOWLS_DOUBLE ->
            if (totalBowls != null && doubleCount == null) copy(doubleCount = 0) else this
        else -> this
    }
}

enum class DayStatus(val dbValue: String, val label: String) {
    OFF_DAY("off_day", "Day off"),
    NO_DATA("no_data", "No data available");

    companion object {
        fun fromDb(v: String) = values().firstOrNull { it.dbValue == v }
    }
}
