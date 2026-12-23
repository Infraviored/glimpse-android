package com.infraviored.glimpse.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SearchFiltersTest {

    private fun sent(f: SearchFilters) = f.params().filter { it.second != null && it.second.toString().isNotEmpty() }.associate { it.first to it.second.toString() }

    @Test
    fun nothingSetSendsNothing() {
        assertFalse(SearchFilters().any)
        assertEquals(emptyMap<String, String>(), sent(SearchFilters()))
        // A weight without a colour means nothing
        assertEquals(emptyMap<String, String>(), sent(SearchFilters(colorWeight = 80)))
    }

    @Test
    fun setFiltersGoIntoTheQuery() {
        val f = SearchFilters(place = "0123456789abcdef", favorites = true, color = "e53935", colorWeight = 75).year(2025)
        assertTrue(f.any)
        assertEquals(
            mapOf("after" to "2025-01-01", "before" to "2025-12-31", "place" to "0123456789abcdef", "favorites" to "1", "color" to "e53935", "colorWeight" to "75"),
            sent(f),
        )
    }

    @Test
    fun daysTheOtherWayRoundAreSwapped() {
        val early = LocalDate.of(2024, 3, 1)
        val late = LocalDate.of(2024, 5, 1)
        val f = SearchFilters().range(late, early)
        assertEquals(early, f.after)
        assertEquals(late, f.before)
        assertNull(f.wholeYear)
        assertEquals(2024, SearchFilters().year(2024).wholeYear)
        assertNull(SearchFilters(after = LocalDate.of(2024, 1, 1)).wholeYear)
    }

    @Test
    fun yearChoicesStartWithThisAndLastYear() {
        assertEquals(listOf(2026, 2025, 2023, 2019), yearChoices(listOf(2026, 2023, 2019, 2025), 2026))
        assertEquals(listOf(2026, 2025), yearChoices(emptyList(), 2026))
    }
}
