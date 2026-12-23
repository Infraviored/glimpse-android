package com.infraviored.glimpse.ui

import com.infraviored.glimpse.data.FileInfo
import com.infraviored.glimpse.data.Item
import com.infraviored.glimpse.data.Links
import com.infraviored.glimpse.data.Shares
import com.infraviored.glimpse.ui.timeline.dayEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class WaysOutTest {
    private val server = "https://cloud.example.com/nc"

    @Test
    fun nextcloudLinks() {
        assertEquals("$server/index.php/f/42", Links.file(server, 42))
        assertEquals("$server/index.php/apps/files/files?dir=/", Links.folder(server, "/"))
        assertEquals("$server/index.php/apps/files/files?dir=/My%20Photos/a%26b%2B", Links.folder(server, "/My Photos/a&b+"))
        assertEquals("$server/index.php/apps/files/trashbin", Links.trash(server))
    }

    @Test
    fun existingPublicLinkOfTheSameFileIsReused() {
        val body = """{"ocs":{"meta":{"status":"ok"},"data":[
            {"share_type":0,"file_source":7,"url":"no"},
            {"share_type":3,"file_source":8,"url":"other"},
            {"share_type":3,"file_source":7,"url":"https://x/s/abc"}]}}"""
        assertEquals("https://x/s/abc", Shares.existingLink(body, 7))
        assertNull(Shares.existingLink(body, 9))
        assertNull(Shares.existingLink("""{"ocs":{"data":[]}}""", 7))
        assertEquals("https://x/s/new", Shares.createdLink("""{"ocs":{"data":{"url":"https://x/s/new"}}}"""))
    }

    @Test
    fun detailsLeaveOutWhatIsNotKnown() {
        assertEquals(listOf("a.jpg"), detailLines(FileInfo(fileId = 1, name = "a.jpg")))
        assertEquals(
            listOf("v.mp4", "1920 × 1080 · 2 kB · 1:05", "Pixel 8", "f/1.8  1/120 s", "Ulm, Germany"),
            detailLines(FileInfo(fileId = 1, name = "v.mp4", size = 2_000, width = 1920, height = 1080, duration = 65.4, camera = "Pixel 8", exposure = "f/1.8  1/120 s", place = "Ulm, Germany")),
        )
    }

    @Test
    fun videosAreNotPhotos() {
        val photo = Item(fileId = 1)
        val video = Item(fileId = 2, type = "VIDEO")
        assertEquals(MediaKind.PHOTOS, mediaKind(listOf(photo)))
        assertEquals(MediaKind.VIDEOS, mediaKind(listOf(video)))
        assertEquals(MediaKind.MIXED, mediaKind(listOf(photo, video)))
    }

    @Test
    fun unfavoriteIsOfferedUnlessNoneIsAFavorite() {
        assertFalse(mayUnfavorite(setOf(1, 2), mapOf(1L to false, 2L to false)))
        assertTrue(mayUnfavorite(setOf(1, 2), mapOf(1L to false, 2L to true)))
        assertTrue(mayUnfavorite(setOf(1), emptyMap()))
    }

    @Test
    fun monthHeadingsNameAnotherYear() {
        val items = listOf(Item(fileId = 1, date = "2026-04-02T10:00:00.000Z"), Item(fileId = 2, date = "2019-04-02T10:00:00.000Z"))
        assertEquals(listOf("April", "April 2019"), byMonth(items, "?", Locale.ENGLISH, thisYear = 2026).map { it.title })
    }

    @Test
    fun aDayStartsAtItsEnd() {
        assertEquals("2020-01-01T00:00:00.000Z", dayEnd(LocalDate.of(2019, 12, 31)))
    }
}
