package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private const val MOST_MAKERS = 20
private val DATE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

fun countText(count: Int): String = "%,d".format(Locale.UK, count)
fun timeText(minutes: Long) = if (minutes < 120) "$minutes minutes" else "%.1f hours".format(Locale.UK, minutes / 60.0)

/** Two tiles of the same height. */
@Composable
fun Pair2(left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
    left(Modifier.weight(1f).fillMaxHeight())
    right(Modifier.weight(1f).fillMaxHeight())
}

/** One bar for each part, under its name; the value stands next to it, so nothing has to be measured by eye. */
@Composable
private fun Bars(parts: List<Part>, label: (String) -> String = { it }, onTap: ((Part) -> Unit)? = null) {
    val most = parts.maxOfOrNull { it.percent } ?: return
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        parts.forEach { part ->
            val name = label(part.key)
            Column(
                Modifier.fillMaxWidth().then(if (onTap == null) Modifier else Modifier.tap { onTap(part) }).semantics(mergeDescendants = true) {},
                Arrangement.spacedBy(5.dp),
            ) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                    Text(name, Modifier.weight(1f), fontSize = 18.sp, lineHeight = 23.sp)
                    Text(percentText(part.percent), fontSize = 18.sp, lineHeight = 23.sp, color = Metro.Muted)
                }
                Box(Modifier.fillMaxWidth((part.percent / most).toFloat().coerceIn(0.01f, 1f)).height(8.dp).background(Metro.Cobalt))
            }
        }
    }
}

/** Upright bars over time. At first the tallest is chosen, or the [newest]. A tap says what one of them is; without a value there is a gap and no bar. */
@Composable
fun Columns(values: List<Double?>, says: (Int) -> String, about: String, labels: List<Pair<Int, String>> = emptyList(), newest: Boolean = false) {
    if (values.all { it == null }) return
    var chosen by rememberSaveable(values.size) { mutableStateOf(if (newest) values.lastIndex else values.indices.filter { values[it] != null }.maxByOrNull { values[it]!! } ?: 0) }
    val most = values.maxOf { it ?: 0.0 }.coerceAtLeast(0.1)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (values.getOrNull(chosen) == null) "no scan then" else says(chosen), fontSize = 18.sp, lineHeight = 23.sp, color = Metro.Strong)
        // Few bars would be too wide.
        val slots = values.size.coerceAtLeast(7)
        Canvas(
            Modifier.fillMaxWidth().height(140.dp)
                .semantics { contentDescription = "$about: " + values.indices.filter { values[it] != null }.joinToString("; ", transform = says) }
                .pointerInput(values) { detectTapGestures { chosen = (it.x / size.width * slots).toInt().coerceIn(0, values.lastIndex) } },
        ) {
            val step = size.width / slots
            val gap = 2.dp.toPx().coerceAtMost(step / 3)
            drawRect(Metro.Faint, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
            values.forEachIndexed { i, value ->
                if (i == chosen) drawRect(Metro.Bar, Offset(i * step, 0f), Size(step, size.height))
                if (value != null) {
                    val height = (size.height * value / most).toFloat().coerceAtLeast(2.dp.toPx())
                    drawRect(if (i == chosen) Metro.Strong else Metro.Cobalt, Offset(i * step + gap / 2, size.height - height), Size(step - gap, height))
                }
            }
        }
        if (labels.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, (at, text) ->
                val end = labels.getOrNull(i + 1)?.first ?: slots
                Text(text, Modifier.weight((end - at).toFloat()), fontSize = 14.sp, color = Metro.Muted, maxLines = 1)
            }
        }
    }
}

/** The first page of the section. */
@Composable
fun CollectionScreen(album: Album, onLast: (Haul) -> Unit, open: (String) -> Unit) = Page {
    val reading by Collection.reading.collectAsStateWithLifecycle()
    Title("collection")
    if (reading > 0) Small("Reading $reading older scans. The numbers still grow.", Metro.Strong)
    val rare = album.caught.count { it.grade >= Grade.RARE }
    Pair2(
        { Tile("types caught", "${album.caught.size}", it, detail = "of ${SPECIES.size}") },
        { Tile("rare or better", "$rare", it, Accent.VIOLET.color, detail = "of ${SPECIES.count { one -> one.grade >= Grade.RARE }}") },
    )
    Heading("the hunt")
    OpenRow("all types", listOf(Say("the tiles, with what is missing", quiet = true))) { open("all types") }
    OpenRow("rarest finds", listOf(Say(album.caught.maxByOrNull { it.grade }?.let { "on a map, such as ${it.name}" } ?: "none yet", quiet = true))) { open("rarest finds") }
    album.hauls.lastOrNull()?.let { last -> OpenRow("the last scan", listOf(Say("${last.whenText}, new: ${freshText(album.newIn(last.at))}", quiet = true))) { onLast(last) } }
    Heading("what it all tells")
    OpenRow("all time", listOf(Say("totals, records, and what is still out there", quiet = true))) { open("all time") }
    OpenRow("what is around", listOf(Say("kinds of devices, and how well they hide", quiet = true))) { open("what is around") }
    OpenRow("makers", listOf(Say("whose devices you hear most", quiet = true))) { open("makers") }
    OpenRow("Wi-Fi around", listOf(Say("how safe, how new and how full", quiet = true))) { open("Wi-Fi around") }
    OpenRow("through the day", listOf(Say("when it is quiet, and when it is not", quiet = true))) { open("through the day") }
    Small("All of it is worked out on this phone, and grows by itself with every scan.")
}

/** The rare ones on one map. */
@Composable
fun RarestScreen(album: Album, onOpen: (Species) -> Unit) = Page {
    val hidden by Hide.on.collectAsStateWithLifecycle()
    Title("rarest finds")
    val rare = remember(album) { album.caught.filter { it.grade >= Grade.RARE }.sortedByDescending { it.grade } }
    val perhaps = remember(album) { album.onlySeen.filter { it.grade >= Grade.RARE }.sortedByDescending { it.grade } }
    if (rare.isEmpty()) Body("Nothing rare yet that is certain.")
    else {
        val marks = remember(rare) { rare.mapIndexedNotNull { i, one -> album.of(one).firstNotNullOfOrNull { it.place.takeIf { _ -> it.sure } }?.let { Mark(i.toLong(), "${i + 1}", it) } } }
        PlacesMap(marks, null, hidden)
        rare.forEachIndexed { i, one -> OpenRow("${i + 1}: ${one.name}", listOf(Say("${one.grade.label}, first on ${album.firstOf(one)?.whenText}", quiet = true))) { onOpen(one) } }
    }
    if (perhaps.isNotEmpty()) {
        Heading("perhaps")
        Small("Only one sign speaks for each of these. They are not on the map.")
        perhaps.forEach { one -> OpenRow(one.name, listOf(Say("${one.grade.label}, first on ${album.firstOf(one)?.whenText}", quiet = true))) { onOpen(one) } }
    }
}

/** Which scans a page is about: on the way and at the usual places it is not the same. */
@Composable
private fun Chosen(album: Album, content: @Composable (Tally, Int) -> Unit) {
    var short by rememberSaveable { mutableStateOf(album.hauls.isEmpty()) }
    Column {
        RadioRow("on your way: ${album.hauls.size} scans of 10 minutes", !short) { short = false }
        RadioRow("where you usually are: ${album.shortScans} short scans", short) { short = true }
    }
    val tally = if (short) album.short else album.long
    if (tally.addresses == 0 && tally.boxes == 0) Body("No such scan yet.")
    else content(tally, if (short) album.shortScans else album.hauls.size)
}

@Composable
fun WhatScreen(album: Album) = Page {
    Title("what is around")
    Chosen(album) { tally, scans ->
        val kinds = remember(tally) { partsOf(tally.kinds) }
        kinds.firstOrNull()?.let { Body("Most of it is ${labelOf(it.key)}: ${percentText(it.percent)} of ${countText(tally.addresses)} addresses, or ${countText(tally.addresses / scans.coerceAtLeast(1))} in each scan.") }
        Bars(kinds, ::labelOf)
        Small("Each scan counts again, and a phone that changes its address counts more than once: so these are parts of what is heard, not numbers of devices.")
        Heading("do they hide?")
        val hiding = (tally.addresses - tally.named - tally.fixed).coerceAtLeast(0)
        Body("${percentText(100.0 * hiding / tally.addresses.coerceAtLeast(1))} change their address, so that nobody can follow them. The others can be recognised.")
        Bars(partsOf(mapOf("hide behind changing addresses" to hiding, "keep the same address" to tally.fixed, "say their name" to tally.named)))
    }
}

private fun labelOf(kind: String) = Kind.entries.find { it.name == kind }?.label ?: kind

@Composable
fun MakersScreen(album: Album) = Page {
    val context = LocalContext.current
    Title("makers")
    Small("A tap searches for the company on Google, in your browser.")
    Chosen(album) { tally, _ ->
        val makers = remember(tally) { partsOf(tally.makers, tally.addresses) }
        val told = tally.makers.values.sum()
        makers.firstOrNull()?.let { Body("${it.key} is heard most. There are ${makers.size} makers in all, and ${percentText(100.0 * (tally.addresses - told) / tally.addresses.coerceAtLeast(1))} of the addresses do not tell theirs.") }
        Bars(makers.take(MOST_MAKERS)) { google(context, "${it.key} company") }
        if (makers.size > MOST_MAKERS) Small("and ${makers.size - MOST_MAKERS} more, each heard less")
        Small("A company may have made only the radio or the software. Apple devices talk more than others, so they are heard more.")
    }
}

@Composable
fun WifiStatsScreen(album: Album) = Page {
    Title("Wi-Fi around")
    Chosen(album) { tally, scans ->
        val open = tally.guards[Guard.OPEN.name] ?: 0
        val old = tally.guards[Guard.OLD.name] ?: 0
        Body("${countText(tally.boxes)} boxes, ${countText(tally.boxes / scans.coerceAtLeast(1))} in each scan. " + (oneIn(open, tally.boxes)?.let { "About $it has no password." } ?: if (open == 0) "All have a password." else "Most have no password."))
        Heading("how safe")
        if (old > 0) Small("Old protection can be broken with common tools.")
        Bars(partsOf(tally.guards), { key -> Guard.entries.find { it.name == key }?.label ?: key })
        Heading("how new")
        Small("Wi-Fi 7 is the newest. Up to Wi-Fi 4 it is from before about 2014.")
        Bars(partsOf(tally.waves).sortedByDescending { it.key.takeIf { key -> key.startsWith("Wi-Fi") }.orEmpty() })
        Heading("how full")
        Small("How much the channel of a box is in use, if it tells. Crowded is more than 60% of the time.")
        Bars(Traffic.entries.mapNotNull { one -> partsOf(tally.traffic).find { it.key == one.name } }, { key -> Traffic.entries.find { it.name == key }?.label ?: key })
        if (tally.connected > 0) Body("${"%.1f".format(Locale.UK, tally.connected.toDouble() / tally.traffic.values.sum().coerceAtLeast(1))} devices are connected to a box on average.")
        Heading("on which band")
        Bars(partsOf(tally.bands))
        Small("2.4 GHz reaches further, 5 GHz is faster. This phone cannot hear 6 GHz.")
        Heading("who made the boxes")
        Bars(partsOf(tally.boxMakers, tally.boxes).take(10))
    }
}

@Composable
fun DayStatsScreen(album: Album) = Page {
    Title("through the day")
    val days = album.days
    if (days.isEmpty()) {
        Body("This comes from the short scans of the history. Switch it on, and it fills by itself.")
        return@Page
    }
    val hours = remember(album) { hoursOf(days) }
    val known = hours.withIndex().filter { it.value != null }
    val most = known.maxBy { it.value!! }
    val least = known.minBy { it.value!! }
    fun clock(hour: Int) = "$hour:00 to ${hour + 1}:00"
    fun amount(value: Double) = "%.0f".format(Locale.UK, value)
    Body("Most is heard from ${clock(most.index)}, with ${amount(most.value!!)} devices on average, and least from ${clock(least.index)}, with ${amount(least.value!!)}.")
    Heading("by hour")
    Columns(hours, { "${clock(it)}: ${amount(hours[it]!!)} devices" }, "devices in each hour", listOf(0 to "0:00", 6 to "6:00", 12 to "12:00", 18 to "18:00"))
    Small("The average of ${countText(album.shortScans)} short scans. Tap a bar. A gap means that there was no scan at that time.")
    Heading("by day of the week")
    val week = remember(album) { weekOf(days) }
    fun name(i: Int, style: TextStyle) = DayOfWeek.entries[i].getDisplayName(style, Locale.ENGLISH)
    Columns(week, { "${name(it, TextStyle.FULL)}: ${amount(week[it]!!)} devices" }, "devices on each day of the week", List(7) { it to name(it, TextStyle.SHORT) })
    val last = days.takeLast(60)
    if (last.size > 1) {
        Heading("day by day")
        Columns(last.map { it.sum.addresses.toDouble() / it.scans }, { i -> "${last[i].date.format(DATE)}: ${amount(last[i].sum.addresses.toDouble() / last[i].scans)} devices, ${scans(last[i].scans)}" }, "devices on each day")
    }
    if (days.size < 14) Small("Only ${days.size} ${if (days.size == 1) "day" else "days"} so far: with two weeks or more this says much more.")
}
