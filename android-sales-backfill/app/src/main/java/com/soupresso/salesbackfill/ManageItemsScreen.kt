package com.soupresso.salesbackfill

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val fromFmt = DateTimeFormatter.ofPattern("d MMM yyyy")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageItemsScreen(vm: BackfillViewModel, onBack: () -> Unit) {
    val items = ItemCatalog.all
    var editing by remember { mutableStateOf<SalesItem?>(null) }
    var isNew by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back") } },
                title = { Text("Manage items", fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BrandGreen, titleContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    isNew = true
                    editing = SalesItem(
                        key = vm.newItemKey(), label = "", emoji = "🍽️", kind = EntryKind.SOLD,
                        menuItemName = "", trackingMode = "production", color = vm.nextCardColor(),
                    )
                },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add item") },
                containerColor = BrandGreen, contentColor = Color.White,
            )
        }
    ) { pad ->
        LazyColumn(
            Modifier
                .padding(pad)
                .fillMaxSize(),
            contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    "Cards appear on each date in this order. Hidden items disappear from the grid but keep any " +
                        "numbers already entered (and still export them). Built-in items can be renamed, " +
                        "reordered or hidden, not deleted. Every item has a launch date: its card only shows from that day.",
                    fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            itemsIndexed(items, key = { _, it -> it.key }) { i, item ->
                ItemRow(
                    item = item,
                    canUp = i > 0,
                    canDown = i < items.lastIndex,
                    onUp = { vm.moveItem(item.key, -1) },
                    onDown = { vm.moveItem(item.key, +1) },
                    onToggle = { vm.setItemActive(item.key, it) },
                    onEdit = { isNew = false; editing = item },
                )
            }
        }
    }

    editing?.let { item ->
        ItemEditDialog(
            item = item,
            isNew = isNew,
            entryDays = if (isNew) 0 else vm.entryDayCount(item.key),
            daysBefore = { d -> if (isNew) 0 else vm.entryDaysBefore(item.key, d) },
            onSave = { vm.saveItem(it); editing = null },
            onDelete = { vm.deleteItem(item.key); editing = null },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun ItemRow(
    item: SalesItem,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
) {
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Row(Modifier.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(item.color)
                    .alpha(if (item.active) 1f else 0.4f),
                contentAlignment = Alignment.Center
            ) { Text(item.emoji, fontSize = 24.sp) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).alpha(if (item.active) 1f else 0.5f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(6.dp))
                    when {
                        !item.active -> Tag("HIDDEN", Color(0xFF8A8F98))
                        item.isDefault -> Tag("DEFAULT", BrandGreen)
                        else -> Tag("NEW", BrandGold)
                    }
                }
                Text(item.typeLabel, fontSize = 12.sp, color = Color(0xFF555555))
                Text(
                    "→ " + (if (item.kind == EntryKind.SOUP) "$SOUP_DOKAN_NAME + $SOUP_PARCEL_NAME" else item.menuItemName) +
                        " · launched ${item.launchDate.format(fromFmt)}",
                    fontSize = 11.sp, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Column {
                IconButton(onClick = onUp, enabled = canUp, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.KeyboardArrowUp, "Move up")
                }
                IconButton(onClick = onDown, enabled = canDown, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.KeyboardArrowDown, "Move down")
                }
            }
            Switch(checked = item.active, onCheckedChange = onToggle)
        }
    }
}

@Composable
private fun Tag(text: String, color: Color) {
    Text(
        text, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color)
            .padding(horizontal = 5.dp, vertical = 1.dp)
    )
}

@Composable
private fun ItemEditDialog(
    item: SalesItem,
    isNew: Boolean,
    entryDays: Int,
    daysBefore: (LocalDate) -> Int,
    onSave: (SalesItem) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var label by remember { mutableStateOf(item.label) }
    var emoji by remember { mutableStateOf(item.emoji) }
    var type by remember { mutableStateOf(ItemType.of(item.kind, item.trackingMode)) }
    var menuName by remember { mutableStateOf(item.menuItemName) }
    // New items must pick a launch date; existing ones start from theirs.
    var from by remember { mutableStateOf(if (isNew) null else item.launchDate) }
    var suggestOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val isSoup = item.kind == EntryKind.SOUP
    // Changing the entry type would orphan numbers already typed in the old fields.
    val typeLocked = item.isDefault || entryDays > 0
    val canSave = label.isNotBlank() && emoji.isNotBlank() && from != null &&
        (isSoup || (menuName.isNotBlank() && type != null))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Add item" else "Edit item") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = emoji, onValueChange = { emoji = it.take(4) }, label = { Text("Icon") },
                        singleLine = true, modifier = Modifier.width(76.dp),
                        textStyle = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = label, onValueChange = { label = it }, label = { Text("Name on card") },
                        singleLine = true, modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))

                Text("Entry type", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                if (isSoup) {
                    Text("Soup (dokan + parcel) — built-in, fixed", fontSize = 13.sp, color = Color.Gray)
                } else {
                    ItemType.values().forEach { t ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(selected = type == t, enabled = !typeLocked, onClick = { type = t })
                                .alpha(if (typeLocked && type != t) 0.4f else 1f)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = type == t, onClick = null, enabled = !typeLocked)
                            Spacer(Modifier.width(6.dp))
                            Column {
                                Text(t.label, fontSize = 14.sp)
                                Text(t.help, fontSize = 11.sp, color = Color.Gray, lineHeight = 13.sp)
                            }
                        }
                    }
                    if (typeLocked) {
                        Text(
                            if (item.isDefault) "Built-in item — type can't change."
                            else "Has numbers on $entryDays day(s) — type can't change.",
                            fontSize = 11.sp, color = ColNoData
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                if (isSoup) {
                    Text("Exports to", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("$SOUP_DOKAN_NAME\n$SOUP_PARCEL_NAME", fontSize = 12.sp, color = Color.Gray)
                } else {
                    Box {
                        OutlinedTextField(
                            value = menuName, onValueChange = { menuName = it },
                            label = { Text("Production menu item name") },
                            supportingText = { Text("Must match menu_items.name for the import") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                IconButton(onClick = { suggestOpen = true }) { Icon(Icons.Filled.ArrowDropDown, "Pick") }
                            }
                        )
                        DropdownMenu(expanded = suggestOpen, onDismissRequest = { suggestOpen = false }) {
                            KNOWN_MENU_NAMES.forEach { n ->
                                DropdownMenuItem(text = { Text(n) }, onClick = {
                                    menuName = n
                                    if (label.isBlank()) label = n
                                    suggestOpen = false
                                })
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))

                Text("Launch date *", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        from?.format(fromFmt) ?: "Not set — required",
                        Modifier.weight(1f), fontSize = 15.sp,
                        color = if (from == null) ColNoData else Color.Unspecified,
                        fontWeight = if (from == null) FontWeight.Normal else FontWeight.SemiBold,
                    )
                    TextButton(onClick = {
                        val start = from ?: LocalDate.now()
                        DatePickerDialog(context, { _, y, m, d -> from = LocalDate.of(y, m + 1, d) },
                            start.year, start.monthValue - 1, start.dayOfMonth
                        ).apply {
                            datePicker.minDate = EARLIEST_LAUNCH_DATE.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                            datePicker.maxDate = System.currentTimeMillis()
                        }.show()
                    }) { Text(if (from == null) "Pick date" else "Change") }
                }
                Text(
                    "The day it started selling. Its card shows from this date on; earlier dates don't count it as missing.",
                    fontSize = 11.sp, color = Color.Gray, lineHeight = 13.sp
                )
                val hiddenDays = from?.let(daysBefore) ?: 0
                if (hiddenDays > 0) {
                    Text(
                        "⚠ $hiddenDays day(s) before this date already have numbers for this item. They'll be hidden " +
                            "and left out of the export (not deleted — set an earlier date to bring them back).",
                        fontSize = 12.sp, color = ColNoData, lineHeight = 14.sp
                    )
                }

                if (!isNew && !item.isDefault) {
                    Spacer(Modifier.height(14.dp))
                    if (entryDays > 0) {
                        Text(
                            "Can't delete: numbers entered on $entryDays day(s). Hide it instead (switch on the list).",
                            fontSize = 12.sp, color = Color.Gray
                        )
                    } else if (confirmDelete) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Delete this item?", Modifier.weight(1f), color = ColNoData)
                            TextButton(onClick = { confirmDelete = false }) { Text("No") }
                            TextButton(onClick = onDelete) { Text("Delete", color = ColNoData) }
                        }
                    } else {
                        TextButton(onClick = { confirmDelete = true }) { Text("Delete item", color = ColNoData) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = canSave, onClick = {
                val t = type
                onSave(
                    item.copy(
                        label = label.trim(), emoji = emoji.trim(), launchDate = from ?: item.launchDate,
                        menuItemName = if (isSoup) item.menuItemName else menuName.trim(),
                        kind = if (isSoup || t == null) item.kind else t.kind,
                        trackingMode = if (isSoup || t == null) item.trackingMode else t.trackingMode,
                    )
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
