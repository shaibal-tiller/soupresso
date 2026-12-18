package com.soupresso.cashregister.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soupresso.cashregister.data.api.ApiClient
import com.soupresso.cashregister.data.cache.AppCache
import com.soupresso.cashregister.data.model.DailyRow
import com.soupresso.cashregister.ui.components.*
import com.soupresso.cashregister.ui.theme.*
import com.soupresso.cashregister.util.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

class CalendarViewModel : ViewModel() {
    private val _loading = MutableStateFlow(true)
    val loading = _loading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _rows = MutableStateFlow<Map<String, DailyRow>>(emptyMap())
    val rows = _rows.asStateFlow()
    private val _month = MutableStateFlow(YearMonth.now())
    val month = _month.asStateFlow()
    private val _selected = MutableStateFlow<String?>(null)
    val selected = _selected.asStateFlow()

    init { load() }

    fun prevMonth() { _month.value = _month.value.minusMonths(1); load() }
    fun nextMonth() { _month.value = _month.value.plusMonths(1); load() }
    fun selectDate(d: String) { _selected.value = if (_selected.value == d) null else d }

    fun load() {
        viewModelScope.launch {
            val m = _month.value
            val cacheKey = "calendar_${m.year}_${m.monthValue}"
            val ttl = if (m < YearMonth.now()) 60 * 60_000L else 5 * 60_000L
            AppCache.get<Map<String, DailyRow>>(cacheKey, ttl)?.let {
                _rows.value = it
                _loading.value = false
                return@launch
            }
            _loading.value = true
            _error.value = null
            try {
                val from = m.atDay(1).toString()
                val to = m.atEndOfMonth().toString()
                val resp = ApiClient.dashboard().getDashboard(from = from, to = to)
                _rows.value = resp.body()?.daily?.associateBy { it.entryDate } ?: emptyMap()
                AppCache.put(cacheKey, _rows.value)
            } catch (e: Exception) {
                _error.value = "Load failed: ${e.message}"
            } finally {
                _loading.value = false
            }
        }
    }
}

@Composable
fun CalendarScreen(onOpenDrawer: () -> Unit, vm: CalendarViewModel = viewModel()) {
    val loading by vm.loading.collectAsState()
    val error by vm.error.collectAsState()
    val rows by vm.rows.collectAsState()
    val month by vm.month.collectAsState()
    val selected by vm.selected.collectAsState()

    Scaffold(
        topBar = {
            SoupressoTopBar(
                title = "Calendar",
                onMenuClick = onOpenDrawer,
                actions = { IconButton(onClick = { vm.load() }) { Icon(Icons.Default.Refresh, null) } }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                // Month navigation
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.prevMonth() }) { Icon(Icons.Default.ChevronLeft, null) }
                    Text(
                        "${month.month.name.take(3)} ${month.year}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = { vm.nextMonth() }) { Icon(Icons.Default.ChevronRight, null) }
                }
            }
            item {
                if (loading) {
                    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                        val shimmer = com.soupresso.cashregister.ui.components.shimmerBrush()
                        Column(Modifier.fillMaxWidth()) {
                            repeat(5) {
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    repeat(7) {
                                        Box(
                                            Modifier.weight(1f).aspectRatio(1f).padding(2.dp)
                                                .clip(CircleShape).background(shimmer)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    CalendarGrid(month = month, rows = rows, selected = selected, onDayClick = { vm.selectDate(it) })
                }
            }

            // Selected day detail
            selected?.let { date ->
                rows[date]?.let { row ->
                    item {
                        SoupressoCard {
                            CardTitle(dateNice(date))
                            if (row.isOffDay) {
                                Text("Off Day", color = appColors.textTertiary)
                            } else {
                                CalcRow("Sales", row.totalSales, isResult = true, isPositive = true)
                                CalcRow("Bazar Cost", row.bazarActualCost)
                                CalcRow("Take Home", row.cashTakenHome, isPositive = row.cashTakenHome >= 0)
                            }
                        }
                    }
                } ?: item {
                    SoupressoCard {
                        CardTitle(dateNice(date))
                        Text("No entry recorded", color = appColors.textTertiary)
                    }
                }
            }

            // Month summary
            if (rows.isNotEmpty()) {
                val salesDays = rows.values.filter { !it.isOffDay }
                item {
                    SoupressoCard {
                        CardTitle("Month Summary")
                        CalcRow("Total Sales", salesDays.sumOf { it.totalSales }, isResult = true, isPositive = true)
                        CalcRow("Total Bazar", salesDays.sumOf { it.bazarActualCost })
                        CalcRow("Days Recorded", salesDays.size.toDouble())
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarGrid(
    month: YearMonth,
    rows: Map<String, DailyRow>,
    selected: String?,
    onDayClick: (String) -> Unit,
) {
    val firstDay = month.atDay(1)
    val daysInMonth = month.lengthOfMonth()
    val startOffset = firstDay.dayOfWeek.value % 7

    val dayHeaders = listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")
    val today = LocalDate.now().toString()

    Column {
        // Headers
        Row(Modifier.fillMaxWidth()) {
            dayHeaders.forEach { h ->
                Text(h, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall, color = appColors.textTertiary)
            }
        }
        Spacer(Modifier.height(4.dp))

        val totalCells = startOffset + daysInMonth
        val weeks = (totalCells + 6) / 7
        for (week in 0 until weeks) {
            Row(Modifier.fillMaxWidth()) {
                for (dayOfWeek in 0 until 7) {
                    val cellIdx = week * 7 + dayOfWeek
                    val day = cellIdx - startOffset + 1
                    if (day < 1 || day > daysInMonth) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val dateStr = "${month.year}-${month.monthValue.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
                        val row = rows[dateStr]
                        val isSelected = selected == dateStr
                        val isToday = dateStr == today
                        val hasEntry = row != null

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isSelected -> BrandGreen
                                        isToday -> BrandGreenLight.copy(alpha = 0.2f)
                                        row?.isOffDay == true -> appColors.bgCard
                                        hasEntry -> GreenPositive.copy(alpha = 0.1f)
                                        else -> Color.Transparent
                                    }
                                )
                                .clickable { onDayClick(dateStr) },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    day.toString(),
                                    fontSize = 12.sp,
                                    color = if (isSelected) Color.White else if (isToday) BrandGreen else appColors.textPrimary,
                                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                                // Day-status dot: green = open, amber = off day
                                if (row != null) {
                                    val dotColor = when {
                                        isSelected -> Color.White
                                        row.isOffDay -> AmberWarn
                                        else -> GreenPositive
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
