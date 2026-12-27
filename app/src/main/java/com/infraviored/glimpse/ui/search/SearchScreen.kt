package com.infraviored.glimpse.ui.search

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.infraviored.glimpse.R
import com.infraviored.glimpse.data.Api
import com.infraviored.glimpse.data.Person
import com.infraviored.glimpse.data.Place
import com.infraviored.glimpse.data.SearchFilters
import com.infraviored.glimpse.data.Tag
import com.infraviored.glimpse.ui.SensitiveShield
import com.infraviored.glimpse.ui.photoBlur
import com.infraviored.glimpse.ui.LocalApp
import com.infraviored.glimpse.ui.Paged
import com.infraviored.glimpse.ui.Section
import com.infraviored.glimpse.ui.components.LensMark
import com.infraviored.glimpse.ui.components.PhotoGrid
import com.infraviored.glimpse.ui.components.QuietButton
import com.infraviored.glimpse.ui.components.Selection
import com.infraviored.glimpse.ui.rememberPhotoActions
import com.infraviored.glimpse.ui.components.DockAction
import com.infraviored.glimpse.ui.components.SelectionScaffold
import com.infraviored.glimpse.ui.loadInto
import com.infraviored.glimpse.ui.theme.glimpse
import kotlinx.coroutines.Job

/** Kinds of media the results can be narrowed to; the value is Glimpse's "type". */
enum class Kind(val value: String, val label: Int) {
    All("", R.string.kind_all),
    Photos("IMAGE", R.string.kind_photos),
    Videos("VIDEO", R.string.kind_videos),
}

class SearchVm(
    private val api: Api,
    private val context: Context,
    q: String,
    personId: String,
    val similar: String,
    var loadedForVersion: Int = 0,
) : ViewModel() {
    var query by mutableStateOf(q)
    /** The query the results are for (typing alone does not search). */
    var submitted by mutableStateOf(q)
        private set
    var person by mutableStateOf<Person?>(null)
    var tag by mutableStateOf<Tag?>(null)
    var kind by mutableStateOf(Kind.All)
    var filters by mutableStateOf(SearchFilters())
        private set
    /** Null until /api/places has answered */
    var places by mutableStateOf<List<Place>?>(null)
        private set
    var placesError by mutableStateOf<String?>(null)
        private set
    /** The server has no /api/places: it is older than these filters */
    var olderServer by mutableStateOf(false)
        private set
    var years by mutableStateOf<List<Int>>(emptyList())
        private set
    private var placesJob: Job? = null
    var people by mutableStateOf<List<Person>>(emptyList())
        private set
    var tags by mutableStateOf<List<Tag>>(emptyList())
        private set
    var recent by mutableStateOf(loadRecent())
        private set
    private val initialPerson = personId

    val paged = Paged(viewModelScope) { page, seen ->
        api.search(q = submitted, page = page, person = person?.id.orEmpty(), type = kind.value, similar = similar, tag = tag?.id?.toString().orEmpty(), seen = seen, filters = filters)
    }

    val active: Boolean get() = submitted.isNotBlank() || person != null || tag != null || similar.isNotEmpty() || filters.any

    init {
        viewModelScope.loadInto({}, { api.people() }) { result ->
            people = result.people.filter { it.name.isNotBlank() && !it.hidden }.sortedByDescending { it.count }
            if (initialPerson.isNotEmpty()) {
                person = result.people.firstOrNull { it.id == initialPerson }
                run()
            }
        }
        viewModelScope.loadInto({}, { api.tags() }) { tags = it }
        loadPlaces()
        if (active) run()
    }

    fun submit(text: String = query) {
        query = text
        submitted = text.trim()
        if (submitted.isNotEmpty()) remember(submitted)
        run()
    }

    /** A new list for what is chosen now; with nothing chosen, none (a running request is dropped). */
    fun run() {
        if (active) paged.reload() else paged.reset()
    }

    fun change(changed: SearchFilters) {
        if (changed == filters) return
        filters = changed
        run()
    }

    fun removeFilters() {
        kind = Kind.All
        person = null
        tag = null
        filters = SearchFilters()
        run()
    }

    fun loadPlaces() {
        if (placesJob?.isActive == true) return
        placesError = null
        placesJob = viewModelScope.loadInto({ placesError = it }, { api.places() }) { result ->
            if (result == null) {
                olderServer = true
                change(SearchFilters())
            } else {
                olderServer = false
                places = result
            }
        }
    }

    /** The years there are pictures of, for the date choices; this and last year work without. */
    fun loadYears() {
        if (years.isNotEmpty()) return
        viewModelScope.loadInto({}, { api.timeline(1, null).years.orEmpty() }) { years = it }
    }

    private fun prefs() = context.getSharedPreferences("search", Context.MODE_PRIVATE)
    private fun loadRecent(): List<String> = prefs().getString("recent", "").orEmpty().split('\n').filter { it.isNotBlank() }
    private fun remember(q: String) {
        recent = (listOf(q) + recent.filterNot { it.equals(q, ignoreCase = true) }).take(8)
        prefs().edit().putString("recent", recent.joinToString("\n")).apply()
    }
    fun forget(q: String) {
        recent = recent - q
        prefs().edit().putString("recent", recent.joinToString("\n")).apply()
    }
}

/**
 * The open lens: one big field for what should be in the picture, people and earlier
 * searches below it. Results replace the suggestions as a grid, best match first.
 */
@Composable
fun SearchScreen(q: String, personId: String, similar: String, label: String) {
    val app = LocalApp.current
    val context = LocalContext.current
    val vm: SearchVm = viewModel(key = "search-$q-$personId-$similar") {
        SearchVm(app.api, context.applicationContext, q, personId, similar, loadedForVersion = app.privateVersion)
    }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val selection = remember { Selection() }
    val gridState = rememberLazyGridState()
    val privateVersion = app.privateVersion
    LaunchedEffect(privateVersion) {
        if (privateVersion != vm.loadedForVersion) {
            vm.loadedForVersion = privateVersion
            vm.loadPlaces()
            vm.run()
        }
    }
    val items = vm.paged.items.filterNot { it.fileId in app.deleted }
    val sections = remember(items) { if (items.isEmpty()) emptyList() else listOf(Section("results", "", items)) }

    LaunchedEffect(Unit) { if (!vm.active) focus.requestFocus() }
    LaunchedEffect(Unit) { if (!vm.active) app.api.warmUp() }

    // The words the results are ranked by (a person the server recognised in them taken out)
    // (ranked by colour too, they are not the words' results)
    val term = if (similar.isEmpty() && vm.filters.color.isEmpty()) (vm.paged.lastPage?.person?.rest ?: vm.submitted).trim() else ""
    val actions = rememberPhotoActions()
    val single = items.singleOrNull { it.fileId in selection.ids }?.takeIf { selection.ids.size == 1 }
    val extra = if (app.sensitive != null && term.isNotEmpty()) {
        listOf(
            DockAction(
                com.infraviored.glimpse.ui.SensitiveIcon,
                stringResource(R.string.sensitive_up_to_here),
                subtitle = if (single == null) stringResource(R.string.sensitive_up_to_here_one) else null,
                enabled = single != null,
            ) { single?.let { actions.sensitiveUpToHere(term, it, items) { selection.clear() } } },
        )
    } else {
        emptyList()
    }
    SelectionScaffold(selection, items, extra) { bottom ->
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            // The field
            Row(
                Modifier
                    .padding(start = 4.dp, end = 12.dp, top = 8.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = app.back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = glimpse.text) }
                if (similar.isNotEmpty()) {
                    Text(stringResource(R.string.search_similar_to, label), style = MaterialTheme.typography.headlineSmall, color = glimpse.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    SensitiveShield()
                } else {
                    Row(
                        Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(27.dp))
                            .background(glimpse.raised)
                            .border(1.dp, glimpse.line, RoundedCornerShape(27.dp))
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LensMark(Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Box(Modifier.weight(1f)) {
                            if (vm.query.isEmpty()) Text(stringResource(R.string.lens_hint), color = glimpse.muted, style = MaterialTheme.typography.bodyLarge)
                            BasicTextField(
                                value = vm.query,
                                onValueChange = { vm.query = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = glimpse.text),
                                cursorBrush = SolidColor(glimpse.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { vm.submit(); focusManager.clearFocus() }),
                                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                            )
                        }
                        if (vm.query.isNotEmpty()) {
                            Icon(
                                Icons.Outlined.Close,
                                stringResource(R.string.search_clear),
                                tint = glimpse.muted,
                                modifier = Modifier.size(22.dp).clip(CircleShape).clickable { vm.query = ""; focus.requestFocus() },
                            )
                        }
                        SensitiveShield()
                    }
                }
            }

            FilterRow(vm)

            if (!vm.active) {
                Suggestions(vm, onPick = { focusManager.clearFocus() })
            } else {
                Box(Modifier.weight(1f)) {
                    PhotoGrid(
                        sections = sections,
                        selection = selection,
                        onOpen = { app.open(items, it, vm.paged, gridKey = "search") },
                        state = gridState,
                        loading = vm.paged.loading,
                        error = vm.paged.error,
                        onRetry = { vm.paged.loadMore() },
                        hasMore = vm.paged.hasMore,
                        onLoadMore = { vm.paged.loadMore() },
                        contentPadding = PaddingValues(bottom = bottom),
                        columnsKey = "search",
                        gridKey = "search",
                        headerCount = 0,
                    ) {
                        if (vm.paged.loaded && items.isEmpty() && !vm.paged.loading) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column(Modifier.padding(24.dp)) {
                                    Text(stringResource(R.string.search_nothing), style = MaterialTheme.typography.titleLarge, color = glimpse.text)
                                    Spacer(Modifier.height(6.dp))
                                    val names = activeFilterNames(vm)
                                    if (names.isEmpty()) {
                                        Text(stringResource(R.string.search_nothing_hint), color = glimpse.muted)
                                    } else {
                                        Text(stringResource(R.string.search_nothing_filters, names.joinToString(", ")), color = glimpse.muted)
                                        Spacer(Modifier.height(14.dp))
                                        QuietButton(stringResource(R.string.filter_remove_all), { vm.removeFilters() })
                                    }
                                    // Filtered pages can be empty while older ones still have something
                                    if (vm.paged.hasMore) TextButton(onClick = { vm.paged.loadMore() }) { Text(stringResource(R.string.search_further)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Suggestions(vm: SearchVm, onPick: () -> Unit) {
    val app = LocalApp.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        if (vm.people.isNotEmpty()) {
            SectionTitle(stringResource(R.string.tab_people))
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(vm.people.take(24), key = { it.id }) { p ->
                    Column(
                        Modifier.width(76.dp).clip(RoundedCornerShape(14.dp)).clickable { vm.person = p; onPick(); vm.run() }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AsyncImage(
                            model = app.api.faceUrl(p.id),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(60.dp).clip(CircleShape).background(glimpse.raised).photoBlur(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(p.name, style = MaterialTheme.typography.bodySmall, color = glimpse.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (vm.recent.isNotEmpty()) {
            SectionTitle(stringResource(R.string.search_recent))
            vm.recent.forEach { q ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(); vm.submit(q) }.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.History, null, tint = glimpse.muted, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(q, color = glimpse.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Icon(
                        Icons.Outlined.Close,
                        stringResource(R.string.search_forget),
                        tint = glimpse.muted,
                        modifier = Modifier.size(20.dp).clip(CircleShape).clickable { vm.forget(q) },
                    )
                }
            }
        }
        if (vm.tags.isNotEmpty()) {
            SectionTitle(stringResource(R.string.search_tags))
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                vm.tags.forEach { t -> Chip("#${t.name}", selected = false) { vm.tag = t; onPick(); vm.run() } }
            }
        }
        if (vm.people.isEmpty() && vm.recent.isEmpty()) {
            Text(
                stringResource(R.string.search_intro),
                color = glimpse.muted,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, color = glimpse.text, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 10.dp))
}

@Composable
fun Chip(label: String, selected: Boolean, onClear: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) glimpse.accent else glimpse.raised)
            .clickable(onClick = onClear ?: onClick)
            .padding(start = 14.dp, end = if (onClear != null) 8.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) com.infraviored.glimpse.ui.theme.Palette.Night else glimpse.text)
        if (onClear != null) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.Close, stringResource(R.string.search_clear), tint = com.infraviored.glimpse.ui.theme.Palette.Night, modifier = Modifier.size(16.dp))
        }
    }
}

