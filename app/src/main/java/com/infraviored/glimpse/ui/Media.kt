package com.infraviored.glimpse.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import com.infraviored.glimpse.R
import com.infraviored.glimpse.data.FileInfo
import com.infraviored.glimpse.data.Item
import com.infraviored.glimpse.ui.duplicates.size

/** What a set of pictures is, so that a video is never called a photo. */
enum class MediaKind { PHOTOS, VIDEOS, MIXED }

fun mediaKind(items: List<Item>): MediaKind = when {
    items.none { it.isVideo } -> MediaKind.PHOTOS
    items.all { it.isVideo } -> MediaKind.VIDEOS
    else -> MediaKind.MIXED
}

/** "1 photo", "2 videos", "3 items". */
@Composable
fun mediaCount(items: List<Item>): String {
    val plural = when (mediaKind(items)) {
        MediaKind.PHOTOS -> R.plurals.n_photos
        MediaKind.VIDEOS -> R.plurals.n_videos
        MediaKind.MIXED -> R.plurals.n_items
    }
    return pluralStringResource(plural, items.size, count(items.size))
}

/** The lines of the info sheet's details block; what is not known is left out. */
fun detailLines(info: FileInfo): List<String> {
    val width = info.width ?: 0
    val height = info.height ?: 0
    val facts = listOfNotNull(
        if (width > 0 && height > 0) "$width × $height" else null,
        if (info.size > 0) size(info.size) else null,
        info.duration?.takeIf { it > 0 }?.let { clock(it.toLong()) },
    ).joinToString(" · ")
    return listOfNotNull(info.name, facts, info.camera, info.exposure, info.place).filter { it.isNotBlank() }
}

/**
 * Whether "Remove from favorites" makes sense for the chosen pictures: not once every one is
 * known not to be a favorite. Unknown ones (an older server) keep the row.
 */
fun mayUnfavorite(ids: Set<Long>, favorites: Map<Long, Boolean>): Boolean = ids.any { favorites[it] != false }
