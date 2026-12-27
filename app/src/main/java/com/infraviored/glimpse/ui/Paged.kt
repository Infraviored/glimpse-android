package com.infraviored.glimpse.ui

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.infraviored.glimpse.data.Item
import com.infraviored.glimpse.data.Page
import com.infraviored.glimpse.data.errorText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What the viewer pages through: grows at the end and, with [newer], at the front too. */
interface ViewerSource {
    val items: List<Item>
    val loading: Boolean
    val error: String?
    val hasMore: Boolean
    fun loadMore()

    /** Loads the pictures in front of [items]; null when the list starts at its first picture. */
    val newer: Paged? get() = null

    /** The viewer shows everything in [items] now: the grid below has to know them on return. */
    fun shown() {}
}

/**
 * A list Glimpse hands out page by page (timeline, search results, a person's pictures).
 * A reload drops a request still running, so an old answer is never appended to a new list.
 */
class Paged(
    private val scope: CoroutineScope,
    /** [seen]: results already in the list; with a filter set (tag, only sensitive) the server stops once it has them all */
    private val fetch: suspend (page: Int, seen: Int) -> Page,
) : ViewerSource {
    override var items by mutableStateOf<List<Item>>(emptyList())
        private set
    override var loading by mutableStateOf(false)
        private set
    override var error by mutableStateOf<String?>(null)
        private set
    /** Whether the first page has arrived (an empty list before that is not "no results"). */
    var loaded by mutableStateOf(false)
        private set
    var lastPage by mutableStateOf<Page?>(null)
        private set

    private var next: Int? = 1
    private var job: Job? = null
    /** Counts the reloads: a request dropped by one may still end later, with an error of its own. */
    private var generation = 0

    override val hasMore: Boolean get() = next != null

    override fun loadMore() {
        val page = next ?: return
        if (job?.isActive == true) return
        val mine = generation
        job = scope.launch {
            loading = true
            error = null
            val started = System.currentTimeMillis()
            Log.d(TAG, "load page $page (have ${items.size})")
            try {
                // The server filters pages by what this user may see; a few empty ones in a
                // row are skipped here so the list does not stall without saying why
                var result = fetch(page, items.size)
                var empty = 0
                while (result.items.isEmpty() && result.nextPage != null && ++empty < EMPTY_PAGES) {
                    result = fetch(result.nextPage!!, items.size)
                }
                if (mine != generation) return@launch
                // A video can come again on a later page, found by another of its stills; the
                // grid needs every file once (a key twice crashes it)
                val shown = items.mapTo(HashSet()) { it.fileId }
                items = items + result.items.filter { shown.add(it.fileId) }
                next = result.nextPage
                lastPage = result
                loaded = true
                Log.d(TAG, "page $page: ${result.items.size} items, next ${result.nextPage}, ${System.currentTimeMillis() - started} ms")
            } catch (e: CancellationException) {
                Log.d(TAG, "page $page dropped after ${System.currentTimeMillis() - started} ms")
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "page $page failed after ${System.currentTimeMillis() - started} ms", e)
                if (mine == generation) error = errorText(e)
            } finally {
                if (mine == generation) loading = false
            }
        }
    }

    fun reload() {
        reset()
        loadMore()
    }

    /** Empty again, nothing asked yet. */
    fun reset() {
        generation++
        job?.cancel()
        job = null
        items = emptyList()
        next = 1
        loaded = false
        loading = false
        error = null
    }

    /** Pictures that left this list (deleted). */
    fun remove(fileIds: Set<Long>) {
        items = items.filterNot { it.fileId in fileIds }
    }
}

private const val EMPTY_PAGES = 5
private const val TAG = "Glimpse"

/** Load something once, with the same error handling. */
fun <T> CoroutineScope.loadInto(onError: (String) -> Unit, block: suspend () -> T, onResult: (T) -> Unit): Job = launch {
    try {
        onResult(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onError(errorText(e))
    }
}
