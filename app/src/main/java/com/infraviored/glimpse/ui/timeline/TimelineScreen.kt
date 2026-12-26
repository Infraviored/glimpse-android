package com.infraviored.glimpse.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.infraviored.glimpse.ui.components.SelectionScaffold
import com.infraviored.glimpse.ui.longDate
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.infraviored.glimpse.R
import com.infraviored.glimpse.data.Api
import com.infraviored.glimpse.data.Item
import com.infraviored.glimpse.data.Memory
import com.infraviored.glimpse.ui.LocalApp
import com.infraviored.glimpse.ui.Paged
import com.infraviored.glimpse.ui.SensitiveShield
import com.infraviored.glimpse.ui.components.Selection
import com.infraviored.glimpse.ui.loadInto
import com.infraviored.glimpse.ui.ViewerSource
import com.infraviored.glimpse.ui.photoBlur
import com.infraviored.glimpse.ui.theme.glimpse
import java.time.LocalDate

/**
 * A timeline, newest first, that can jump to a year and grow from there in both directions.
 * With [person]: only the pictures that person is in (their page), without memories.
 */
class TimelineVm(
    private val api: Api,
    val person: String? = null,
    /**
     * The version (see TimelineGrid) this list was loaded for. Kept here, not in the screen: the
     * screen is composed anew when coming back from the viewer, and a check on "> 0" there
     * reloaded the whole list (back to page 1, scroll position lost) on every return once the
     * private area or the sensitive mode had changed once in the session.
     */
    var loadedForVersion: Int = 0,
    /** Start the list at this day instead of today */
    day: LocalDate? = null,
) : ViewModel() {
    /** Start of the list: null for now, else the end of a year jumped to. */
    var before by mutableStateOf(day?.let(::dayEnd))
        private set
    var jumpedTo by mutableStateOf(day?.year)
        private set
    val paged = Paged(viewModelScope) { page, seen -> api.timeline(page, before, person = person, seen = seen) }
    /** After a jump: the pictures from the jump point forward to today, loaded as one scrolls up. */
    val newer = Paged(viewModelScope) { page, _ -> api.timeline(page, before = null, after = before, person = person) }
    /** The newer pictures on screen; they join the list in the frame that keeps the view in place. */
    var shownNewer by mutableStateOf<List<Item>>(emptyList())
        private set

    /**
     * Counts jumps; [jumpShown] is the one whose start the list has scrolled to. Kept here, not
     * in the screen: coming back from the viewer the screen is composed anew, and scrolling to
     * the jump's start again threw the list back to the newest pictures loaded.
     */
    var jumpId by mutableIntStateOf(if (day != null) 1 else 0)
        private set
    var jumpShown = -1

    /** The top of the list is the newest picture there is. */
    val startsToday: Boolean get() = jumpedTo == null || (newer.loaded && !newer.hasMore)

    /** Whether a newer page may load (see TimelineGrid); survives a visit to the viewer. */
    var newerArmed by mutableStateOf(true)

    var years by mutableStateOf<List<Int>>(emptyList())
        private set
    var memories by mutableStateOf<List<Memory>>(emptyList())
        private set

    init {
        paged.loadMore()
        if (day == null) reloadMemories()
    }

    /** While the list loads again: where it was. It shows nothing until that place is found. */
    internal var place by mutableStateOf<Place?>(null)
        private set

    /** What the list shows, newest first, without what was deleted meanwhile. */
    fun items(deleted: Set<Long>): List<Item> = if (place != null) emptyList() else timelineItems(jumpedTo != null, shownNewer, paged.items, deleted)

    fun showNewer(items: List<Item>) {
        shownNewer = items
    }

    /** The list for the viewer: after a jump it goes on in both directions, like the grid. */
    val viewerSource: ViewerSource get() = if (jumpedTo == null) paged else jumpedSource

    private val jumpedSource = object : ViewerSource {
        override val items get() = timelineItems(true, this@TimelineVm.newer.items, paged.items, emptySet())
        override val loading get() = paged.loading
        override val error get() = paged.error
        override val hasMore get() = paged.hasMore
        override fun loadMore() = paged.loadMore()
        override val newer get() = this@TimelineVm.newer
        override fun shown() = showNewer(this@TimelineVm.newer.items)
    }

    fun reloadMemories() {
        if (person != null) return
        viewModelScope.loadInto({}, { api.memories(LocalDate.now().toString()) }) { memories = it.filter { m -> m.items.isNotEmpty() } }
    }

    fun rememberYears() {
        paged.lastPage?.years?.takeIf { it.isNotEmpty() }?.let { years = it }
    }

    fun jump(year: Int?) {
        jumpedTo = jumpTarget(year, years, LocalDate.now().year)
        before = jumpedTo?.let(::yearEnd)
        restart()
    }

    private fun restart() {
        place = null
        newer.reset()
        shownNewer = emptyList()
        newerArmed = true
        jumpId++
        paged.reload()
    }

    /**
     * Load again (something changed on the server) and stay at the picture [lastViewed], or at
     * the first one on screen, or at the nearest one that is still part of the timeline.
     */
    fun reload(lastViewed: Long?, firstVisible: Int, unknown: String) {
        // Again before the place was found: still the same place
        val here = place ?: placeOf(items(emptySet()), lastViewed, firstVisible, jumpedTo != null, unknown)
        if (here != null) {
            before = placeStart(here.at)
            jumpedTo = here.at.taken?.year
        }
        restart()
        place = here
    }

    fun placeFound() {
        place = null
        jumpShown = jumpId
    }

    /** Pictures that left this list. */
    fun remove(fileIds: Set<Long>) {
        paged.remove(fileIds)
        newer.remove(fileIds)
        shownNewer = shownNewer.filterNot { it.fileId in fileIds }
    }
}

@Composable
fun TimelineScreen(
    selection: Selection,
    gridState: LazyGridState,
    bottomPadding: Dp,
    onAccount: () -> Unit,
) {
    val app = LocalApp.current
    val vm: TimelineVm = viewModel { TimelineVm(app.api, loadedForVersion = app.privateVersion) }
    TimelineGrid(
        vm = vm,
        selection = selection,
        gridState = gridState,
        bottomPadding = bottomPadding,
        columnsKey = "timeline",
        onReload = { vm.reloadMemories() },
        empty = stringResource(R.string.timeline_empty),
    ) {
        TopLine(onAccount)
        if (vm.startsToday && vm.memories.isNotEmpty()) {
            OnThisDay(vm.memories) { memory -> app.open(memory.items, memory.items.first()) }
        }
    }
}

/** The timeline starting at one day, on its own screen (from a picture's info). */
@Composable
fun DayScreen(date: LocalDate) {
    val app = LocalApp.current
    val vm: TimelineVm = viewModel(key = "day-$date") { TimelineVm(app.api, loadedForVersion = app.privateVersion, day = date) }
    val selection = remember { Selection() }
    val gridState = rememberLazyGridState()
    SelectionScaffold(selection, vm.items(app.deleted)) { bottom ->
        // The title stays: the list opens at the day, with later pictures above it
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = app.back) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = glimpse.text)
                }
                Text(
                    if (vm.before == dayEnd(date)) longDate(date.atStartOfDay()) else stringResource(R.string.tab_timeline),
                    style = MaterialTheme.typography.headlineSmall,
                    color = glimpse.text,
                    maxLines = 1,
                )
                SensitiveShield()
            }
            TimelineGrid(
                vm = vm,
                selection = selection,
                gridState = gridState,
                bottomPadding = bottom,
                columnsKey = "day",
                empty = stringResource(R.string.timeline_empty),
            ) {}
        }
    }
}

@Composable
private fun TopLine(onAccount: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Glimpse", style = MaterialTheme.typography.displaySmall, color = glimpse.text)
        SensitiveShield()
        Spacer(Modifier.weight(1f))
        AsyncImage(
            model = "${app.api.account.server}/index.php/avatar/${android.net.Uri.encode(app.api.userId)}/96",
            contentDescription = stringResource(R.string.account),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .padding(8.dp)
                .size(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(glimpse.raised)
                .clickable(onClick = onAccount).photoBlur(),
        )
    }
}

/** Earlier years on today's date, as tall cards. */
@Composable
private fun OnThisDay(memories: List<Memory>, onOpen: (Memory) -> Unit) {
    val app = LocalApp.current
    val thisYear = LocalDate.now().year
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
    ) {
        items(memories, key = { it.year }) { memory ->
            val ago = thisYear - memory.year
            Box(
                Modifier
                    .width(124.dp)
                    .height(168.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(glimpse.raised)
                    .clickable { onOpen(memory) },
            ) {
                AsyncImage(
                    model = app.api.thumbnailUrl(memory.items.first()),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().photoBlur(),
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f))),
                )
                Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                    Text(
                        memory.year.toString(),
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White,
                    )
                    Text(
                        pluralStringResource(R.plurals.years_ago, ago, ago),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}
