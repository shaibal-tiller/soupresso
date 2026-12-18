package com.soupresso.cashregister.ui.entry

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.soupresso.cashregister.data.model.MenuItem
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*

// Optional step: the day's sales tally from the paper slip, one card per sales item, plus managing the items.

private val TYPE_OPTIONS = listOf(
    "production" to "Made + Returned",
    "bowl_single" to "Sold count",
    "bowl_double" to "Bowls + doubles",
)
private val TYPE_HELP = mapOf(
    "production" to "Batch item: pieces made, and any pieces returned unsold. Sold = made − returned.",
    "bowl_single" to "One number: how many were sold (tally marks on the slip).",
    "bowl_double" to "Bowls sold, and how many of them held two portions (parcel soup). Sold = bowls + doubles.",
)
private fun typeLabel(mode: String) = TYPE_OPTIONS.firstOrNull { it.first == mode }?.second ?: mode

@Composable
internal fun TallyStep(state: EntryState, vm: EntryViewModel, readOnly: Boolean) {
    var showManage by remember { mutableStateOf(false) }

    SoupressoCard {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                CardTitle("Sales tally — paper slip")
                Hint("Optional. Enter what the slip shows for each item, or skip this step.")
            }
            if (!readOnly) OutlinedButton(
                onClick = { vm.loadMenu(); showManage = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = BrandGreen),
            ) {
                Icon(Icons.Default.Tune, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Items", style = MaterialTheme.typography.labelMedium)
            }
        }
    }

    if (state.tallyLoading && state.tallyRows.isEmpty()) {
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = BrandGreen) }
    }
    if (state.tallyError != null) {
        InsightBanner(state.tallyError, InsightType.Warning)
        OutlinedButton(onClick = { vm.retryTally() }, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
    }
    if (!state.tallyLoading && state.tallyError == null && state.tallyRows.isEmpty()) {
        Hint("No sales items are switched on. Use “Items” to add or switch one on.")
    }

    state.tallyRows.forEach { r -> TallyCard(r, vm) }

    if (state.tallyRows.isNotEmpty()) TallySummary(state)

    StepNavRow(onBack = { vm.setStep(WizardStep.SALES) }, onNext = { vm.setStep(WizardStep.BAZAR_ADVANCE) })

    if (showManage) ManageItemsSheet(state, vm, onDismiss = { showManage = false })
}

@Composable
private fun TallyCard(r: TallyRow, vm: EntryViewModel) {
    val sold = r.soldQty()
    SoupressoCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tallyEmoji(r.name), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(r.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("${formatTaka(r.price)} each", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
            }
            if (sold > 0) Column(horizontalAlignment = Alignment.End) {
                Text("$sold sold", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = BrandGreen)
                Text(formatTaka(sold * r.price), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = appColors.textSecondary)
            }
        }
        Spacer(Modifier.height(8.dp))
        when (r.mode) {
            "production" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberTextField(r.made, { vm.setTally(r.id, made = it) }, "Made", Modifier.weight(1f), isDecimal = false)
                    NumberTextField(r.returned, { vm.setTally(r.id, returned = it) }, "Returned", Modifier.weight(1f), isDecimal = false)
                }
                if (r.carried > 0) Hint("+ ${r.carried} carried over from yesterday's leftovers (counted as made).", Modifier.padding(top = 4.dp))
            }
            "bowl_double" -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberTextField(r.totalBowls, { vm.setTally(r.id, totalBowls = it) }, "Total bowls", Modifier.weight(1f), isDecimal = false)
                    NumberTextField(r.doubles, { vm.setTally(r.id, doubles = it) }, "Of which double", Modifier.weight(1f), isDecimal = false)
                }
                Hint("A double bowl holds two portions, so it counts twice.", Modifier.padding(top = 4.dp))
            }
            else -> NumberTextField(r.sold, { vm.setTally(r.id, sold = it) }, "Sold", Modifier.fillMaxWidth(), isDecimal = false)
        }
        r.error()?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = RedNegative, modifier = Modifier.padding(top = 4.dp)) }
    }
}

@Composable
private fun TallySummary(state: EntryState) {
    val expected = state.tallyExpected
    val actual = state.todaysSalesAll
    val variance = expected - actual
    val status = tallyStatus(variance)
    val color = when (status) { "good" -> GreenPositive; "warning" -> AmberWarn; else -> RedNegative }
    SoupressoCard {
        CardTitle("Slip vs counted sales")
        CalcRow("Slip total (items × price)", expected)
        CalcRow("Counted sales today", actual)
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        if (!state.tallyHasData) {
            Hint("Enter some items to compare the slip with the counted sales.")
        } else {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    when (status) { "good" -> "✓ Matches"; "warning" -> "Slightly off"; else -> "Doesn't match" },
                    fontWeight = FontWeight.Bold, color = color,
                )
                Text("${if (variance > 0) "+" else ""}${formatTaka(variance)}", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = color)
            }
            if (status != "good") Hint(
                if (variance > 0) "The slip adds up to more than the counted sales — a sale may be missing from the box, or an item was over-counted."
                else "The slip adds up to less than the counted sales — a sale may be missing from the slip.",
                Modifier.padding(top = 4.dp),
            )
            Hint("Informational only — it never stops you saving.", Modifier.padding(top = 2.dp))
        }
    }
}

// ── Manage items ─────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManageItemsSheet(state: EntryState, vm: EntryViewModel, onDismiss: () -> Unit) {
    var editing by remember { mutableStateOf<MenuItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Sales items", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Button(
                    onClick = { adding = true },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Add item") }
            }
            Hint(
                "The order here is the order on the step. Switch an item off to hide it — its history stays. " +
                    "Delete only works for an item that was never used.",
                Modifier.padding(vertical = 6.dp),
            )
            if (state.menuBusy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = BrandGreen)
            state.menuError?.let { InsightBanner(it, InsightType.Error); Spacer(Modifier.height(6.dp)) }

            state.menuItems.forEachIndexed { i, m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        IconButton(onClick = { vm.moveMenuItem(m, up = true) }, enabled = i > 0 && !state.menuBusy, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.KeyboardArrowUp, "Move up")
                        }
                        IconButton(onClick = { vm.moveMenuItem(m, up = false) }, enabled = i < state.menuItems.lastIndex && !state.menuBusy, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.KeyboardArrowDown, "Move down")
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${tallyEmoji(m.name)} ${m.name}", fontWeight = FontWeight.SemiBold, color = if (m.active) appColors.textPrimary else appColors.textTertiary)
                        Text("${typeLabel(m.trackingMode)} · ${formatTaka(m.price)}", style = MaterialTheme.typography.labelSmall, color = appColors.textTertiary)
                    }
                    IconButton(onClick = { editing = m }) { Icon(Icons.Default.Edit, "Edit", tint = appColors.textSecondary) }
                    Switch(checked = m.active, onCheckedChange = { vm.setMenuActive(m, it) }, enabled = !state.menuBusy)
                }
                HorizontalDivider()
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (adding) ItemDialog(null, onDismiss = { adding = false }, onSave = { n, p, mode -> vm.addMenuItem(n, p, mode); adding = false }, onDelete = null)
    editing?.let { m ->
        ItemDialog(m, onDismiss = { editing = null },
            onSave = { n, p, mode -> vm.editMenuItem(m, n, p, mode); editing = null },
            onDelete = { vm.deleteMenuItem(m); editing = null })
    }
}

@Composable
private fun ItemDialog(item: MenuItem?, onDismiss: () -> Unit, onSave: (String, Double, String) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember { mutableStateOf(item?.name ?: "") }
    var price by remember { mutableStateOf(item?.price?.let { fmt2(it) } ?: "") }
    var mode by remember { mutableStateOf(item?.trackingMode ?: "production") }
    var confirmDelete by remember { mutableStateOf(false) }
    val priceNum = price.toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item == null) "Add item" else "Edit item") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                NumberTextField(price, { price = it }, "Price (৳)", Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Text("How is it counted?", style = MaterialTheme.typography.labelMedium, color = appColors.textSecondary)
                Spacer(Modifier.height(4.dp))
                SegToggle(TYPE_OPTIONS, mode) { mode = it }
                Hint(TYPE_HELP[mode] ?: "", Modifier.padding(top = 4.dp))
                if (item != null && onDelete != null) {
                    Spacer(Modifier.height(10.dp))
                    if (confirmDelete) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Delete this item?", Modifier.weight(1f), color = RedNegative)
                            TextButton(onClick = { confirmDelete = false }) { Text("No") }
                            TextButton(onClick = onDelete) { Text("Delete", color = RedNegative) }
                        }
                    } else {
                        TextButton(onClick = { confirmDelete = true }) { Text("Delete item", color = RedNegative) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name.trim(), priceNum ?: 0.0, mode) }, enabled = name.isNotBlank() && priceNum != null) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
