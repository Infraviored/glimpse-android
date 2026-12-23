package com.infraviored.glimpse.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.infraviored.glimpse.R
import com.infraviored.glimpse.data.yearChoices
import com.infraviored.glimpse.ui.LocalApp
import com.infraviored.glimpse.ui.components.ChoiceRow
import com.infraviored.glimpse.ui.components.GlimpseSheet
import com.infraviored.glimpse.ui.components.PillField
import com.infraviored.glimpse.ui.components.SheetTitle
import com.infraviored.glimpse.ui.count
import com.infraviored.glimpse.ui.photoBlur
import com.infraviored.glimpse.ui.theme.Palette
import com.infraviored.glimpse.ui.theme.glimpse
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/** The ten swatches, the same as on the web. */
val SEARCH_COLORS: List<Pair<String, Int>> = listOf(
    "e53935" to R.string.color_red,
    "fb8c00" to R.string.color_orange,
    "fdd835" to R.string.color_yellow,
    "43a047" to R.string.color_green,
    "00acc1" to R.string.color_turquoise,
    "1e88e5" to R.string.color_blue,
    "8e24aa" to R.string.color_purple,
    "f06292" to R.string.color_pink,
    "795548" to R.string.color_brown,
    "ffffff" to R.string.color_white,
)

private fun swatchColor(hex: String) = Color(0xFF000000L or hex.toLong(16))

private enum class FilterSheet { Person, Tag, Date, Place, Color }

/** What the date chip says, null without a date. */
@Composable
private fun dateLabel(vm: SearchVm): String? {
    val f = vm.filters
    val format = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    val after = f.after?.format(format)
    val before = f.before?.format(format)
    return f.wholeYear?.toString() ?: when {
        after != null && before != null -> if (f.after == f.before) after else "$after – $before"
        after != null -> stringResource(R.string.filter_from_date, after)
        before != null -> stringResource(R.string.filter_until_date, before)
        else -> null
    }
}

@Composable
private fun placeLabel(vm: SearchVm): String? {
    val key = vm.filters.place.ifEmpty { return null }
    return vm.places?.firstOrNull { it.key == key }?.name ?: stringResource(R.string.filter_place)
}

@Composable
private fun colorLabel(vm: SearchVm): String? =
    SEARCH_COLORS.firstOrNull { it.first == vm.filters.color }?.let { stringResource(it.second) }

/** Everything that narrows the search, in words (for the empty result). */
@Composable
fun activeFilterNames(vm: SearchVm): List<String> = listOfNotNull(
    vm.kind.takeIf { it != Kind.All }?.let { stringResource(it.label) },
    vm.person?.name,
    vm.tag?.let { "#${it.name}" },
    dateLabel(vm),
    placeLabel(vm),
    if (vm.filters.favorites) stringResource(R.string.filter_favorites) else null,
    colorLabel(vm),
)

private class RowFilter(val key: String, val set: Boolean, val pill: @Composable () -> Unit)

/** The row under the field: type, person, tag, date, place, favourites, colour. */
@Composable
fun FilterRow(vm: SearchVm) {
    var sheet by remember { mutableStateOf<FilterSheet?>(null) }
    val focusManager = LocalFocusManager.current
    fun open(which: FilterSheet) {
        focusManager.clearFocus()
        sheet = which
    }
    val date = dateLabel(vm)
    val place = placeLabel(vm)
    val color = colorLabel(vm)
    val filters = buildList<RowFilter> {
        if (vm.person != null || vm.people.isNotEmpty()) {
            add(RowFilter("person", set = vm.person != null) {
                FilterPill(
                    vm.person?.name ?: stringResource(R.string.filter_person),
                    selected = vm.person != null,
                    onClick = { open(FilterSheet.Person) },
                    onClear = vm.person?.let { { vm.person = null; vm.run() } },
                )
            })
        }
        if (vm.tag != null || vm.tags.isNotEmpty()) {
            add(RowFilter("tag", set = vm.tag != null) {
                FilterPill(
                    vm.tag?.let { "#${it.name}" } ?: stringResource(R.string.filter_tag),
                    selected = vm.tag != null,
                    onClick = { open(FilterSheet.Tag) },
                    onClear = vm.tag?.let { { vm.tag = null; vm.run() } },
                )
            })
        }
        // A Glimpse older than these filters has none of them
        if (vm.olderServer) return@buildList
        add(RowFilter("date", set = date != null) {
            FilterPill(
                date ?: stringResource(R.string.filter_date),
                selected = date != null,
                onClick = { open(FilterSheet.Date) },
                onClear = date?.let { { vm.change(vm.filters.copy(after = null, before = null)) } },
            )
        })
        if (vm.filters.place.isNotEmpty() || vm.places?.isEmpty() != true) {
            add(RowFilter("place", set = place != null) {
                FilterPill(
                    place ?: stringResource(R.string.filter_place),
                    selected = place != null,
                    onClick = { open(FilterSheet.Place) },
                    onClear = place?.let { { vm.change(vm.filters.copy(place = "")) } },
                )
            })
        }
        add(RowFilter("favorites", set = vm.filters.favorites) {
            val on = vm.filters.favorites
            FilterPill(
                stringResource(R.string.filter_favorites),
                selected = on,
                onClick = { vm.change(vm.filters.copy(favorites = !on)) },
                onClear = if (on) ({ vm.change(vm.filters.copy(favorites = false)) }) else null,
            )
        })
        add(RowFilter("color", set = color != null) {
            FilterPill(
                color ?: stringResource(R.string.filter_color),
                selected = color != null,
                swatch = vm.filters.color.takeIf { it.isNotEmpty() },
                onClick = { open(FilterSheet.Color) },
                onClear = color?.let { { vm.change(vm.filters.copy(color = "", colorWeight = com.infraviored.glimpse.data.SearchFilters.DEFAULT_WEIGHT)) } },
            )
        })
    }
    // What is set comes first, so it is never cut off at the edge
    val (set, unset) = filters.partition { it.set }
    val state = rememberLazyListState()
    LaunchedEffect(set.map { it.key }) { state.animateScrollToItem(0) }
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(set, key = { it.key }) { it.pill() }
        items(Kind.entries) { k ->
            FilterPill(stringResource(k.label), selected = vm.kind == k, onClick = { vm.kind = k; vm.run() })
        }
        items(unset, key = { it.key }) { it.pill() }
    }

    val close = { sheet = null }
    when (sheet) {
        FilterSheet.Person -> PersonSheet(vm, close)
        FilterSheet.Tag -> TagFilterSheet(vm, close)
        FilterSheet.Date -> DateSheet(vm, close)
        FilterSheet.Place -> PlaceSheet(vm, close)
        FilterSheet.Color -> ColorSheet(vm, close)
        null -> {}
    }
}

/** A Material filter chip: unset its name, set its value and an x. */
@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit, onClear: (() -> Unit)? = null, swatch: String? = null) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = swatch?.let { hex ->
            { Box(Modifier.size(16.dp).clip(CircleShape).background(swatchColor(hex)).border(1.dp, Palette.Night, CircleShape)) }
        },
        trailingIcon = onClear?.let { clear ->
            {
                Icon(
                    Icons.Outlined.Close,
                    stringResource(R.string.filter_remove_one, label),
                    modifier = Modifier.size(24.dp).clip(CircleShape).clickable(onClick = clear).padding(3.dp),
                )
            }
        },
        shape = RoundedCornerShape(18.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = glimpse.raised,
            labelColor = glimpse.text,
            selectedContainerColor = glimpse.accent,
            selectedLabelColor = Palette.Night,
            selectedLeadingIconColor = Palette.Night,
            selectedTrailingIconColor = Palette.Night,
        ),
        border = null,
        modifier = Modifier.height(36.dp),
    )
}

@Composable
private fun PersonSheet(vm: SearchVm, onDismiss: () -> Unit) {
    val app = LocalApp.current
    var typed by remember { mutableStateOf("") }
    val found = vm.people.filter { it.name.contains(typed.trim(), ignoreCase = true) }
    GlimpseSheet(onDismiss) {
        SheetTitle(stringResource(R.string.filter_person))
        PillField(typed, { typed = it }, stringResource(R.string.people_filter))
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            items(found, key = { it.id }) { p ->
                ChoiceRow(
                    p.name,
                    chosen = vm.person?.id == p.id,
                    leading = {
                        AsyncImage(
                            model = app.api.faceUrl(p.id),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp).clip(CircleShape).background(glimpse.raised).photoBlur(),
                        )
                    },
                ) { vm.person = p; vm.run(); onDismiss() }
            }
        }
    }
}

@Composable
private fun TagFilterSheet(vm: SearchVm, onDismiss: () -> Unit) {
    GlimpseSheet(onDismiss) {
        SheetTitle(stringResource(R.string.filter_tag))
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(vm.tags, key = { it.id }) { t ->
                ChoiceRow("#${t.name}", chosen = vm.tag?.id == t.id) { vm.tag = t; vm.run(); onDismiss() }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DateSheet(vm: SearchVm, onDismiss: () -> Unit) {
    val thisYear = remember { LocalDate.now().year }
    // Which end the calendar is open for: true = from, false = to
    var picking by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { vm.loadYears() }
    GlimpseSheet(onDismiss) {
        SheetTitle(stringResource(R.string.filter_date))
        FlowRow(
            Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            yearChoices(vm.years, thisYear).forEach { year ->
                val label = when (year) {
                    thisYear -> stringResource(R.string.filter_this_year)
                    thisYear - 1 -> stringResource(R.string.filter_last_year)
                    else -> year.toString()
                }
                FilterPill(label, selected = vm.filters.wholeYear == year, onClick = { vm.change(vm.filters.year(year)); onDismiss() })
            }
        }
        Spacer(Modifier.height(12.dp))
        DateField(stringResource(R.string.filter_from), vm.filters.after, onPick = { picking = true }) {
            vm.change(vm.filters.copy(after = null))
        }
        DateField(stringResource(R.string.filter_to), vm.filters.before, onPick = { picking = false }) {
            vm.change(vm.filters.copy(before = null))
        }
    }
    picking?.let { from ->
        DayPicker(stringResource(if (from) R.string.filter_from else R.string.filter_to), if (from) vm.filters.after else vm.filters.before, onDismiss = { picking = null }) { day ->
            picking = null
            vm.change(if (from) vm.filters.range(day, vm.filters.before) else vm.filters.range(vm.filters.after, day))
        }
    }
}

@Composable
private fun DateField(label: String, day: LocalDate?, onPick: () -> Unit, onClear: () -> Unit) {
    val format = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onPick).heightIn(min = 52.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = glimpse.muted, modifier = Modifier.width(72.dp))
        Text(day?.format(format) ?: "–", style = MaterialTheme.typography.titleMedium, color = glimpse.text, modifier = Modifier.weight(1f))
        if (day != null) {
            IconButton(onClick = onClear) {
                Icon(Icons.Outlined.Close, stringResource(R.string.filter_remove_one, label), tint = glimpse.muted)
            }
        }
    }
}

/** Material's calendar; it counts days as UTC midnights. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPicker(label: String, initial: LocalDate?, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initial?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        // Our own heading: Material's German one ("Ausgewähltes Datum") does not fit
        val format = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
        val chosen = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().format(format) }
        DatePicker(
            state,
            title = { Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)) },
            headline = {
                Text(
                    chosen ?: stringResource(R.string.filter_pick_day),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
                )
            },
        )
    }
}

@Composable
private fun PlaceSheet(vm: SearchVm, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { vm.loadPlaces() }
    val places = vm.places
    GlimpseSheet(onDismiss) {
        SheetTitle(stringResource(R.string.filter_place))
        PillField(typed, { typed = it }, stringResource(R.string.filter_search_places))
        Spacer(Modifier.height(8.dp))
        when {
            places != null -> {
                val found = places.filter { it.name.contains(typed.trim(), ignoreCase = true) }
                if (found.isEmpty()) Text(stringResource(R.string.filter_no_places), color = glimpse.muted, modifier = Modifier.padding(8.dp))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(found, key = { it.key }) { p ->
                        ChoiceRow(p.name, chosen = vm.filters.place == p.key, subtitle = count(p.count)) {
                            vm.change(vm.filters.copy(place = p.key))
                            onDismiss()
                        }
                    }
                }
            }
            vm.placesError != null -> Column {
                Text(stringResource(R.string.load_failed, vm.placesError.orEmpty()), color = glimpse.muted)
                TextButton(onClick = { vm.loadPlaces() }) { Text(stringResource(R.string.retry)) }
            }
            else -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp, color = glimpse.muted)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorSheet(vm: SearchVm, onDismiss: () -> Unit) {
    // Follows the finger; the search starts when it lifts
    var weight by remember(vm.filters.colorWeight) { mutableFloatStateOf(vm.filters.colorWeight.toFloat()) }
    val chosen = vm.filters.color
    GlimpseSheet(onDismiss) {
        SheetTitle(stringResource(R.string.filter_color))
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = 5,
        ) {
            SEARCH_COLORS.forEach { (hex, name) ->
                val on = hex == chosen
                val color = swatchColor(hex)
                val spoken = stringResource(name)
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .border(3.dp, if (on) glimpse.accentText else Color.Transparent, CircleShape)
                        .selectable(selected = on, role = Role.RadioButton) { vm.change(vm.filters.copy(color = hex)) }
                        .semantics { contentDescription = spoken }
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(1.dp, glimpse.muted, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    // The tick shows on every swatch, the white one too
                    if (on) Icon(Icons.Outlined.Check, null, tint = if (color.luminance() > 0.35f) Palette.Night else Color.White)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        val spoken = stringResource(R.string.filter_weight)
        Slider(
            value = weight,
            onValueChange = { weight = it },
            onValueChangeFinished = { vm.change(vm.filters.copy(colorWeight = (weight / 5).roundToInt() * 5)) },
            valueRange = 0f..100f,
            // Steps of five
            steps = 19,
            enabled = chosen.isNotEmpty(),
            colors = SliderDefaults.colors(thumbColor = glimpse.accent, activeTrackColor = glimpse.accent),
            modifier = Modifier.semantics { contentDescription = spoken },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.filter_description), style = MaterialTheme.typography.bodySmall, color = glimpse.muted)
            Text(stringResource(R.string.filter_color), style = MaterialTheme.typography.bodySmall, color = glimpse.muted)
        }
    }
}
