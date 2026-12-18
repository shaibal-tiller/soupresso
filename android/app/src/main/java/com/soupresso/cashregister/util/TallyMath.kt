package com.soupresso.cashregister.util

import kotlin.math.abs

// Sales-tally maths for the daily entry — mirrors lib/sales-tally.js (quantitySoldForItem / varianceStatus).

const val TALLY_GOOD = 50.0
const val TALLY_WARNING = 100.0

/** good (≤৳50 off), warning (≤৳100 off) or danger — on the absolute gap between the slip and the counted sales. */
fun tallyStatus(variance: Double): String = when {
    abs(variance) <= TALLY_GOOD -> "good"
    abs(variance) <= TALLY_WARNING -> "warning"
    else -> "danger"
}

/**
 * Units sold for one item.
 *  production   carried-over pieces + made today − returned (never below 0)
 *  bowl_single  the sold count
 *  bowl_double  total bowls + doubles (a double bowl holds two portions)
 */
fun tallySold(mode: String, carried: Int, made: Int, returned: Int, single: Int, totalBowls: Int, doubles: Int): Int = when (mode) {
    "production" -> (carried + made - returned).coerceAtLeast(0)
    "bowl_double" -> totalBowls + doubles
    else -> single
}

/** A short emoji for an item card, picked from its name (the menu has no icon column). */
fun tallyEmoji(name: String): String {
    val n = name.lowercase()
    return when {
        "parcel" in n -> "🥡"
        "soup" in n -> "🍲"
        "onthon" in n || "wonton" in n -> "🥠"
        "spring roll" in n || n.endsWith("roll") -> "🌯"
        "taquito" in n -> "🌮"
        "fried chicken" in n -> "🍗"
        "meat box" in n -> "🍱"
        "nacho" in n -> "🧀"
        "momo" in n -> "🥟"
        else -> "🍽️"
    }
}
