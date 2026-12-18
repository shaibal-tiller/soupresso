package com.soupresso.cashregister.ui.entry

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soupresso.cashregister.data.model.BazarItem
import com.soupresso.cashregister.data.model.BhangtiDenomEntry
import com.soupresso.cashregister.data.model.EditableBazarLine
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*

// Wizard steps. Every number here follows the web app's daily-entry logic (lib/cash-math.js via
// util/CashMath.kt) — the Review step must show exactly what the web would show for the same inputs.

private val UNIT_CHOICES = listOf("kg", "500g", "250g", "100g", "gm", "litre", "pc", "dozen", "pack", "trip", "day", "roll", "person")

// ── Small shared pieces ───────────────────────────────────────────────────────

@Composable
internal fun SegToggle(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(appColors.bgCard).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                    .background(if (on) BrandGreen else Color.Transparent)
                    .clickable { onSelect(value) }.padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium,
                    color = if (on) Color.White else appColors.textSecondary)
            }
        }
    }
}

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary, modifier = modifier)

@Composable
private fun SectionLabel(text: String) =
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary,
        letterSpacing = 0.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))

@Composable
private fun ResultBar(label: String, value: Double, positive: Boolean? = null) {
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(8.dp))
            .background(BrandGreen.copy(alpha = 0.08f)).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = appColors.textSecondary)
        Text(formatTaka(value), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            color = when (positive) { true -> GreenPositive; false -> RedNegative; null -> BrandGreen })
    }
}

@Composable
private fun DenomCell(
    denom: Int, qty: Int, onQtyChange: (Int) -> Unit, modifier: Modifier = Modifier,
    marked: Boolean? = null, onToggleMarked: (() -> Unit)? = null, hint: String? = null,
) {
    val on = marked ?: (qty > 0)
    val usable = marked != false
    Column(
        modifier = modifier.clip(RoundedCornerShape(10.dp))
            .background(if (on) BrandGreen.copy(alpha = 0.06f) else appColors.bgCard)
            .border(1.dp, if (on) BrandGreen.copy(alpha = 0.35f) else appColors.borderLight, RoundedCornerShape(10.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (marked != null) {
                Checkbox(checked = marked, onCheckedChange = { onToggleMarked?.invoke() },
                    colors = CheckboxDefaults.colors(checkedColor = BrandGreen), modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(2.dp))
            }
            Text("৳$denom", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                color = if (on) BrandGreen else appColors.textSecondary)
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onQtyChange((qty - 1).coerceAtLeast(0)) }, enabled = usable, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Remove, null, tint = if (usable) BrandGreen else appColors.textTertiary, modifier = Modifier.size(16.dp))
            }
            NumpadTextField(
                value = if (qty == 0) "" else qty.toString(),
                onValueChange = { s -> onQtyChange(s.toIntOrNull()?.coerceAtLeast(0) ?: 0) },
                label = "Qty", enabled = usable, modifier = Modifier.width(78.dp), isDecimal = false,
            )
            IconButton(onClick = { onQtyChange(qty + 1) }, enabled = usable, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Add, null, tint = if (usable) BrandGreen else appColors.textTertiary, modifier = Modifier.size(16.dp))
            }
        }
        Text(
            if (on && qty > 0) "= ${formatTaka(denom.toDouble() * qty)}" else " ",
            style = MaterialTheme.typography.labelSmall, color = BrandGreen, fontFamily = FontFamily.Monospace,
        )
        if (hint != null) Hint(hint)
    }
}

@Composable
internal fun StepNavRow(onBack: (() -> Unit)? = null, onNext: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onBack != null) OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text("Back") }
        if (onNext != null) Button(
            onClick = onNext, modifier = Modifier.weight(1f),
            colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White), shape = RoundedCornerShape(10.dp),
        ) { Text("Next", fontWeight = FontWeight.SemiBold) }
    }
}

// ── Step 1: Count the box ─────────────────────────────────────────────────────

@Composable
internal fun BoxCountStep(state: EntryState, vm: EntryViewModel) {
    if (state.carryFromDate != null) {
        SoupressoCard {
            CardTitle("From ${dateShort(state.carryFromDate)}")
            CalcRow("Opening bhangti", state.carryOpeningBhangti)
            if (state.carryBazarAdvance > 0) CalcRow("Bazar advance", state.carryBazarAdvance)
        }
    }

    SoupressoCard {
        CardTitle("Count today's box")
        SegToggle(listOf("denom" to "By denomination", "total" to "Enter total"), state.boxMode, vm::setBoxMode)
        Spacer(Modifier.height(10.dp))
        if (state.boxMode == "denom") {
            STANDARD_DENOMINATIONS.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { denom ->
                        DenomCell(denom, state.denominations[denom] ?: 0, { vm.setDenom(denom, it) }, Modifier.weight(1f))
                    }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
            }
        } else {
            NumberTextField(state.totalDirect, vm::setTotalDirect, "Total amount in box (৳)")
        }
        ResultBar("Total counted", state.totalCounted)
    }

    SoupressoCard {
        CardTitle("Fresh bhangti from Cash in Hand")
        NumberTextField(state.bhangtiFromHome, vm::setBhangtiFromHome, "Amount (৳)")
        Spacer(Modifier.height(4.dp))
        Hint("Only enter if you brought fresh change from home today to put in the box. This will deduct from Cash in Hand.")
    }

    StepNavRow(onNext = { vm.setStep(WizardStep.BAZAR) })
}

// ── Step 2: Settle yesterday's bazar ──────────────────────────────────────────

@Composable
internal fun BazarStep(state: EntryState, vm: EntryViewModel) {
    val sm = state.summary()

    SoupressoCard {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            CardTitle("Bazar advance received")
            if (state.carryFromDate != null && state.carryBazarAdvance > 0) {
                Hint("From ${dateShort(state.carryFromDate)}: ${formatTaka(state.carryBazarAdvance)}")
            }
        }
        NumberTextField(state.bazarAdvanceReceived, vm::setBazarAdvanceReceived, "Advance given to chef for today's shopping (৳)")
    }

    SoupressoCard {
        CardTitle("Actual bazar cost today")
        SegToggle(listOf("items" to "Item list", "simple" to "Simple amount"), state.actualEntryMode, vm::setActualEntryMode)
        Spacer(Modifier.height(10.dp))
        if (state.actualEntryMode == "items") {
            Hint("Correct yesterday's plan to what was actually bought — adjust quantities and prices, remove what wasn't bought, add anything extra.")
            Spacer(Modifier.height(8.dp))
            BazarBasket(
                state = state, vm = vm, lines = state.actualLines, itemsTotal = state.actualItemsTotal,
                onAdd = vm::addActualLine, onRemove = vm::removeActualLine,
                onQty = vm::updateActualLineQty, onTotal = vm::updateActualLineTotal,
                onUnit = { k, u -> vm.updateActualLine(k, unit = u) },
            )
            Spacer(Modifier.height(8.dp))
            NumberTextField(
                value = fmt2(state.effectiveActualCost), onValueChange = vm::setActualTotal,
                label = "Actual total (৳)",
            )
            Hint("Change this only if the final total differs from the items above.", Modifier.padding(top = 4.dp))
        } else {
            NumberTextField(state.actualSimpleAmount, vm::setActualSimpleAmount, "Actual bazar cost (৳)")
        }
    }

    // Settlement with the chef. Variance = actual − advance.
    //  > 0: chef spent more than he was given. Whatever he already took from the box left before counting
    //       (added back to sales); the rest is paid back from the box at Review.
    //  < 0: chef returns the unspent advance into the box before counting — that cash is in the count
    //       but isn't sales, so it is subtracted from sales.
    SoupressoCard {
        CardTitle("Chef settlement")
        when {
            sm.bazarVariance > 0 -> {
                ResultBar(
                    if (sm.toReimburse > 0) "Reimburse chef from box" else "Already settled — nothing more to pay",
                    sm.toReimburse, positive = false.takeIf { sm.toReimburse > 0 },
                )
                Spacer(Modifier.height(10.dp))
                NumberTextField(state.bazarTakenFromBox, vm::setBazarTakenFromBox, "How much of ${formatTaka(sm.bazarVariance)} did the chef already take from the box?")
                Hint("Leave at ৳0 if he paid it from his own pocket — you'll pay him back from the box at Review.", Modifier.padding(top = 4.dp))
            }
            sm.bazarVariance < 0 -> {
                ResultBar("Chef returns to the box", -sm.bazarVariance, positive = true)
                Hint("Unspent advance goes back into the box before counting, so it is taken out of today's sales.", Modifier.padding(top = 6.dp))
            }
            else -> ResultBar("Exact — no variance", 0.0)
        }
    }

    SoupressoCard {
        CardTitle("Other cash taken from box")
        NumberTextField(state.otherCashOutBeforeCounting, vm::setOtherCashOutBeforeCounting, "Taken before counting (৳)")
        val other = state.otherCashOutBeforeCounting.toDoubleOrNull() ?: 0.0
        Hint(
            if (other > 0) "${formatTaka(other)} taken from box before counting — added back to sales total"
            else "e.g. paid an LPG vendor or supplier directly from the box before counting — adds back to your sales total",
            Modifier.padding(top = 4.dp),
        )
    }

    StepNavRow(onBack = { vm.setStep(WizardStep.BOX_COUNT) }, onNext = { vm.setStep(WizardStep.SALES) })
}

// ── Bazar basket (shared by "actual" and "tomorrow's plan") ───────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BazarBasket(
    state: EntryState, vm: EntryViewModel,
    lines: List<EditableBazarLine>, itemsTotal: Double,
    onAdd: (BazarItem?) -> Unit, onRemove: (String) -> Unit,
    onQty: (String, String) -> Unit, onTotal: (String, String) -> Unit, onUnit: (String, String) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    val addedIds = lines.mapNotNull { it.itemId }.toSet()
    val quick = state.bazarCatalog.filter { it.isFrequent && it.active && it.id !in addedIds }

    OutlinedButton(
        onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandGreen),
    ) {
        Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
        Text("Add item", fontWeight = FontWeight.SemiBold)
    }
    if (quick.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            quick.forEach { item ->
                AssistChip(
                    onClick = { onAdd(item) },
                    label = { Text("${item.icon ?: "⭐"} ${item.name}", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    if (lines.isEmpty()) {
        Text("No items yet — tap Add item", style = MaterialTheme.typography.bodySmall, color = appColors.textTertiary,
            modifier = Modifier.padding(vertical = 8.dp))
    } else {
        lines.forEach { line ->
            key(line.key) {
                BazarLineRow(line, { onQty(line.key, it) }, { onTotal(line.key, it) }, { onUnit(line.key, it) }, { onRemove(line.key) })
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = appColors.borderLight)
        }
        CalcRow("Items total", itemsTotal)
    }

    if (showPicker) {
        BazarItemPickerSheet(
            catalog = state.bazarCatalog, addedIds = addedIds,
            onAdd = { onAdd(it) }, onToggleFrequent = vm::toggleFrequent,
            onCreate = { name, bn, cat, unit, done -> vm.createCatalogItem(name, bn, cat, unit, "", done) },
            onAddAdHoc = { onAdd(null); showPicker = false },
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
private fun BazarLineRow(
    line: EditableBazarLine,
    onQtyChange: (String) -> Unit,
    onTotalChange: (String) -> Unit,
    onUnitChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val total = line.lineTotal
    // The total box shows what you type verbatim while it's active; otherwise the line's computed total.
    var totalDraft by remember(line.key) { mutableStateOf(fmtTotal(total)) }
    var totalActive by remember(line.key) { mutableStateOf(false) }
    if (!totalActive) totalDraft = fmtTotal(total)

    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(line.icon ?: "🛒", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = 8.dp))
            Column(Modifier.weight(1f)) {
                Text(line.name.ifBlank { "New item" }, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold, color = appColors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (line.nameBn != null) Text(line.nameBn, style = MaterialTheme.typography.bodySmall, color = appColors.textSecondary)
            }
            if (total > 0) Text(formatTaka(total), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                color = BrandGreen, modifier = Modifier.padding(horizontal = 6.dp))
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, "Remove", tint = appColors.textTertiary, modifier = Modifier.size(16.dp))
            }
        }
        if (line.unitBased && line.unitOptions.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                line.unitOptions.forEach { opt ->
                    FilterChip(
                        selected = opt == line.unit, onClick = { onUnitChange(opt) },
                        label = { Text(opt, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.height(30.dp),
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = Color.White),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (line.unitBased) {
                NumberTextField(
                    value = line.quantity, onValueChange = onQtyChange,
                    label = "Qty${if (line.unit != null) " (${line.unit})" else ""}", modifier = Modifier.weight(1f),
                )
            }
            NumpadTextField(
                value = totalDraft,
                onValueChange = { totalActive = true; totalDraft = it; onTotalChange(it) },
                label = if (line.unitBased) "Total ৳" else "Amount ৳", modifier = Modifier.weight(1f), isDecimal = true,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BazarItemPickerSheet(
    catalog: List<BazarItem>,
    addedIds: Set<Int>,
    onAdd: (BazarItem) -> Unit,
    onToggleFrequent: (BazarItem) -> Unit,
    onCreate: (name: String, nameBn: String, category: String, unit: String, done: (BazarItem?, String?) -> Unit) -> Unit,
    onAddAdHoc: () -> Unit,
    onDismiss: () -> Unit,
) {
    val active = catalog.filter { it.active }
    val categories = active.map { it.category }.distinct()
    val hasFrequent = active.any { it.isFrequent }
    var query by remember { mutableStateOf("") }
    // "★" = frequent, "ALL" = everything, otherwise a category name
    var view by remember { mutableStateOf(if (hasFrequent) "★" else "ALL") }
    var showNew by remember { mutableStateOf(false) }

    val shown = when {
        query.isNotBlank() -> active.filter {
            it.name.contains(query.trim(), ignoreCase = true) || (it.nameBn?.contains(query.trim()) == true)
        }
        view == "★" -> active.filter { it.isFrequent }
        view == "ALL" -> active
        else -> active.filter { it.category == view }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.fillMaxHeight(0.92f),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Add bazar items", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = onDismiss) { Text("Done", color = BrandGreen, fontWeight = FontWeight.Bold) }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("Search items…") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val chipColors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = Color.White)
                FilterChip(selected = query.isBlank() && view == "★", onClick = { view = "★"; query = "" },
                    label = { Text("⭐ Frequent", maxLines = 1, softWrap = false) }, colors = chipColors)
                FilterChip(selected = query.isBlank() && view == "ALL", onClick = { view = "ALL"; query = "" },
                    label = { Text("All", maxLines = 1) }, colors = chipColors)
                categories.forEach { c ->
                    FilterChip(selected = query.isBlank() && view == c, onClick = { view = c; query = "" },
                        label = { Text(c, maxLines = 1, softWrap = false) }, colors = chipColors)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showNew = true }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandGreen)) {
                    Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("New catalog item")
                }
                OutlinedButton(onClick = onAddAdHoc, modifier = Modifier.weight(1f)) { Text("One-off item") }
            }
            Spacer(Modifier.height(4.dp))

            if (shown.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        when {
                            query.isNotBlank() -> "No items match — tap “New catalog item” to add it."
                            view == "★" -> "No frequent items yet — open All and tap a star to add one here."
                            else -> "Nothing in this category."
                        },
                        style = MaterialTheme.typography.bodySmall, color = appColors.textTertiary, textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(Modifier.weight(1f)) {
                    items(shown, key = { it.id }) { item ->
                        val added = item.id in addedIds
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !added) { onAdd(item) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(item.icon ?: "🛒", fontSize = 22.sp, modifier = Modifier.width(36.dp))
                            Column(Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                                    color = if (added) appColors.textTertiary else appColors.textPrimary)
                                Text(
                                    listOfNotNull(item.nameBn, item.recentUnit ?: item.unit, item.recentPrice?.takeIf { it > 0 }?.let { "last ${formatTaka(it)}" })
                                        .joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary,
                                )
                            }
                            IconButton(onClick = { onToggleFrequent(item) }, modifier = Modifier.size(36.dp)) {
                                Icon(if (item.isFrequent) Icons.Default.Star else Icons.Outlined.StarBorder, "Frequent",
                                    tint = if (item.isFrequent) AmberWarn else appColors.textTertiary)
                            }
                            if (added) Icon(Icons.Default.Check, "Added", tint = GreenPositive, modifier = Modifier.padding(horizontal = 8.dp))
                            else Icon(Icons.Default.AddCircleOutline, "Add", tint = BrandGreen, modifier = Modifier.padding(horizontal = 8.dp))
                        }
                        HorizontalDivider(color = appColors.borderLight)
                    }
                }
            }
            Spacer(Modifier.navigationBarsPadding().height(8.dp))
        }
    }

    if (showNew) {
        NewCatalogItemDialog(
            initialName = query.trim(), categories = categories.ifEmpty { listOf("Other") },
            onCreate = onCreate,
            onCreated = { item -> if (item != null) onAdd(item); showNew = false; query = "" },
            onDismiss = { showNew = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewCatalogItemDialog(
    initialName: String,
    categories: List<String>,
    onCreate: (String, String, String, String, (BazarItem?, String?) -> Unit) -> Unit,
    onCreated: (BazarItem?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var nameBn by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("kg") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("New catalog item") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(nameBn, { nameBn = it }, label = { Text("Bangla name (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Category", style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { c ->
                        FilterChip(selected = c == category, onClick = { category = c }, label = { Text(c, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = Color.White))
                    }
                }
                Text("Unit", style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    UNIT_CHOICES.forEach { u ->
                        FilterChip(selected = u == unit, onClick = { unit = u }, label = { Text(u, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = Color.White))
                    }
                }
                error?.let { Text(it, color = RedNegative, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && category.isNotBlank() && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                onClick = {
                    busy = true; error = null
                    onCreate(name, nameBn, category, unit) { item, err ->
                        busy = false
                        if (err != null) error = err else onCreated(item)
                    }
                },
            ) { Text(if (busy) "Creating…" else "Create & add") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

// ── Step 3: Sales ─────────────────────────────────────────────────────────────

@Composable
internal fun SalesStep(state: EntryState, vm: EntryViewModel) {
    val sm = state.summary()
    val digital = state.digitalTotal
    val totalSalesAll = sm.totalSales + digital
    val relayTotal = state.relayPayments.sumOf { it.amount }

    SoupressoCard {
        CardTitle("Opening bhangti")
        NumberTextField(state.openingBhangti, vm::setOpeningBhangti, "Bhangti already in the box from yesterday (৳)")
        if (state.carryFromDate != null && state.carryOpeningBhangti > 0) {
            Hint("Carried forward from ${dateShort(state.carryFromDate)}: ${formatTaka(state.carryOpeningBhangti)}", Modifier.padding(top = 4.dp))
        }
    }

    if (state.accounts.isNotEmpty()) {
        SoupressoCard {
            CardTitle("Sales that went into an account")
            Hint("These are not in the box count.")
            Spacer(Modifier.height(8.dp))
            state.accounts.forEach { acc ->
                NumberTextField(state.accountSalesInput[acc.id] ?: "", { vm.setAccountSale(acc.id, it) }, "${acc.name} (৳)")
                if (acc.kind == "bkash") {
                    Spacer(Modifier.height(6.dp))
                    Text("bKash payments received this day (relay)", style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
                    if (state.relayPayments.isEmpty()) {
                        Hint("No relay payments recorded for this day.")
                    } else {
                        state.relayPayments.forEach { p ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), Arrangement.SpaceBetween) {
                                Text(
                                    "${p.time ?: "time not recorded"} · ${p.sender} (${p.operator})${p.trxId?.let { " · $it" } ?: ""}",
                                    style = MaterialTheme.typography.labelSmall, color = appColors.textSecondary,
                                    modifier = Modifier.weight(1f), maxLines = 2,
                                )
                                Text(formatTaka(p.amount), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        val typed = state.accountSalesInput[acc.id]?.toDoubleOrNull() ?: 0.0
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("Relay total ${formatTaka(relayTotal)}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                            FilledTonalButton(
                                onClick = { vm.setAccountSale(acc.id, fmt2(relayTotal)) },
                                enabled = typed != relayTotal,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) { Text(if (typed == relayTotal) "In use ✓" else "Use this total") }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    SoupressoCard {
        CardTitle("Today's sales")
        CalcRow("Total counted", state.totalCounted)
        CalcRow("− Opening bhangti", -(state.openingBhangti.toDoubleOrNull() ?: 0.0), sub = true)
        if (sm.salesAdjustment != 0.0) {
            CalcRow(
                if (sm.salesAdjustment > 0) "+ Bazar / other cash taken from box" else "− Unspent bazar advance returned to box",
                sm.salesAdjustment, sub = true,
            )
        }
        if (digital > 0) {
            CalcRow("Sales from the box", sm.totalSales)
            state.accounts.filter { (state.accountSalesInput[it.id]?.toDoubleOrNull() ?: 0.0) > 0 }.forEach { a ->
                CalcRow("+ ${a.name}", state.accountSalesInput[a.id]?.toDoubleOrNull() ?: 0.0, sub = true)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        CalcRow("Today's sales", totalSalesAll, isResult = true, isPositive = totalSalesAll >= 0)
        if (sm.salesAdjustment > 0) Hint("Added back because cash left the box (chef / vendor) before you counted — it isn't lower sales.", Modifier.padding(top = 4.dp))
        if (sm.salesAdjustment < 0) Hint("Subtracted because the chef's returned unspent advance is in the count but isn't new sales.", Modifier.padding(top = 4.dp))
    }

    StepNavRow(onBack = { vm.setStep(WizardStep.BAZAR) }, onNext = { vm.setStep(WizardStep.TALLY) })
}

// ── Step 4: Tomorrow's bazar advance ──────────────────────────────────────────

@Composable
internal fun BazarAdvanceStep(state: EntryState, vm: EntryViewModel) {
    SoupressoCard {
        CardTitle("Tomorrow's bazar advance")
        SegToggle(listOf("items" to "Item list", "simple" to "Simple amount"), state.plannedEntryMode, vm::setPlannedEntryMode)
        Spacer(Modifier.height(10.dp))
        if (state.plannedEntryMode == "items") {
            BazarBasket(
                state = state, vm = vm, lines = state.plannedLines, itemsTotal = state.plannedItemsTotal,
                onAdd = vm::addPlannedLine, onRemove = vm::removePlannedLine,
                onQty = vm::updatePlannedLineQty, onTotal = vm::updatePlannedLineTotal,
                onUnit = { k, u -> vm.updatePlannedLine(k, unit = u) },
            )
            Spacer(Modifier.height(10.dp))
            // What the chef is actually handed — starts at the items total, edit it if you give a different amount.
            NumberTextField(
                value = fmt2(state.effectiveNextAdvance), onValueChange = vm::setNextAdvanceTotal,
                label = "Advance actually given to chef (৳)",
            )
            val diff = state.effectiveNextAdvance - state.plannedItemsTotal
            if (state.plannedLines.isNotEmpty() && Math.abs(diff) > 0.004) {
                Hint("${formatTaka(Math.abs(diff))} ${if (diff > 0) "more" else "less"} than the items total", Modifier.padding(top = 4.dp))
            }
        } else {
            NumberTextField(state.nextSimpleAmount, vm::setNextSimpleAmount, "Bazar advance to give chef now (৳)")
        }
    }
    StepNavRow(onBack = { vm.setStep(WizardStep.TALLY) }, onNext = { vm.setStep(WizardStep.BHANGTI) })
}

// ── Step 5: Bhangti kept for tomorrow ─────────────────────────────────────────

@Composable
internal fun BhangtiStep(state: EntryState, vm: EntryViewModel) {
    SoupressoCard {
        CardTitle("Set aside for tomorrow")
        SegToggle(listOf("denom" to "By denomination", "total" to "Enter total"), state.nextBhangtiMode, vm::setNextBhangtiMode)
        Spacer(Modifier.height(10.dp))
        if (state.nextBhangtiMode == "denom") {
            Hint("Same notes as today's box. Tick the notes that stay in the box; lower a quantity if some of that note leaves (e.g. used for bazar).")
            Spacer(Modifier.height(8.dp))
            STANDARD_DENOMINATIONS.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { denom ->
                        val e = state.bhangtiEntry(denom)
                        val inBox = state.denominations[denom] ?: 0
                        DenomCell(
                            denom = denom, qty = e.qty, modifier = Modifier.weight(1f),
                            marked = e.marked,
                            onToggleMarked = { vm.setNextBhangtiDenom(denom, e.copy(marked = !e.marked)) },
                            onQtyChange = { vm.setNextBhangtiDenom(denom, BhangtiDenomEntry(marked = e.marked, qty = it)) },
                            hint = if (state.boxMode == "denom") "in box: $inBox" else null,
                        )
                    }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
                Spacer(Modifier.height(6.dp))
            }
        } else {
            NumberTextField(state.nextBhangti, vm::setNextBhangti, "Bhangti to keep in the box (৳)")
        }
        ResultBar("Keeping for tomorrow", state.effectiveNextBhangti)
    }

    SoupressoCard {
        CardTitle("Box today")
        CalcRow("Total counted", state.totalCounted)
        CalcRow("Keeping for tomorrow", -state.effectiveNextBhangti, sub = true)
    }

    StepNavRow(onBack = { vm.setStep(WizardStep.BAZAR_ADVANCE) }, onNext = { vm.setStep(WizardStep.REVIEW) })
}

// ── Step 6: Review ────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReviewStep(state: EntryState, vm: EntryViewModel, readOnly: Boolean = false) {
    val sm = state.summary()
    val digital = state.digitalTotal
    val totalSalesAll = sm.totalSales + digital
    val advance = state.bazarAdvanceReceived.toDoubleOrNull() ?: 0.0
    val fromHome = state.bhangtiFromHome.toDoubleOrNull() ?: 0.0
    val cashAfter = state.cashInHandOpening?.let { it + sm.cashTakenHome + state.cashTransfersToday - fromHome }

    SoupressoCard {
        CardTitle("Sales")
        CalcRow("Total counted", state.totalCounted)
        CalcRow("Total sales", totalSalesAll, isResult = true, isPositive = totalSalesAll >= 0)
        state.accounts.filter { (state.accountSalesInput[it.id]?.toDoubleOrNull() ?: 0.0) > 0 }.forEach { a ->
            CalcRow("of which into ${a.name}", state.accountSalesInput[a.id]?.toDoubleOrNull() ?: 0.0, sub = true)
        }
    }

    SoupressoCard {
        CardTitle("Today's expense")
        CalcRow("Expense (bazar)", state.effectiveActualCost, isPositive = false)
        CalcRow("Bazar advance received", advance, sub = true)
        if (sm.toReimburse > 0) CalcRow("Reimbursed to chef (from box)", -sm.toReimburse)
        if (sm.bazarVariance < 0) CalcRow("Unspent advance returned to box", -sm.bazarVariance, sub = true, isPositive = true)
        if (sm.otherCashOut > 0) CalcRow("Other cash taken from box", sm.otherCashOut, sub = true)
    }

    SoupressoCard {
        CardTitle("Set aside for tomorrow")
        CalcRow("Tomorrow's bazar", -state.effectiveNextAdvance)
        CalcRow("Tomorrow's bhangti", -state.effectiveNextBhangti)
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        CalcRow("Cash taken home", sm.cashTakenHome, isResult = true, isPositive = sm.cashTakenHome >= 0)
    }
    if (sm.isShort) InsightBanner("⚠️ Box is short. Not enough to cover tomorrow's advance and bhangti.", InsightType.Warning)

    if (state.cashInHandOpening != null && cashAfter != null) {
        SoupressoCard {
            CardTitle("Cash in Hand")
            CalcRow("Cash in Hand (opening)", state.cashInHandOpening)
            if (fromHome > 0) CalcRow("− Fresh bhangti put in box", -fromHome, sub = true, isPositive = false)
            if (state.cashTransfersToday != 0.0) CalcRow("± Transfers", state.cashTransfersToday, sub = true)
            CalcRow("+ Cash taken home", sm.cashTakenHome, sub = true)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            CalcRow("Cash in Hand (after today)", cashAfter, isResult = true, isPositive = cashAfter >= 0)
        }
    }

    if (state.accounts.isNotEmpty()) {
        SoupressoCard {
            CardTitle("Where the money is after today")
            var all = cashAfter ?: 0.0
            if (cashAfter != null) CalcRow("Cash in Hand", cashAfter)
            state.accounts.forEach { a ->
                val add = state.accountSalesInput[a.id]?.toDoubleOrNull() ?: 0.0
                val after = a.opening + add + a.todayTransfersNet + a.todayAdjustments
                all += after
                CalcRow(a.name, after)
                Hint("${formatTaka(a.opening)} + ${formatTaka(add)}" +
                    (if (a.todayTransfersNet + a.todayAdjustments != 0.0) " ± ${formatTaka(a.todayTransfersNet + a.todayAdjustments)} transfers" else ""),
                    Modifier.padding(start = 2.dp, bottom = 4.dp))
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            CalcRow("All together", all, isResult = true)
        }
    }

    SoupressoCard {
        CardTitle("Who's closing today?")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            STAFF_NAMES.forEach { name ->
                FilterChip(
                    selected = name in state.closedBy, onClick = { vm.toggleClosedBy(name) },
                    label = { Text(name, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BrandGreen, selectedLabelColor = Color.White),
                )
            }
        }
    }

    SoupressoCard {
        CardTitle("Notes")
        OutlinedTextField(
            value = state.notes, onValueChange = vm::setNotes, label = { Text("Any notes for today") },
            modifier = Modifier.fillMaxWidth(), minLines = 2,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = BrandGreen),
        )
    }

    if (state.saveError != null) InsightBanner(state.saveError, InsightType.Error)

    if (!readOnly) Button(
        onClick = { vm.save() }, enabled = !state.saving,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White), shape = RoundedCornerShape(12.dp),
    ) {
        if (state.saving) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
        else { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Save", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
    }
    OutlinedButton(onClick = { vm.setStep(WizardStep.BHANGTI) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) { Text("Back") }
}


/** Shown in place of a step whose data (catalog, accounts, bazar lists…) is still arriving, or failed to. */
@Composable
internal fun BackgroundWaitCard(state: EntryState, vm: EntryViewModel) {
    SoupressoCard {
        if (state.backgroundError != null) {
            InsightBanner(state.backgroundError, InsightType.Warning)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { vm.retryBackground() }, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
            ) { Text("Retry") }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), color = BrandGreen, strokeWidth = 2.5.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Loading the rest of this day…", fontWeight = FontWeight.SemiBold)
                    Hint("Catalog, accounts and bazar lists. You can keep counting the box meanwhile.")
                }
            }
        }
    }
}
