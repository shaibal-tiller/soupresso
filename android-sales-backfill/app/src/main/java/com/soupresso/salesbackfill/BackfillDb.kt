package com.soupresso.salesbackfill

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.Instant
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.time.LocalDate

/**
 * On-device SQLite store. Every keystroke is written here, so closing the app
 * (or the phone dying) never loses typed numbers.
 *
 * item_entries columns use the production DB column names:
 *   quantity      -> production_entries.quantity (made, or sold for sold-only items)
 *   leftover_qty  -> production_leftovers.leftover_qty (returned)
 *   single_count  -> bowl_counts.single_count (dokan soup)
 *   total_bowls   -> parcel soup bowls; exported as single_count = total_bowls - double_count
 *   double_count  -> bowl_counts.double_count
 */
class BackfillDb(context: Context) : SQLiteOpenHelper(context, "sales_backfill.db", null, 2) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE item_entries (
                entry_date   TEXT NOT NULL,
                item_key     TEXT NOT NULL,
                quantity     INTEGER,
                leftover_qty INTEGER,
                single_count INTEGER,
                total_bowls  INTEGER,
                double_count INTEGER,
                updated_at   TEXT NOT NULL,
                PRIMARY KEY (entry_date, item_key)
            )"""
        )
        db.execSQL(
            """CREATE TABLE day_status (
                entry_date TEXT PRIMARY KEY,
                status     TEXT NOT NULL,
                updated_at TEXT NOT NULL
            )"""
        )
        createItems(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createItems(db)
    }

    /** v2: the managed item list (cards), seeded with the built-in defaults. */
    private fun createItems(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE items (
                item_key       TEXT PRIMARY KEY,
                label          TEXT NOT NULL,
                emoji          TEXT NOT NULL,
                kind           TEXT NOT NULL,
                menu_item_name TEXT NOT NULL,
                tracking_mode  TEXT NOT NULL,
                color          INTEGER NOT NULL,
                sort_order     INTEGER NOT NULL,
                active         INTEGER NOT NULL DEFAULT 1,
                is_default     INTEGER NOT NULL DEFAULT 0,
                available_from TEXT
            )"""
        )
        DEFAULT_ITEMS.forEach { insertItem(db, it) }
    }

    private fun itemValues(it: SalesItem) = ContentValues().apply {
        put("item_key", it.key)
        put("label", it.label)
        put("emoji", it.emoji)
        put("kind", it.kind.name)
        put("menu_item_name", it.menuItemName)
        put("tracking_mode", it.trackingMode)
        put("color", it.color.toArgb())
        put("sort_order", it.sortOrder)
        put("active", if (it.active) 1 else 0)
        put("is_default", if (it.isDefault) 1 else 0)
        put("available_from", it.launchDate.toString()) // column holds the item's launch date
    }

    private fun insertItem(db: SQLiteDatabase, item: SalesItem) {
        db.insertWithOnConflict("items", null, itemValues(item), SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun loadItems(): List<SalesItem> {
        val out = mutableListOf<SalesItem>()
        readableDatabase.rawQuery(
            "SELECT item_key, label, emoji, kind, menu_item_name, tracking_mode, color, sort_order, active, " +
                "is_default, available_from FROM items ORDER BY sort_order, label",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val kind = runCatching { EntryKind.valueOf(c.getString(3)) }.getOrNull() ?: continue
                out += SalesItem(
                    key = c.getString(0), label = c.getString(1), emoji = c.getString(2), kind = kind,
                    menuItemName = c.getString(4), trackingMode = c.getString(5), color = Color(c.getInt(6)),
                    sortOrder = c.getInt(7), active = c.getInt(8) == 1, isDefault = c.getInt(9) == 1,
                    launchDate = if (c.isNull(10)) SHOP_OPENING_DATE else LocalDate.parse(c.getString(10)),
                )
            }
        }
        return out
    }

    /** Insert/replace items (one transaction, so a reorder never half-saves). */
    fun saveItems(items: List<SalesItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            items.forEach { insertItem(db, it) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun deleteItem(key: String) {
        writableDatabase.delete("items", "item_key = ?", arrayOf(key))
    }

    /** Number of dates with any numbers entered for an item. */
    fun entryDayCount(key: String): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM item_entries WHERE item_key = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    fun loadEntries(): Map<LocalDate, Map<String, ItemEntry>> {
        val out = mutableMapOf<LocalDate, MutableMap<String, ItemEntry>>()
        readableDatabase.rawQuery(
            "SELECT entry_date, item_key, quantity, leftover_qty, single_count, total_bowls, double_count FROM item_entries",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val date = LocalDate.parse(c.getString(0))
                out.getOrPut(date) { mutableMapOf() }[c.getString(1)] = ItemEntry(
                    quantity = c.intOrNull(2),
                    leftoverQty = c.intOrNull(3),
                    singleCount = c.intOrNull(4),
                    totalBowls = c.intOrNull(5),
                    doubleCount = c.intOrNull(6),
                )
            }
        }
        return out
    }

    fun loadStatuses(): Map<LocalDate, DayStatus> {
        val out = mutableMapOf<LocalDate, DayStatus>()
        readableDatabase.rawQuery("SELECT entry_date, status FROM day_status", null).use { c ->
            while (c.moveToNext()) {
                DayStatus.fromDb(c.getString(1))?.let { out[LocalDate.parse(c.getString(0))] = it }
            }
        }
        return out
    }

    fun saveEntry(date: LocalDate, itemKey: String, e: ItemEntry) {
        val db = writableDatabase
        if (e.isEmpty) {
            db.delete("item_entries", "entry_date = ? AND item_key = ?", arrayOf(date.toString(), itemKey))
            return
        }
        val v = ContentValues().apply {
            put("entry_date", date.toString())
            put("item_key", itemKey)
            putIntOrNull("quantity", e.quantity)
            putIntOrNull("leftover_qty", e.leftoverQty)
            putIntOrNull("single_count", e.singleCount)
            putIntOrNull("total_bowls", e.totalBowls)
            putIntOrNull("double_count", e.doubleCount)
            put("updated_at", Instant.now().toString())
        }
        db.insertWithOnConflict("item_entries", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Setting a status clears that day's item entries; null clears the status. */
    fun setStatus(date: LocalDate, status: DayStatus?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (status == null) {
                db.delete("day_status", "entry_date = ?", arrayOf(date.toString()))
            } else {
                db.delete("item_entries", "entry_date = ?", arrayOf(date.toString()))
                val v = ContentValues().apply {
                    put("entry_date", date.toString())
                    put("status", status.dbValue)
                    put("updated_at", Instant.now().toString())
                }
                db.insertWithOnConflict("day_status", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun Cursor.intOrNull(i: Int): Int? = if (isNull(i)) null else getInt(i)

    private fun ContentValues.putIntOrNull(k: String, v: Int?) {
        if (v == null) putNull(k) else put(k, v)
    }
}
