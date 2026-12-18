package com.soupresso.cashregister.util

// Exact port of lib/cash-math.js — the numbers must match the web app exactly.

val STANDARD_DENOMINATIONS = listOf(1000, 500, 200, 100, 50, 20, 10, 5, 2, 1)

data class CashSummary(
    val totalSales: Double,
    val bazarVariance: Double,
    val salesAdjustment: Double,
    val takenFromBox: Double,
    val toReimburse: Double,
    val otherCashOut: Double,
    val cashTakenHome: Double,
    val isShort: Boolean
)

fun computeCashSummary(
    totalCounted: Double = 0.0,
    openingBhangti: Double = 0.0,
    bazarAdvanceReceived: Double = 0.0,
    bazarActualCost: Double = 0.0,
    bazarTakenFromBox: Double = 0.0,
    otherCashOutBeforeCounting: Double = 0.0,
    nextBazarAdvance: Double = 0.0,
    nextBhangti: Double = 0.0,
): CashSummary {
    val bazarVariance = round2(bazarActualCost - bazarAdvanceReceived)
    val takenFromBox = if (bazarVariance > 0)
        round2(minOf(maxOf(0.0, bazarTakenFromBox), bazarVariance))
    else 0.0
    val toReimburse = if (bazarVariance > 0) round2(bazarVariance - takenFromBox) else 0.0
    val otherCashOut = round2(maxOf(0.0, otherCashOutBeforeCounting))
    val salesAdjustment = round2((if (bazarVariance > 0) takenFromBox else bazarVariance) + otherCashOut)
    val totalSales = round2(totalCounted - openingBhangti + salesAdjustment)
    val cashTakenHome = round2(totalCounted - toReimburse - nextBazarAdvance - nextBhangti)
    return CashSummary(
        totalSales = totalSales,
        bazarVariance = bazarVariance,
        salesAdjustment = salesAdjustment,
        takenFromBox = takenFromBox,
        toReimburse = toReimburse,
        otherCashOut = otherCashOut,
        cashTakenHome = cashTakenHome,
        isShort = cashTakenHome < 0
    )
}

fun denominationTotal(denominations: Map<Int, Int>): Double =
    denominations.entries.sumOf { (note, qty) -> note.toDouble() * qty }

// Matches JS Math.round((n + Number.EPSILON) * 100) / 100
private const val EPSILON = 2.220446049250313e-16
fun round2(n: Double): Double = kotlin.math.round((n + EPSILON) * 100.0) / 100.0
