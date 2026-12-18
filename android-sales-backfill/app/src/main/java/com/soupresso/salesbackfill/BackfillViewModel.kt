package com.soupresso.salesbackfill

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

enum class CellState { BLOCKED, PENDING, PARTIAL, COMPLETE, OFF_DAY, NO_DATA }

data class UiData(
    val loaded: Boolean = false,
    val entries: Map<LocalDate, Map<String, ItemEntry>> = emptyMap(),
    val statuses: Map<LocalDate, DayStatus> = emptyMap(),
    val photoVersion: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
class BackfillViewModel(app: Application) : AndroidViewModel(app) {
    private val db = BackfillDb(app)

    /** Serial queue: writes land in SQLite in exactly the order they were typed. */
    private val writer = Dispatchers.IO.limitedParallelism(1)

    private val _data = MutableStateFlow(UiData())
    val data: StateFlow<UiData> = _data.asStateFlow()

    val today: LocalDate get() = LocalDate.now()

    init {
        viewModelScope.launch {
            val (e, s) = withContext(writer) { db.loadEntries() to db.loadStatuses() }
            val items = withContext(writer) { db.loadItems() }
            if (items.isNotEmpty()) ItemCatalog.all = items
            _data.update { it.copy(loaded = true, entries = e, statuses = s) }
        }
    }

    fun entry(date: LocalDate, key: String): ItemEntry =
        _data.value.entries[date]?.get(key) ?: ItemEntry()

    fun setEntry(date: LocalDate, key: String, e: ItemEntry) {
        _data.update { d ->
            val day = (d.entries[date] ?: emptyMap()).toMutableMap()
            if (e.isEmpty) day.remove(key) else day[key] = e
            val all = d.entries.toMutableMap()
            if (day.isEmpty()) all.remove(date) else all[date] = day
            d.copy(entries = all)
        }
        viewModelScope.launch(writer) { db.saveEntry(date, key, e) }
    }

    fun setField(date: LocalDate, key: String, field: FieldKey, value: Int?) =
        setEntry(date, key, entry(date, key).with(field, value))

    fun setStatus(date: LocalDate, status: DayStatus?) {
        _data.update { d ->
            val st = d.statuses.toMutableMap()
            val all = d.entries.toMutableMap()
            if (status == null) st.remove(date) else {
                st[date] = status
                all.remove(date)
            }
            d.copy(statuses = st, entries = all)
        }
        viewModelScope.launch(writer) { db.setStatus(date, status) }
    }

    fun cellState(date: LocalDate, d: UiData = _data.value): CellState {
        if (date.isBefore(MIN_DATE) || date.isAfter(today)) return CellState.BLOCKED
        when (d.statuses[date]) {
            DayStatus.OFF_DAY -> return CellState.OFF_DAY
            DayStatus.NO_DATA -> return CellState.NO_DATA
            null -> Unit
        }
        val day = d.entries[date] ?: return CellState.PENDING
        val items = itemsFor(date)
        if (items.none { day[it.key] != null }) return CellState.PENDING
        val complete = items.count { day[it.key]?.isComplete(it) == true }
        return if (complete == items.size) CellState.COMPLETE else CellState.PARTIAL
    }

    fun completeCount(date: LocalDate, d: UiData = _data.value): Int {
        val day = d.entries[date] ?: return 0
        return itemsFor(date).count { day[it.key]?.isComplete(it) == true }
    }

    /** Earliest date that still needs work (not complete, not marked). */
    fun firstUnfinishedDate(d: UiData = _data.value): LocalDate? =
        generateSequence(MIN_DATE) { it.plusDays(1) }
            .takeWhile { !it.isAfter(today) }
            .firstOrNull { cellState(it, d).let { s -> s == CellState.PENDING || s == CellState.PARTIAL } }

    fun exportData() = ExportData(_data.value.entries, _data.value.statuses, today)

    // ---- item management (Manage items screen) ----
    /** Add a new item or replace an existing one (matched by key). */
    fun saveItem(item: SalesItem) {
        val list = ItemCatalog.all.toMutableList()
        val i = list.indexOfFirst { it.key == item.key }
        if (i >= 0) list[i] = item else list += item.copy(sortOrder = (list.maxOfOrNull { it.sortOrder } ?: -1) + 1)
        ItemCatalog.all = list.sortedBy { it.sortOrder }
        val saved = ItemCatalog.find(item.key) ?: item
        viewModelScope.launch(writer) { db.saveItems(listOf(saved)) }
    }

    fun setItemActive(key: String, active: Boolean) {
        ItemCatalog.find(key)?.let { saveItem(it.copy(active = active)) }
    }

    /** Move an item up (-1) or down (+1) in the card order. */
    fun moveItem(key: String, delta: Int) {
        val list = ItemCatalog.all.toMutableList()
        val i = list.indexOfFirst { it.key == key }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        val renumbered = list.mapIndexed { n, it -> it.copy(sortOrder = n) }
        ItemCatalog.all = renumbered
        viewModelScope.launch(writer) { db.saveItems(renumbered) }
    }

    /** Days with numbers entered for this item (deleting is only allowed at 0). */
    fun entryDayCount(key: String): Int =
        _data.value.entries.values.count { day -> day[key]?.isEmpty == false }

    /** Days before [date] that already have numbers for this item (hidden if launch moves past them). */
    fun entryDaysBefore(key: String, date: LocalDate): Int =
        _data.value.entries.count { (d, day) -> d.isBefore(date) && day[key]?.isEmpty == false }

    fun deleteItem(key: String): Boolean {
        val item = ItemCatalog.find(key) ?: return false
        if (item.isDefault || entryDayCount(key) > 0) return false
        ItemCatalog.all = ItemCatalog.all.filter { it.key != key }
        viewModelScope.launch(writer) { db.deleteItem(key) }
        clearPhoto(key)
        return true
    }

    fun newItemKey(): String = "custom_" + System.currentTimeMillis().toString(36)

    fun nextCardColor(): androidx.compose.ui.graphics.Color =
        androidx.compose.ui.graphics.Color(CARD_COLORS[ItemCatalog.all.size % CARD_COLORS.size])

    // ---- optional card photos (long-press a card to set) ----
    private fun photoFile(key: String) = File(getApplication<Application>().filesDir, "photos/$key.jpg")

    fun loadPhoto(key: String): Bitmap? {
        val f = photoFile(key)
        return if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
    }

    fun setPhoto(key: String, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 480 && bounds.outHeight / (sample * 2) >= 480) sample *= 2
            val bmp = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@launch
            val f = photoFile(key)
            f.parentFile?.mkdirs()
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            _data.update { it.copy(photoVersion = it.photoVersion + 1) }
        }
    }

    fun clearPhoto(key: String) {
        photoFile(key).delete()
        _data.update { it.copy(photoVersion = it.photoVersion + 1) }
    }
}
