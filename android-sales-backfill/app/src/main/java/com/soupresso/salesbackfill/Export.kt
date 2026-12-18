package com.soupresso.salesbackfill

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Turns the on-device data into rows shaped like the production tables
 * (production_entries, production_leftovers, bowl_counts, daily_entries).
 * item_id is not known on the phone, so every row carries menu_item_name
 * (= menu_items.name) for the importer to resolve.
 */
class ExportData(
    private val entries: Map<LocalDate, Map<String, ItemEntry>>,
    private val statuses: Map<LocalDate, DayStatus>,
    private val today: LocalDate,
) {
    private val dates: List<LocalDate> = generateSequence(MIN_DATE) { it.plusDays(1) }
        .takeWhile { !it.isAfter(today) }.toList()

    /** Every item, including hidden ones, so numbers already entered are never dropped from the export. */
    private val allItems: List<SalesItem> = ItemCatalog.all

    /** Nothing exports for marked days, or for dates before the item's launch date. */
    private fun entry(d: LocalDate, item: SalesItem): ItemEntry? =
        if (statuses[d] != null || d.isBefore(item.launchDate)) null else entries[d]?.get(item.key)

    fun dayStatusLabel(d: LocalDate): String {
        statuses[d]?.let { return it.dbValue }
        val dayItems = itemsFor(d)
        val n = dayItems.count { entry(d, it)?.isComplete(it) == true }
        val any = dayItems.any { entry(d, it) != null }
        return when {
            any && n == dayItems.size -> "complete"
            any -> "partial"
            else -> "pending"
        }
    }

    // ---- table-shaped rows ----
    data class Row(val values: List<Any?>)

    val productionEntriesHeader = listOf("entry_date", "item_key", "menu_item_name", "quantity", "carried_over", "carried_from")
    val productionLeftoversHeader = listOf("entry_date", "item_key", "menu_item_name", "leftover_qty", "carried_forward")
    val bowlCountsHeader = listOf("entry_date", "item_key", "menu_item_name", "single_count", "double_count")
    val dailyEntriesHeader = listOf("entry_date", "is_off_day", "day_status")
    val menuItemsHeader = listOf("item_key", "name", "tracking_mode", "app_entry_kind", "app_label", "active", "launch_date")

    fun productionEntries(): List<Row> = dates.flatMap { d ->
        allItems.filter {
            it.trackingMode == "production" && (it.kind == EntryKind.MADE_RETURNED || it.kind == EntryKind.SOLD)
        }.mapNotNull { item ->
            val q = entry(d, item)?.quantity ?: return@mapNotNull null
            if (q <= 0) null // production_entries.quantity has CHECK (quantity > 0)
            else Row(listOf(d.toString(), item.key, item.menuItemName, q, false, null))
        }
    }

    fun productionLeftovers(): List<Row> = dates.flatMap { d ->
        allItems.filter { it.kind == EntryKind.MADE_RETURNED }.mapNotNull { item ->
            val e = entry(d, item) ?: return@mapNotNull null
            if (e.quantity == null) return@mapNotNull null
            Row(listOf(d.toString(), item.key, item.menuItemName, e.leftoverQty ?: 0, false))
        }
    }

    fun bowlCounts(): List<Row> = dates.flatMap { d ->
        allItems.mapNotNull { item ->
            val e = entry(d, item) ?: return@mapNotNull null
            when (item.kind) {
                // sold-only items tracked as bowl_single in menu_items (Meat Box, Nachos)
                EntryKind.SOLD -> if (item.trackingMode != "bowl_single") null else e.quantity?.let {
                    Row(listOf(d.toString(), item.key, item.menuItemName, it, 0))
                }
                // bowl_double items: single_count = bowls holding one portion
                EntryKind.BOWLS_DOUBLE -> e.totalBowls?.let {
                    Row(listOf(d.toString(), item.key, item.menuItemName, e.parcelSingleCount(), e.doubleCount ?: 0))
                }
                else -> null
            }
        } + allItems.filter { it.kind == EntryKind.SOUP }.map { entries(d, it) }.flatMap { e ->
            listOfNotNull<Row>(
                e?.singleCount?.let { Row(listOf(d.toString(), "soup_dokan", SOUP_DOKAN_NAME, it, 0)) },
                e?.totalBowls?.let {
                    Row(listOf(d.toString(), "soup_parcel", SOUP_PARCEL_NAME, e.parcelSingleCount(), e.doubleCount ?: 0))
                },
            )
        }
    }

    private fun entries(d: LocalDate, item: SalesItem) = entry(d, item)

    /** Only marked days — the cash entry (daily_entries) itself isn't backfilled here. */
    fun dailyEntries(): List<Row> = dates.mapNotNull { d ->
        statuses[d]?.let { Row(listOf(d.toString(), it == DayStatus.OFF_DAY, it.dbValue)) }
    }

    fun menuItems(): List<Row> = allItems.flatMap {
        val from = it.launchDate.toString()
        if (it.kind == EntryKind.SOUP) listOf(
            Row(listOf("soup_dokan", SOUP_DOKAN_NAME, "bowl_single", "soup", it.label, it.active, from)),
            Row(listOf("soup_parcel", SOUP_PARCEL_NAME, "bowl_double", "soup", it.label, it.active, from)),
        ) else listOf(Row(listOf(it.key, it.menuItemName, it.trackingMode, it.kind.name.lowercase(), it.label, it.active, from)))
    }

    /** One row per date with every item's numbers side by side (easy to eyeball vs. paper). */
    fun summaryHeader(): List<String> {
        val cols = mutableListOf("entry_date", "weekday", "day_status", "items_complete")
        allItems.forEach { item ->
            when (item.kind) {
                EntryKind.BOWLS_DOUBLE -> cols += listOf(
                    "${item.key}_total_bowls", "${item.key}_double_count", "${item.key}_single_count", "${item.key}_sold"
                )
                EntryKind.MADE_RETURNED -> cols += listOf("${item.key}_quantity", "${item.key}_leftover_qty", "${item.key}_sold")
                EntryKind.SOLD -> cols += "${item.key}_sold"
                EntryKind.SOUP -> cols += listOf(
                    "soup_dokan_single_count",
                    "soup_parcel_total_bowls", "soup_parcel_double_count", "soup_parcel_single_count", "soup_parcel_sold"
                )
            }
        }
        return cols
    }

    fun summaryRows(): List<Row> = dates.map { d ->
        val v = mutableListOf<Any?>(
            d.toString(), d.dayOfWeek.name.take(3), dayStatusLabel(d),
            itemsFor(d).count { entry(d, it)?.isComplete(it) == true },
        )
        allItems.forEach { item ->
            val e = entry(d, item)
            when (item.kind) {
                EntryKind.BOWLS_DOUBLE -> v.addAll(listOf(e?.totalBowls, e?.doubleCount, e?.parcelSingleCount(), e?.parcelSold()))
                EntryKind.MADE_RETURNED -> v.addAll(listOf(e?.quantity, e?.leftoverQty, e?.sold(item)))
                EntryKind.SOLD -> v.add(e?.quantity)
                EntryKind.SOUP -> v.addAll(listOf(e?.singleCount, e?.totalBowls, e?.doubleCount, e?.parcelSingleCount(), e?.parcelSold()))
            }
        }
        Row(v)
    }

    // ---- JSON ----
    fun toJson(): String {
        fun table(header: List<String>, rows: List<Row>) = JSONArray().apply {
            rows.forEach { r ->
                put(JSONObject().apply { header.forEachIndexed { i, h -> put(h, r.values[i] ?: JSONObject.NULL) } })
            }
        }
        val root = JSONObject()
        root.put("export_meta", JSONObject().apply {
            put("app", "soupresso-sales-backfill")
            put("format_version", 2)
            put("exported_at", Instant.now().toString())
            put("date_from", MIN_DATE.toString())
            put("date_to", today.toString())
            put(
                "notes",
                "Rows mirror production tables. Resolve item_id via menu_items.name = menu_item_name. " +
                    "bowl_counts quantity sold = single_count + 2*double_count. " +
                    "production sold = sum(production_entries.quantity) - production_leftovers.leftover_qty. " +
                    "carried_forward is false: returned pieces are not auto-added to the next day."
            )
        })
        root.put("menu_items", table(menuItemsHeader, menuItems()))
        root.put("daily_entries", table(dailyEntriesHeader, dailyEntries()))
        root.put("no_data_dates", JSONArray(statuses.filterValues { it == DayStatus.NO_DATA }.keys.sorted().map { it.toString() }))
        root.put("production_entries", table(productionEntriesHeader, productionEntries()))
        root.put("production_leftovers", table(productionLeftoversHeader, productionLeftovers()))
        root.put("bowl_counts", table(bowlCountsHeader, bowlCounts()))
        root.put("daily_summary", table(summaryHeader(), summaryRows()))
        return root.toString(2)
    }

    // ---- XLSX ----
    fun toXlsx(): ByteArray = XlsxWriter.write(
        listOf(
            Sheet("daily_summary", summaryHeader(), summaryRows()),
            Sheet("production_entries", productionEntriesHeader, productionEntries()),
            Sheet("production_leftovers", productionLeftoversHeader, productionLeftovers()),
            Sheet("bowl_counts", bowlCountsHeader, bowlCounts()),
            Sheet("daily_entries", dailyEntriesHeader, dailyEntries()),
            Sheet("menu_items", menuItemsHeader, menuItems()),
        )
    )

    data class Sheet(val name: String, val header: List<String>, val rows: List<Row>)
}

/** Minimal dependency-free .xlsx writer (inline strings, numeric cells, bold frozen header). */
object XlsxWriter {
    fun write(sheets: List<ExportData.Sheet>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            fun add(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            add(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
${sheets.indices.joinToString("\n") { """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" }}
</Types>"""
            )
            add(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            add(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets>
${sheets.mapIndexed { i, s -> """<sheet name="${esc(s.name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("\n")}
</sheets>
</workbook>"""
            )
            add(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
${sheets.indices.joinToString("\n") { """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" }}
<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )
            add(
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts>
<fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>
<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs>
<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
</styleSheet>"""
            )
            sheets.forEachIndexed { i, s -> add("xl/worksheets/sheet${i + 1}.xml", sheetXml(s)) }
        }
        return bos.toByteArray()
    }

    private fun sheetXml(s: ExportData.Sheet): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        append("<sheetData>")
        append(rowXml(1, s.header, bold = true))
        s.rows.forEachIndexed { i, r -> append(rowXml(i + 2, r.values, bold = false)) }
        append("</sheetData></worksheet>")
    }

    private fun rowXml(rowNum: Int, values: List<Any?>, bold: Boolean): String = buildString {
        append("""<row r="$rowNum">""")
        values.forEachIndexed { c, v ->
            val ref = colName(c) + rowNum
            val style = if (bold) """ s="1"""" else ""
            when (v) {
                null -> Unit
                is Number -> append("""<c r="$ref"$style><v>$v</v></c>""")
                is Boolean -> append("""<c r="$ref" t="b"$style><v>${if (v) 1 else 0}</v></c>""")
                else -> append("""<c r="$ref" t="inlineStr"$style><is><t>${esc(v.toString())}</t></is></c>""")
            }
        }
        append("</row>")
    }

    private fun colName(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A' + rem))
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
