package com.soupresso.salesbackfill

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.platform.LocalConfiguration
import java.time.temporal.ChronoUnit
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val titleFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")
private val shortFmt = DateTimeFormatter.ofPattern("EEE, d MMM")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DayScreen(vm: BackfillViewModel, date: LocalDate, onBack: () -> Unit, onChangeDate: (LocalDate) -> Unit) {
    val data by vm.data.collectAsState()
    val status = data.statuses[date]
    val dayEntries = data.entries[date] ?: emptyMap()
    val complete = vm.completeCount(date, data)
    val prevDate = date.minusDays(1).takeIf { !it.isBefore(MIN_DATE) }
    val nextDate = date.plusDays(1).takeIf { !it.isAfter(vm.today) }

    var entryIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var askNextDate by rememberSaveable { mutableStateOf(false) }
    var confirmMark by remember { mutableStateOf<Pair<LocalDate, DayStatus>?>(null) }
    var photoTarget by remember { mutableStateOf<String?>(null) }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val key = photoTarget
        if (uri != null && key != null) vm.setPhoto(key, uri)
        photoTarget = null
    }

    fun firstIncompleteIndex(): Int =
        itemsFor(date).indexOfFirst { dayEntries[it.key]?.isComplete(it) != true }.let { if (it < 0) 0 else it }

    fun markPage(d: LocalDate, entries: Map<String, ItemEntry>, s: DayStatus) {
        if (entries.isNotEmpty()) confirmMark = d to s else vm.setStatus(d, s)
    }

    val pageCount = (ChronoUnit.DAYS.between(MIN_DATE, vm.today).toInt() + 1).coerceAtLeast(1)
    fun pageOf(d: LocalDate) = ChronoUnit.DAYS.between(MIN_DATE, d).toInt().coerceIn(0, pageCount - 1)
    val pager = rememberPagerState(initialPage = pageOf(date), pageCount = { pageCount })
    val latestOnChange by rememberUpdatedState(onChangeDate)
    // arrows / "next date" -> smooth scroll the pager
    LaunchedEffect(date) {
        if (pager.currentPage != pageOf(date)) pager.animateScrollToPage(pageOf(date))
    }
    // swipe -> becomes the current date (numbers are already saved per keystroke)
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { latestOnChange(MIN_DATE.plusDays(it.toLong())) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, "Back") } },
                title = {
                    Column {
                        Text(date.format(titleFmt), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        Text(
                            status?.label ?: "$complete of ${itemsFor(date).size} items entered",
                            fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                },
                actions = {
                    IconButton(enabled = prevDate != null, onClick = { prevDate?.let(onChangeDate) }) {
                        Icon(Icons.Filled.KeyboardArrowLeft, "Previous day")
                    }
                    IconButton(enabled = nextDate != null, onClick = { nextDate?.let(onChangeDate) }) {
                        Icon(Icons.Filled.KeyboardArrowRight, "Next day")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BrandGreen, titleContentColor = Color.White,
                    navigationIconContentColor = Color.White, actionIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .padding(pad)
                .fillMaxSize(),
            beyondBoundsPageCount = 1,
            verticalAlignment = Alignment.Top,
        ) { page ->
            val pageDate = MIN_DATE.plusDays(page.toLong())
            val pageStatus = data.statuses[pageDate]
            val pageEntries = data.entries[pageDate] ?: emptyMap()
            val pageComplete = vm.completeCount(pageDate, data)
            val pageNext = pageDate.plusDays(1).takeIf { !it.isAfter(vm.today) }
            fun pageFirstIncomplete(): Int =
                itemsFor(pageDate).indexOfFirst { pageEntries[it.key]?.isComplete(it) != true }.let { if (it < 0) 0 else it }

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                if (pageStatus != null) {
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (pageStatus == DayStatus.OFF_DAY) ColOff.copy(alpha = 0.25f) else ColNoData.copy(alpha = 0.15f)
                        )
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (pageStatus == DayStatus.OFF_DAY) "Marked as day off" else "Marked as no data available",
                                Modifier.weight(1f), fontWeight = FontWeight.SemiBold
                            )
                            TextButton(onClick = { vm.setStatus(pageDate, null) }) { Text("Unmark") }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                val enabled = pageStatus == null
                itemsFor(pageDate).chunked(3).forEachIndexed { row, items ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items.forEachIndexed { col, item ->
                            val idx = row * 3 + col
                            ItemCard(
                                item = item,
                                entry = pageEntries[item.key],
                                vm = vm,
                                photoVersion = data.photoVersion,
                                enabled = enabled,
                                modifier = Modifier.weight(1f),
                                onClick = { latestOnChange(pageDate); entryIndex = idx; askNextDate = false },
                                onLongClick = {
                                    photoTarget = item.key
                                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            )
                        }
                        repeat(3 - items.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                Text(
                    "Swipe left/right to change date · long-press a card to set its photo",
                    style = MaterialTheme.typography.labelSmall, color = Color.Gray,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(12.dp))
                if (enabled) {
                    Button(
                        onClick = { latestOnChange(pageDate); entryIndex = pageFirstIncomplete(); askNextDate = false },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Text(
                            when {
                                pageComplete == itemsFor(pageDate).size -> "Review entries"
                                pageEntries.isEmpty() -> "Start entry"
                                else -> "Continue entry"
                            },
                            fontSize = 16.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { markPage(pageDate, pageEntries, DayStatus.OFF_DAY) }, modifier = Modifier.weight(1f)) {
                            Text("Mark day off")
                        }
                        OutlinedButton(
                            onClick = { markPage(pageDate, pageEntries, DayStatus.NO_DATA) }, modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ColNoData)
                        ) { Text("No data available") }
                    }
                }
                if (pageNext != null) {
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { latestOnChange(pageNext) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Next date: ${pageNext.format(shortFmt)} →")
                    }
                }
            }
        }
    }

    confirmMark?.let { (d, s) ->
        AlertDialog(
            onDismissRequest = { confirmMark = null },
            title = { Text("Mark ${d.format(shortFmt)} as ${s.label.lowercase()}?") },
            text = { Text("This date already has numbers for ${data.entries[d]?.size ?: 0} item(s). They will be deleted.") },
            confirmButton = {
                TextButton(onClick = { vm.setStatus(d, s); confirmMark = null }) { Text("Delete & mark") }
            },
            dismissButton = { TextButton(onClick = { confirmMark = null }) { Text("Cancel") } }
        )
    }

    val idx = entryIndex
    if (idx != null && status == null) {
        EntryDialog(
            vm = vm,
            date = date,
            index = idx,
            dayEntries = dayEntries,
            askNextDate = askNextDate,
            nextDate = nextDate,
            onSelect = { entryIndex = it; askNextDate = false },
            onReachedEnd = { askNextDate = true },
            onCycle = { entryIndex = firstIncompleteIndex(); askNextDate = false },
            onGoNextDate = {
                val n = nextDate ?: return@EntryDialog
                askNextDate = false
                entryIndex = if (data.statuses[n] == null) 0 else null
                onChangeDate(n)
            },
            onClose = { entryIndex = null; askNextDate = false },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemCard(
    item: SalesItem,
    entry: ItemEntry?,
    vm: BackfillViewModel,
    photoVersion: Int,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val photo = remember(item.key, photoVersion) { vm.loadPhoto(item.key)?.asImageBitmap() }
    val done = entry?.isComplete(item) == true
    val partial = entry != null && !done
    val stateColor = when {
        done -> ColComplete
        partial -> ColPartial
        else -> Color(0xFFBDB7AB)
    }
    Card(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp),
        border = if (entry != null) BorderStroke(2.dp, stateColor) else BorderStroke(1.dp, Color(0xFFE2DCCF)),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.15f)
                .background(item.color),
            contentAlignment = Alignment.Center
        ) {
            if (photo != null) {
                Image(photo, item.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Text(item.emoji, fontSize = 38.sp)
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (entry == null) Color.White.copy(alpha = 0.85f) else stateColor)
                    .then(if (entry == null) Modifier.border(1.5.dp, stateColor, CircleShape) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                if (entry != null) {
                    Text(if (done) "✓" else "!", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(
                item.label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                summary(item, entry), fontSize = 11.sp, maxLines = 2,
                color = if (entry == null) Color.Gray else Color(0xFF333333), lineHeight = 13.sp
            )
        }
        Text(
            when {
                done -> "ENTERED"
                partial -> "INCOMPLETE"
                else -> "NOT ENTERED"
            },
            color = if (entry == null) Color(0xFF8A847A) else Color.White,
            fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(if (entry == null) Color(0xFFF1ECE2) else stateColor)
                .padding(vertical = 3.dp)
        )
    }
}

private fun summary(item: SalesItem, e: ItemEntry?): String {
    if (e == null) return "—\n "
    fun v(x: Int?) = x?.toString() ?: "?"
    return when (item.kind) {
        EntryKind.MADE_RETURNED -> "${v(e.quantity)} made · ${v(e.leftoverQty)} ret\nSold ${v(e.sold(item))}"
        EntryKind.SOLD -> "Sold ${v(e.quantity)}\n "
        EntryKind.SOUP -> "Dokan ${v(e.singleCount)}\nParcel ${v(e.totalBowls)}+${v(e.doubleCount)} dbl"
        EntryKind.BOWLS_DOUBLE -> "${v(e.totalBowls)} bowls · ${v(e.doubleCount)} dbl\nTotal ${v(e.sold(item))}"
    }
}

@Composable
private fun EntryDialog(
    vm: BackfillViewModel,
    date: LocalDate,
    index: Int,
    dayEntries: Map<String, ItemEntry>,
    askNextDate: Boolean,
    nextDate: LocalDate?,
    onSelect: (Int) -> Unit,
    onReachedEnd: () -> Unit,
    onCycle: () -> Unit,
    onGoNextDate: () -> Unit,
    onClose: () -> Unit,
) {
    val dayItems = itemsFor(date)
    if (index !in dayItems.indices) return
    val item = dayItems[index]
    val entry = dayEntries[item.key] ?: ItemEntry()
    val error = entry.validationError(item)
    val isLast = index == itemsFor(date).lastIndex

    fun advance() {
        val current = vm.entry(date, item.key)
        if (current.validationError(item) != null) return
        val filled = current.withBlankSecondaryAsZero(item)
        if (filled != current) vm.setEntry(date, item.key, filled)
        if (isLast) onReachedEnd() else onSelect(index + 1)
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 24.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            // Same size for every item: 70% of the screen (shrinks only if the keyboard leaves less room).
            val modalHeight = (LocalConfiguration.current.screenHeightDp * 0.7f).dp
            Card(
                Modifier
                    .fillMaxWidth()
                    .height(modalHeight),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(18.dp)
                ) {
                    // progress dots — tap to jump to an item
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        itemsFor(date).forEachIndexed { i, it ->
                            val done = dayEntries[it.key]?.isComplete(it) == true
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(if (i == index && !askNextDate) 8.dp else 6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        when {
                                            i == index && !askNextDate -> BrandGold
                                            done -> ColComplete
                                            else -> Color(0xFFE5E0D6)
                                        }
                                    )
                                    .clickable { onSelect(i) }
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    if (askNextDate) {
                        NextDatePrompt(date, dayEntries, nextDate, onCycle, onGoNextDate, onClose)
                    } else {
                        ItemForm(
                            vm, date, item, index, entry, error, isLast,
                            onAdvance = ::advance,
                            onPrev = { if (index > 0) onSelect(index - 1) },
                            onClose = onClose,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ItemForm(
    vm: BackfillViewModel,
    date: LocalDate,
    item: SalesItem,
    index: Int,
    entry: ItemEntry,
    error: String?,
    isLast: Boolean,
    onAdvance: () -> Unit,
    onPrev: () -> Unit,
    onClose: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    // One requester per field slot (max 3). The slots stay composed while moving between
    // items, so focus — and the keyboard — never drops; we only hand focus to slot 0.
    val requesters = remember { List(3) { FocusRequester() } }
    fun advanceKeepingKeyboard() {
        if (error != null) return
        if (!isLast) requesters[0].requestFocus()
        onAdvance()
    }
    fun prevKeepingKeyboard() {
        requesters[0].requestFocus()
        onPrev()
    }
    LaunchedEffect(Unit) {
        delay(120)
        requesters[0].requestFocus()
        keyboard?.show()
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(item.emoji, fontSize = 36.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.label, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(
                "Item ${index + 1} of ${itemsFor(date).size} · ${date.format(shortFmt)}",
                fontSize = 12.sp, color = Color.Gray
            )
        }
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") }
    }
    Spacer(Modifier.height(12.dp))

    // fields + result scroll inside the fixed-height modal; buttons stay pinned at the bottom
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
    item.fields.forEachIndexed { i, field ->
        val initial = entry[field.key]?.toString() ?: ""
        // Text starts fully selected so typing replaces an existing number.
        var tfv by remember(date, item.key) { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
        OutlinedTextField(
            value = tfv,
            onValueChange = { nv ->
                val digits = nv.text.mapNotNull { c -> Character.digit(c, 10).takeIf { it >= 0 } }
                    .joinToString("").take(5)
                val text = digits.toIntOrNull()?.toString() ?: ""
                tfv = if (text == nv.text) nv else TextFieldValue(text, TextRange(text.length))
                vm.setField(date, item.key, field.key, text.toIntOrNull())
            },
            label = { Text(field.label) },
            singleLine = true,
            textStyle = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = {
                if (i < item.fields.lastIndex) requesters[i + 1].requestFocus() else advanceKeepingKeyboard()
            }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(requesters[i])
        )
        Spacer(Modifier.height(10.dp))
    }

    val sold = entry.sold(item)
    val resultText = when (item.kind) {
        EntryKind.MADE_RETURNED -> sold?.let { "Sold = ${entry.quantity} − ${entry.leftoverQty ?: 0} = $it" }
        EntryKind.BOWLS_DOUBLE -> sold?.let { "Total = ${entry.totalBowls} + ${entry.doubleCount ?: 0} double = $it" }
        EntryKind.SOUP -> sold?.let {
            "Parcel = ${entry.totalBowls ?: 0} + ${entry.doubleCount ?: 0} double = ${entry.parcelSold() ?: 0}\n" +
                "Soup total = ${entry.singleCount ?: 0} dokan + ${entry.parcelSold() ?: 0} parcel = $it"
        }
        else -> null
    }
    if (error != null) {
        Text(error, color = ColNoData, fontWeight = FontWeight.SemiBold)
    } else if (resultText != null) {
        Text(resultText, color = ColComplete, fontWeight = FontWeight.SemiBold)
    }
    }
    Spacer(Modifier.height(10.dp))

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = ::prevKeepingKeyboard, enabled = index > 0, modifier = Modifier.weight(1f).height(50.dp)) {
            Text("◀ Prev")
        }
        Button(onClick = ::advanceKeepingKeyboard, enabled = error == null, modifier = Modifier.weight(1.4f).height(50.dp)) {
            Text(if (isLast) "Finish day ✓" else "Next ▶", fontSize = 16.sp)
        }
    }
    Text(
        "Saved on this phone as you type",
        fontSize = 11.sp, color = Color.Gray, textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    )
}

@Composable
private fun ColumnScope.NextDatePrompt(
    date: LocalDate,
    dayEntries: Map<String, ItemEntry>,
    nextDate: LocalDate?,
    onCycle: () -> Unit,
    onGoNextDate: () -> Unit,
    onClose: () -> Unit,
) {
    val complete = itemsFor(date).count { dayEntries[it.key]?.isComplete(it) == true }
    val missing = itemsFor(date).size - complete
    Text(
        if (missing == 0) "${date.format(shortFmt)} is done ✓" else "${date.format(shortFmt)}: $missing item(s) still empty",
        fontWeight = FontWeight.Bold, fontSize = 20.sp,
        color = if (missing == 0) ColComplete else Color(0xFF6B4A00)
    )
    Spacer(Modifier.height(6.dp))
    Text(
        if (nextDate != null) "Go to the next date, ${nextDate.format(shortFmt)}, and start from the first item?"
        else "This is the last date you can enter (today).",
        color = Color(0xFF444444)
    )
    Spacer(Modifier.weight(1f))
    if (nextDate != null) {
        Button(onClick = onGoNextDate, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Next date: ${nextDate.format(shortFmt)} →", fontSize = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
    }
    OutlinedButton(onClick = onCycle, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        Text(if (missing == 0) "Back to first item" else "Go to first empty item")
    }
    TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Close") }
}
