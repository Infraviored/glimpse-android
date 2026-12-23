package com.infraviored.glimpse.ui

import com.infraviored.glimpse.data.Done
import com.infraviored.glimpse.data.Failed
import com.infraviored.glimpse.ui.search.SEARCH_COLORS
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchTest {

    @Test
    fun theSameTenColoursAsOnTheWeb() {
        assertEquals(
            "e53935 fb8c00 fdd835 43a047 00acc1 1e88e5 8e24aa f06292 795548 ffffff",
            SEARCH_COLORS.joinToString(" ") { it.first },
        )
    }

    @Test
    fun onlyWhatWasReallyDeletedLeavesTheList() {
        assertEquals(setOf(1L, 3L), deletedIds(listOf(1, 2, 3), Done(done = 2, failed = listOf(Failed(fileId = 2)))))
        assertEquals(emptySet<Long>(), deletedIds(listOf(2), Done(failed = listOf(Failed(fileId = 2)))))
    }
}
