package com.infraviored.glimpse.data

import java.time.LocalDate

/** The search filters beyond words, type, person and tag: date, place, favourites, colour. */
data class SearchFilters(
    /** Both days inclusive; null for open */
    val after: LocalDate? = null,
    val before: LocalDate? = null,
    /** A key from /api/places, "" for any */
    val place: String = "",
    val favorites: Boolean = false,
    /** "rrggbb", "" for none */
    val color: String = "",
    /** 0 = description only, 100 = colour only */
    val colorWeight: Int = DEFAULT_WEIGHT,
) {
    val any: Boolean get() = after != null || before != null || place.isNotEmpty() || favorites || color.isNotEmpty()

    /** Query parameters of /api/search; what is empty is left out. */
    fun params(): List<Pair<String, Any?>> = listOf(
        "after" to after?.toString(),
        "before" to before?.toString(),
        "place" to place,
        "favorites" to if (favorites) 1 else null,
        "color" to color,
        "colorWeight" to colorWeight.takeIf { color.isNotEmpty() },
    )

    /** The range with one end set; days entered the other way round mean the same range. */
    fun range(after: LocalDate?, before: LocalDate?): SearchFilters =
        if (after != null && before != null && after > before) copy(after = before, before = after) else copy(after = after, before = before)

    fun year(year: Int): SearchFilters = copy(after = LocalDate.of(year, 1, 1), before = LocalDate.of(year, 12, 31))

    /** The year, if the range is exactly one. */
    val wholeYear: Int?
        get() = after?.year?.takeIf { after == LocalDate.of(it, 1, 1) && before == LocalDate.of(it, 12, 31) }

    companion object {
        const val DEFAULT_WEIGHT = 50
    }
}

/** This year, last year, then each earlier year there are pictures of. */
fun yearChoices(years: List<Int>, thisYear: Int): List<Int> =
    listOf(thisYear, thisYear - 1) + years.filter { it < thisYear - 1 }.distinct().sortedDescending()
