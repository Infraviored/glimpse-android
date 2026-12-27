package com.infraviored.glimpse.ui.timeline

import com.infraviored.glimpse.data.Item
import com.infraviored.glimpse.ui.byMonth
import com.infraviored.glimpse.ui.components.gridKeys

/** Items in front of the photos in a timeline grid: the one header item. */
internal const val HEADER_ITEMS = 1

/**
 * The year a pick on the scrubber jumps to, or null for "the top": a year at or after the
 * newest one there is (and never later than [now]) is simply the start of the list.
 */
internal fun jumpTarget(year: Int?, years: List<Int>, now: Int): Int? {
    val top = minOf(now, years.maxOrNull() ?: now)
    return year?.takeIf { it < top }
}

/** The list after a jump to [year] starts at the end of that year. */
internal fun yearEnd(year: Int): String = "${year + 1}-01-01T00:00:00.000Z"

/** The list opened at [day] starts at its end. */
internal fun dayEnd(day: java.time.LocalDate): String = "${day.plusDays(1)}T00:00:00.000Z"

/**
 * What the list shows: after a jump, the newer pictures loaded so far (oldest first from the
 * server, so turned around) in front of the pictures from the jump point back.
 */
internal fun timelineItems(jumped: Boolean, newer: List<Item>, older: List<Item>, deleted: Set<Long>): List<Item> {
    val all = if (jumped) newer.asReversed() + older else older
    // Both halves of a jump can meet at the same picture; the grid needs every file once
    val seen = HashSet<Long>()
    return all.filter { it.fileId !in deleted && seen.add(it.fileId) }
}

/** Where the list was before it loads again: its pictures, and the one to come back to. */
internal class Place(val items: List<Item>, val at: Item)

/**
 * The picture the timeline has to stay at: the one last open in the viewer ([lastViewed]), else
 * the first one at the top of the screen. Null at the very top of a list that starts today.
 */
internal fun placeOf(items: List<Item>, lastViewed: Long?, firstVisible: Int, jumped: Boolean, unknown: String): Place? {
    var start = items.indexOfFirst { it.fileId == lastViewed }
    if (start < 0) {
        if (firstVisible < HEADER_ITEMS && !jumped) return null
        val top = gridKeys(byMonth(items, unknown)).drop((firstVisible - HEADER_ITEMS).coerceAtLeast(0)).firstOrNull { it is Long }
        start = items.indexOfFirst { it.fileId == top }
    }
    if (start < 0) return null
    return items.drop(start).firstOrNull { it.taken != null }?.let { Place(items, it) }
}

/**
 * The list is asked from a little after the picture on: the server compares in UTC, a picture
 * only knows its local time, and the two are up to 14 hours apart.
 */
internal fun placeStart(at: Item): String? = at.taken?.plusHours(14)?.let { "${it.toLocalDate()}T${it.toLocalTime().withNano(0).format(java.time.format.DateTimeFormatter.ISO_LOCAL_TIME)}.999Z" }

/** Whether [loaded] (newest first) goes back far enough to find the place in it. */
internal fun Place.reachedBy(loaded: List<Item>): Boolean =
    loaded.any { it.fileId == at.fileId } || loaded.lastOrNull()?.taken?.let { it < at.taken } == true

/** The picture of the place in the new list; when it is gone, its nearest neighbour still there. */
internal fun Place.findIn(loaded: List<Item>): Item? {
    val there = loaded.associateBy { it.fileId }
    val index = items.indexOfFirst { it.fileId == at.fileId }
    for (distance in 0..items.size) {
        there[items.getOrNull(index + distance)?.fileId]?.let { return it }
        there[items.getOrNull(index - distance)?.fileId]?.let { return it }
    }
    return loaded.firstOrNull { item -> item.taken?.let { it <= at.taken } == true } ?: loaded.lastOrNull()
}

/**
 * The picture to hold in place when no photo is on screen: the topmost newer one shown so far
 * (the last the server sent), else the first one from the jump point.
 */
internal fun fallbackAnchor(shownNewer: List<Item>, older: List<Item>, deleted: Set<Long>): Long? =
    (shownNewer.lastOrNull { it.fileId !in deleted } ?: older.firstOrNull { it.fileId !in deleted })?.fileId

/**
 * Where the item [anchorKey] sits in the grid once [newer] has joined the list, counting
 * the header item; -1 if it is not in there.
 */
internal fun anchorIndex(newer: List<Item>, older: List<Item>, deleted: Set<Long>, anchorKey: Any, unknown: String): Int {
    val sections = byMonth(timelineItems(true, newer, older, deleted), unknown)
    val index = gridKeys(sections).indexOf(anchorKey)
    return if (index < 0) -1 else index + HEADER_ITEMS
}

/**
 * Whether newer-page loading should be armed:
 * - Content fits entirely on screen (!canScrollBackward && !canScrollForward), so pages
 *   may load until the viewport is filled (bounded cascade).
 * - User is scrolling/dragging (isScrollInProgress) and either moving backward (upwards)
 *   or already at the top boundary (!canScrollBackward), where dragging means "show me newer".
 */
internal fun shouldArmNewer(
    isScrollInProgress: Boolean,
    scrolledBackward: Boolean,
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
): Boolean = (!canScrollBackward && !canScrollForward) ||
    (isScrollInProgress && (scrolledBackward || !canScrollBackward))

