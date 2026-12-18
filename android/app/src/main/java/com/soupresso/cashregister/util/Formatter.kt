package com.soupresso.cashregister.util

import java.text.NumberFormat
import java.util.Locale

private val BDT_FORMAT = NumberFormat.getNumberInstance(Locale.US).apply {
    maximumFractionDigits = 2
    minimumFractionDigits = 0
    isGroupingUsed = true
}

fun formatTaka(amount: Double): String {
    if (amount == 0.0) return "৳0"
    val formatted = BDT_FORMAT.format(kotlin.math.abs(amount))
    return if (amount < 0) "−৳$formatted" else "৳$formatted"
}

fun formatTakaRaw(amount: Double): String = BDT_FORMAT.format(amount)
