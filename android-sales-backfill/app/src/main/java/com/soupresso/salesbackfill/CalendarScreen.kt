package com.soupresso.salesbackfill

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy")
private val shortFmt = DateTimeFormatter.ofPattern("EEE, d MMM")

val ColComplete = Color(0xFF2E7D4F)
val ColPartial = Color(0xFFE0A526)
val ColOff = Color(0xFF8A8F98)
val ColNoData = Color(0xFFC0503A)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CalendarScreen(vm: BackfillViewModel, onOpenDate: (LocalDate) -> Unit, onManageItems: () -> Unit) {
    val data by vm.data.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val firstMonth = YearMonth.from(MIN_DATE)
    val lastMonth = YearMonth.from(vm.today).let { if (it.isBefore(firstMonth)) firstMonth else it }
    val monthCount = ChronoUnit.MONTHS.between(firstMonth, lastMonth).toInt() + 1
    val resume = vm.firstUnfinishedDate(data)
    val startPage = resume?.let { ChronoUnit.MONTHS.between(firstMonth, YearMonth.from(it)).toInt() } ?: (monthCount - 1)
    val pager = rememberPagerState(initialPage = startPage.coerceIn(0, monthCount - 1), pageCount = { monthCount })

    var menuOpen by remember { mutableStateOf(false) }
    val saveJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_JSON)) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(vm.exportData().toJson().toByteArray()) }
        toast(context, "JSON saved")
    }
    val saveXlsx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_XLSX)) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(vm.exportData().toXlsx()) }
        toast(context, "Excel saved")
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tally Backfill", fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BrandGreen, titleContentColor = Color.White, actionIconContentColor = Color.White
                ),
                actions = {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "Export") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Manage items") }, onClick = {
                            menuOpen = false; onManageItems()
                        })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Save as JSON…") }, onClick = {
                            menuOpen = false; saveJson.launch(exportFileName("json"))
                        })
                        DropdownMenuItem(text = { Text("Save as Excel…") }, onClick = {
                            menuOpen = false; saveXlsx.launch(exportFileName("xlsx"))
                        })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Share JSON") }, onClick = {
                            menuOpen = false
                            shareExport(context, vm.exportData().toJson().toByteArray(), "json", MIME_JSON)
                        })
                        DropdownMenuItem(text = { Text("Share Excel") }, onClick = {
                            menuOpen = false
                            shareExport(context, vm.exportData().toXlsx(), "xlsx", MIME_XLSX)
                        })
                    }
                }
            )
        }
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            val month = firstMonth.plusMonths(pager.currentPage.toLong())
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = pager.currentPage > 0,
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }
                ) { Icon(Icons.Filled.KeyboardArrowLeft, "Previous month") }
                Text(
                    month.format(monthFmt), Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    enabled = pager.currentPage < monthCount - 1,
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }
                ) { Icon(Icons.Filled.KeyboardArrowRight, "Next month") }
            }

            HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth()) { page ->
                MonthGrid(vm, data, firstMonth.plusMonths(page.toLong()), onOpenDate)
            }

            Legend()
            MonthStats(vm, data, month)

            if (resume != null) {
                Button(
                    onClick = { onOpenDate(resume) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .height(52.dp)
                ) { Text("Continue from ${resume.format(shortFmt)}", fontSize = 16.sp) }
            } else if (data.loaded) {
                Text(
                    "All dates up to today are done 🎉  Export from the ⋮ menu.",
                    Modifier.padding(16.dp), color = ColComplete, fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun MonthGrid(vm: BackfillViewModel, data: UiData, month: YearMonth, onOpenDate: (LocalDate) -> Unit) {
    // Week starts on Saturday (Bangladesh week).
    val weekdays = listOf(
        DayOfWeek.SATURDAY, DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
    )
    val first = month.atDay(1)
    val lead = weekdays.indexOf(first.dayOfWeek)
    val days = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    // always 6 week rows so every pager page has the same height
    val cells: List<LocalDate?> = days + List(42 - days.size) { null }
    val today = vm.today

    Column(Modifier.padding(horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            weekdays.forEach {
                Text(
                    it.name.take(3).lowercase().replaceFirstChar(Char::uppercase),
                    Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (it == DayOfWeek.FRIDAY) ColNoData else Color.Gray
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { d ->
                    Box(Modifier.weight(1f).padding(3.dp)) {
                        if (d != null) DayCell(d, vm.cellState(d, data), vm.completeCount(d, data), d == today) { onOpenDate(d) }
                        else Spacer(Modifier.fillMaxWidth().aspectRatio(0.9f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, state: CellState, complete: Int, isToday: Boolean, onClick: () -> Unit) {
    val (bg, fg, sub) = when (state) {
        CellState.BLOCKED -> Triple(Color(0xFFF0EDE6), Color(0xFFC4C0B8), "")
        CellState.PENDING -> Triple(Color.White, Color(0xFF333333), "")
        CellState.PARTIAL -> Triple(ColPartial.copy(alpha = 0.25f), Color(0xFF6B4A00), "$complete/${itemsFor(date).size}")
        CellState.COMPLETE -> Triple(ColComplete, Color.White, "✓")
        CellState.OFF_DAY -> Triple(ColOff.copy(alpha = 0.3f), Color(0xFF4A4F57), "OFF")
        CellState.NO_DATA -> Triple(ColNoData.copy(alpha = 0.2f), ColNoData, "N/A")
    }
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .aspectRatio(0.9f)
            .clip(shape)
            .background(bg)
            .then(
                if (isToday) Modifier.border(BorderStroke(2.dp, BrandGold), shape)
                else if (state == CellState.PENDING) Modifier.border(BorderStroke(1.dp, Color(0xFFE2DCCF)), shape)
                else Modifier
            )
            .clickable(enabled = state != CellState.BLOCKED, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("${date.dayOfMonth}", color = fg, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        if (sub.isNotEmpty()) Text(sub, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Legend() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        LegendDot(ColComplete, "Done")
        LegendDot(ColPartial, "Partial")
        LegendDot(ColOff, "Off day")
        LegendDot(ColNoData, "No data")
        LegendDot(Color.White, "Pending", border = true)
    }
}

@Composable
private fun LegendDot(c: Color, label: String, border: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(12.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(c)
                .then(if (border) Modifier.border(1.dp, Color.LightGray, RoundedCornerShape(3.dp)) else Modifier)
        )
        Spacer(Modifier.size(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun MonthStats(vm: BackfillViewModel, data: UiData, month: YearMonth) {
    fun stats(range: Sequence<LocalDate>): Map<CellState, Int> =
        range.map { vm.cellState(it, data) }.filter { it != CellState.BLOCKED }.groupingBy { it }.eachCount()

    val monthDays = (1..month.lengthOfMonth()).asSequence().map { month.atDay(it) }
    val allDays = generateSequence(MIN_DATE) { it.plusDays(1) }.takeWhile { !it.isAfter(vm.today) }
    val m = stats(monthDays)
    val a = stats(allDays)
    val total = a.values.sum()
    val finished = (a[CellState.COMPLETE] ?: 0) + (a[CellState.OFF_DAY] ?: 0) + (a[CellState.NO_DATA] ?: 0)

    Card(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text("This month", style = MaterialTheme.typography.labelLarge, color = Color.Gray)
            Text(
                "${m[CellState.COMPLETE] ?: 0} done · ${m[CellState.PARTIAL] ?: 0} partial · " +
                    "${m[CellState.OFF_DAY] ?: 0} off · ${m[CellState.NO_DATA] ?: 0} no data · ${m[CellState.PENDING] ?: 0} pending"
            )
            Spacer(Modifier.height(8.dp))
            Text("Since 1 Sep", style = MaterialTheme.typography.labelLarge, color = Color.Gray)
            Text("$finished of $total days finished", fontWeight = FontWeight.SemiBold)
        }
    }
}
