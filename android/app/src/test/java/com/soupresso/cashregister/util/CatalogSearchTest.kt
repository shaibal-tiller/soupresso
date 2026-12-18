package com.soupresso.cashregister.util

import com.soupresso.cashregister.data.model.BazarItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

// The same cases as lib/catalog-search.test.js — both apps must answer a search the same way.
class CatalogSearchTest {
    private fun item(id: Int, name: String, bn: String? = null, vararg aliases: String) =
        BazarItem(id = id, name = name, nameBn = bn, category = "c", unit = "kg", aliases = aliases.toList())

    private val flour = item(1, "AP Flour (Moyda)", "ময়দা", "moida", "maida", "flour")
    private val parsley = item(2, "Parsley", "ধনে পাতা", "dhonia", "dhuni", "coriander leaf")
    private val seed = item(3, "Coriander Seed", "ধনে", "dhone")
    private val oil = item(4, "Cooking Oil", "রান্নার তেল", "tel")
    private val oat = item(5, "Oat")
    private val catalog = listOf(flour, parsley, seed, oil, oat)

    private fun ids(term: String) = searchCatalog(catalog, term).map { it.id }

    @Test fun normalizeIgnoresCaseSpacesAndPunctuation() {
        assertEquals("apflourmoyda", normalizeForSearch("AP Flour (Moyda)"))
        assertEquals("gingergarlicpaste", normalizeForSearch(" Ginger-Garlic  Paste "))
        assertEquals("", normalizeForSearch(null))
    }

    @Test fun withinOneEdit() {
        assertTrue(withinOneEdit("moida", "moyda"))
        assertTrue(withinOneEdit("maida", "moida"))
        assertTrue(withinOneEdit("tomato", "tomatoe"))
        assertTrue(withinOneEdit("mashroom", "mushroom"))
        assertFalse(withinOneEdit("moida", "moooda"))
        assertFalse(withinOneEdit("abc", "xyz"))
    }

    @Test fun anAliasFindsTheItem() {
        assertEquals(listOf(1), ids("moida"))
        assertEquals(listOf(1), ids("maida"))
        assertEquals(listOf(2), ids("dhuni"))
        assertEquals(listOf(4), ids("tel"))
    }

    @Test fun banglaNameStillWorks() = assertEquals(listOf(1), ids("ময়দা"))

    @Test fun oneLetterTypoForgivenOnLongWords() {
        assertEquals(listOf(1), ids("moyda"))
        assertEquals(listOf(2), ids("parsly"))
        assertEquals(listOf(2, 3), ids("dhonea"))
    }

    @Test fun shortWordsAreNotFuzzed() {
        assertEquals(emptyList<Int>(), ids("oit"))
        assertEquals(listOf(5), ids("oat"))
    }

    @Test fun exactAliasBeatsTypoMatch() {
        assertEquals(listOf(3), ids("dhone"))
        val a = item(7, "Dhonia leaf")
        val b = item(8, "X", null, "dhonie")
        assertEquals(listOf(7, 8), searchCatalog(listOf(b, a), "dhonia").map { it.id })
    }

    @Test fun severalWordsMaySpreadOverNameAndAliases() {
        assertEquals(listOf(1), ids("moida flour"))
        assertEquals(listOf(2), ids("coriander leaf"))
    }

    @Test fun emptyTermMatchesNothing() {
        assertEquals(0.0, matchScore(flour, "   "), 0.0)
        assertEquals(emptyList<Int>(), ids(""))
    }

    @Test fun cleanAliases() {
        assertEquals(listOf("moida", "Maida", "ময়দা"), cleanAliases("moida, Maida ,, MOIDA, ময়দা"))
        assertEquals(emptyList<String>(), cleanAliases(""))
        assertEquals(20, cleanAliases((0 until 30).joinToString(",") { "x$it" }).size)
        assertEquals(60, cleanAliases("y".repeat(100))[0].length)
    }
}
