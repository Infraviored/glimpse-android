package com.infraviored.glimpse.ui.components

import com.infraviored.glimpse.data.Item
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SimilarTest {

    @Test
    fun similarIsLeftOutForAPictureWithoutAssetId() {
        assertFalse(offersSimilar(Item(id = null, fileId = 1)))
        assertTrue(offersSimilar(Item(id = "a", fileId = 1)))
        // Several chosen: the row stays and says to choose one
        assertTrue(offersSimilar(null))
    }
}
