package com.soupresso.cashregister.util

import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val ISO = DateTimeFormatter.ISO_LOCAL_DATE  // yyyy-MM-dd

// Parse a date string that may be ISO date ("2026-11-14") or ISO datetime ("2026-11-14T18:00:00.000Z")
private fun parseDate(s: String): LocalDate =
    if (s.length > 10) ZonedDateTime.parse(s).toLocalDate() else LocalDate.parse(s, ISO)

fun todayStr(): String = LocalDate.now().format(ISO)

fun shiftDateStr(dateStr: String, days: Long): String =
    parseDate(dateStr).plusDays(days).format(ISO)

fun normalizeDateStr(dateStr: String): String = parseDate(dateStr).format(ISO)


fun dateNice(dateStr: String): String {
    val d = parseDate(dateStr)
    val day = d.dayOfMonth
    val month = d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    val year = d.year
    val dow = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    return "$dow, $day $month $year"
}

fun dateShort(dateStr: String): String {
    val d = parseDate(dateStr)
    val day = d.dayOfMonth
    val month = d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    return "$day $month"
}

fun isEntryEditable(dateStr: String, todayDateStr: String, windowDays: Int = 3): Boolean {
    val date = parseDate(dateStr)
    val today = parseDate(todayDateStr)
    return !date.isBefore(today.minusDays(windowDays.toLong()))
}

val DATA_START = "2026-09-01"
