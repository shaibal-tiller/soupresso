package com.soupresso.cashregister.util

import com.soupresso.cashregister.data.model.BazarItem
import java.text.Normalizer
import java.util.Locale

// Forgiving search over the bazar catalog — a port of lib/catalog-search.js (same rules, same test cases in
// CatalogSearchTest). An item matches on its name, Bangla name and hidden alternate names ("aliases"), so the
// search box doesn't need the exact spelling; one typo is forgiven on words of 4+ letters.

private val NOISE = Regex("[\\s\\-_.,/()&'\"+]+")
private val NOT_LETTERS = Regex("[^\\p{L}\\p{N}\\p{M}]+")

/** Lowercase, no spaces or punctuation: "AP Flour (Moyda)" -> "apflourmoyda". */
fun normalizeForSearch(s: String?): String =
    Normalizer.normalize(s ?: "", Normalizer.Form.NFC).lowercase(Locale.ROOT).replace(NOISE, "")

private fun wordsOf(s: String?): List<String> =
    Normalizer.normalize(s ?: "", Normalizer.Form.NFC).lowercase(Locale.ROOT).split(NOT_LETTERS).filter { it.isNotEmpty() }

/** True when a and b differ by at most one inserted, deleted or substituted letter. */
fun withinOneEdit(a: String, b: String): Boolean {
    if (a == b) return true
    if (kotlin.math.abs(a.length - b.length) > 1) return false
    var i = 0
    while (i < a.length && i < b.length && a[i] == b[i]) i++
    return when {
        a.length == b.length -> a.substring(i + 1) == b.substring(i + 1)
        a.length < b.length -> a.substring(i) == b.substring(i + 1)
        else -> a.substring(i + 1) == b.substring(i)
    }
}

// A typo is only forgiven on words of 4+ letters — "oil" must not match "oat".
private fun fuzzyWord(q: String, fieldWords: List<String>): Boolean =
    q.length >= 4 && fieldWords.any { it.length >= 4 && withinOneEdit(q, it) }

private fun fieldScore(text: String?, qNorm: String, qWords: List<String>, weight: Double): Double {
    val n = normalizeForSearch(text)
    if (n.isEmpty()) return 0.0
    if (n == qNorm) return 100 * weight
    if (n.startsWith(qNorm)) return 80 * weight
    if (n.contains(qNorm)) return 60 * weight
    val fw = wordsOf(text)
    if (qWords.isNotEmpty() && qWords.all { w -> fw.any { it.startsWith(w) } || fuzzyWord(w, fw) }) return 40 * weight
    return 0.0
}

/** Score of an item for a search term; 0 means "doesn't match". Name counts most, then Bangla name, then aliases. */
fun matchScore(item: BazarItem, term: String): Double {
    val qNorm = normalizeForSearch(term)
    if (qNorm.isEmpty()) return 0.0
    val qWords = wordsOf(term)
    var best = maxOf(
        fieldScore(item.name, qNorm, qWords, 1.0),
        fieldScore(item.nameBn, qNorm, qWords, 0.9),
        item.aliases.maxOfOrNull { fieldScore(it, qNorm, qWords, 0.85) } ?: 0.0,
    )
    if (best == 0.0 && qWords.size > 1) {
        // "moida flour": each word may be found in a different field
        val all = (listOf(item.name, item.nameBn) + item.aliases).flatMap { wordsOf(it) }
        if (qWords.all { w -> all.any { it.startsWith(w) } || fuzzyWord(w, all) }) best = 20.0
    }
    return best
}

/** Items that match, best first; equal scores keep their original (catalog) order. */
fun searchCatalog(items: List<BazarItem>, term: String): List<BazarItem> =
    items.withIndex()
        .map { (i, item) -> Triple(item, i, matchScore(item, term)) }
        .filter { it.third > 0 }
        .sortedWith(compareByDescending<Triple<BazarItem, Int, Double>> { it.third }.thenBy { it.second })
        .map { it.first }

/** True when the item matches (keeps catalog order — for screens that show the list in its own order). */
fun matchesSearch(item: BazarItem, term: String): Boolean = matchScore(item, term) > 0

/** Cleans an alias list typed by a person: trimmed, no blanks, no duplicates, at most 20 of at most 60 characters. */
fun cleanAliases(input: String): List<String> {
    val seen = HashSet<String>()
    val out = ArrayList<String>()
    for (raw in input.split(Regex("[,\\n،;]+"))) {
        val a = raw.trim().take(60)
        val key = Normalizer.normalize(a, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        if (a.isEmpty() || !seen.add(key)) continue
        out.add(a)
        if (out.size >= 20) break
    }
    return out
}
