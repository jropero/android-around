package uk.co.ekult.around

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The way to the names. Nothing of them is told while names are hidden. */
@Composable
fun NamesRow(onClick: () -> Unit) {
    val book by NetNames.book.collectAsStateWithLifecycle()
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val last = book.chosen.firstOrNull()
    OpenRow("network names", listOf(Say(if (hidden || last == null) "what people call their Wi-Fi" else "${book.chosen.size}, the last new one: ${last.name}", quiet = true)), onClick = onClick)
}

/** The way to the map of the open ones. */
@Composable
fun OpenWifiRow(onClick: () -> Unit) {
    val book by NetNames.book.collectAsStateWithLifecycle()
    OpenRow("open Wi-Fi", listOf(Say("${book.open.size} without a password, on a map", quiet = true)), onClick = onClick)
}

/** Networks without a password: those in the air now, and all on a map. */
@Composable
fun OpenWifiScreen(now: Around, onOpen: (String) -> Unit) = Page {
    val book by NetNames.book.collectAsStateWithLifecycle()
    val hidden by Hide.on.collectAsStateWithLifecycle()
    Title("open Wi-Fi")
    if (hidden) {
        Body("Names are hidden now. The menu of the first page shows them again.")
        return@Page
    }
    Small("Anybody can join these without a password. Many then show a page with conditions or a login: that cannot be heard. Others near can read what an app does not encrypt itself.")
    val near = remember(now.points) { now.points.filter { it.isOpen && nameKindOf(nameIn(it)) != NameKind.FACTORY }.groupBy(::nameIn).filterKeys { it.isNotEmpty() }.mapValues { one -> one.value.maxOf { it.level } }.toList().sortedByDescending { it.second } }
    Heading("in the air now")
    if (near.isEmpty()) Small("None.")
    near.forEach { (name, level) -> NameLine(name, nameKindOf(name), "$level dBm", nearness(level)) { onOpen(name) } }
    Heading("where")
    val spots = remember(book) { book.open.flatMap { one -> one.called.spots.filter { it.open }.map { one to it.place } } }
    val marks = remember(spots) { spots.mapIndexed { i, (_, place) -> Mark(i.toLong(), "", place) } }
    var under by remember(spots) { mutableStateOf<List<Long>?>(null) }
    if (marks.isEmpty()) Small("GPS did not know the place of any yet.")
    else PlacesMap(marks, null, hidden) { under = it }
    val there = under?.mapNotNull { spots.getOrNull(it.toInt())?.first }?.distinctBy { it.name }
    if (there.isNullOrEmpty()) Small(if (there == null) "Tap a dot to see what is there. Zoom in where they are close together." else "Nothing there.", Metro.Strong)
    else Column {
        Heading(if (there.size == 1) "there" else "there: ${there.size}")
        there.forEach { one -> NameLine(one.name, one.kind, shortDay(one), one.called.details) { onOpen(one.name) } }
    }
    Column {
        Heading("all ${book.open.size}")
        book.open.forEach { one ->
            val places = one.called.spots.count { it.open }
            NameLine(one.name, one.kind, shortDay(one), if (places == 0) "no position" else if (places == 1) "" else "$places places") { onOpen(one.name) }
        }
    }
}

private enum class Order(val label: String) { NEWEST("newest first"), LETTER("A to Z"), COUNTRY("by country"), BRAND("by brand") }

/** What people call their networks: those in the air now, and all, the newest first, from A to Z, by country or by brand. [around]: as it is now. */
@Composable
fun NamesScreen(around: Around, onMap: () -> Unit, onOpen: (String) -> Unit) {
    val book by NetNames.book.collectAsStateWithLifecycle()
    val reading by NetNames.reading.collectAsStateWithLifecycle()
    val hidden by Hide.on.collectAsStateWithLifecycle()
    if (hidden) return Page {
        Title("network names")
        Body("Names are hidden now. The menu of the first page shows them again.")
    }
    val now = remember(around.points) { namesIn(around.points.sortedByDescending { it.level }).map { it to nameKindOf(it) }.filter { it.second != NameKind.FACTORY } }
    var order by rememberSaveable { mutableStateOf(Order.NEWEST) }
    // The country or the brand whose names are shown.
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var market by rememberSaveable { mutableStateOf<Market?>(null) }
    val chosen = remember(book, market) { book.chosen.filter { market == null || it.called.market == market } }
    val near = now.filter { (name, _) -> market == null || book.names[name]?.market == market }
    val accordion = order == Order.COUNTRY || order == Order.BRAND
    // The day, the letter, the country or the brand, its names, and what stands behind each: the time or the day.
    val groups = remember(chosen, order) {
        when (order) {
            Order.LETTER -> byLetter(chosen).map { (letter, names) -> letter to names.map { it to shortDay(it) } }
            Order.COUNTRY -> byCountry(chosen).map { (country, names) -> country to names.map { it to shortDay(it) } }
            Order.BRAND -> byBrand(chosen).map { (brand, names) -> brand to names.map { it to shortDay(it) } }
            Order.NEWEST -> chosen.groupBy { Kept(it.called.first, 0, 0).day }.values.map { names -> "new on ${dayText(names.first())}: ${names.size}" to names.map { it to timeText(it) } }
        }
    }
    // The long list above it may be gone: the one that was tapped stays in sight.
    val list = rememberLazyListState()
    var touched by remember { mutableIntStateOf(Int.MAX_VALUE) }
    LaunchedEffect(opened) { if (list.firstVisibleItemIndex > touched) list.scrollToItem(touched) }
    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding(), list, contentPadding = PaddingValues(GUTTER, 16.dp)) {
        item {
            Column(Modifier.padding(bottom = 18.dp), Arrangement.spacedBy(12.dp)) {
                Title("network names")
                if (reading > 1) Small("Reading $reading older scans. The list still grows.", Metro.Strong)
                Small("Names that somebody chose, ${book.chosen.size} until now. ${book.names.size - book.chosen.size} that came with the box are left out. In colour: perhaps a joke.")
                OpenWifiRow(onMap)
                Column {
                    Order.entries.forEach { one -> RadioRow(one.label, order == one) { order = one } }
                }
                MarketRow(market) { market = it }
                if (market != null) Small("${chosen.size} names. ${if (market == Market.UNCLEAR) "Their brand sells to both, such as Ubiquiti, or is not known." else "By whom their brand mostly sells to, not by who uses it: a shop can have a box for homes."}")
                if (order == Order.COUNTRY) Small("The country that a box is set to: its rules say which channels it may use, and how strongly it may send. Often it is only what its maker or provider set, not where its owner comes from. Tap one for its names.")
                Heading("in the air now")
                if (near.isEmpty()) Small(if (market == null) "None that somebody chose." else "None of these.")
            }
        }
        items(near, { "now " + it.first }) { (name, kind) -> NameLine(name, kind, if (book.names[name] == null) "new" else "", book.names[name]?.details.orEmpty()) { onOpen(name) } }
        groups.forEachIndexed { i, (label, names) ->
            if (!accordion) {
                item(key = "group $label") { Box(Modifier.padding(top = 18.dp)) { Heading(label) } }
                items(names, { "$label " + it.first.name }) { (one, says) -> NameLine(one.name, one.kind, says, one.called.details) { onOpen(one.name) } }
                return@forEachIndexed
            }
            val isOpen = opened == label
            // It stays at the top while its names pass, so that it can be closed from anywhere.
            stickyHeader(key = "group $label") {
                GroupRow(label, names.size, isOpen) {
                    touched = 1 + near.size + i
                    opened = if (isOpen) null else label
                }
            }
            if (isOpen) items(names, { "$label " + it.first.name }) { (one, says) ->
                NameLine(one.name, one.kind, says, one.called.details, Modifier.animateItem().background(Metro.Bar).padding(horizontal = 12.dp)) { onOpen(one.name) }
            }
        }
    }
}

/** One of an accordion: a tap opens it, and closes the one that was open. */
@Composable
private fun GroupRow(label: String, count: Int, isOpen: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(label = if (isOpen) "close" else "show its names", onClick = onClick)
        .background(if (isOpen) Metro.Bar else Metro.Paper).heightIn(min = 56.dp).padding(horizontal = if (isOpen) 12.dp else 0.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f), fontSize = 24.sp, lineHeight = 30.sp, color = if (isOpen) Metro.Head else Metro.Ink)
    Text("$count", fontSize = 20.sp, color = Metro.Muted)
    Text(if (isOpen) "−" else "+", Modifier.width(24.dp), fontSize = 28.sp, color = Metro.Muted, textAlign = TextAlign.Center)
}

private fun dayText(one: Named) = Kept(one.called.first, 0, 0).whenText.substringBeforeLast(", ")
/** Without the day of the week. */
private fun shortDay(one: Named) = dayText(one).substringAfter(" ")
private fun timeText(one: Named) = Kept(one.called.first, 0, 0).whenText.substringAfterLast(", ")

/** All, or only the brands for companies or for homes. */
@Composable
private fun MarketRow(chosen: Market?, onChoose: (Market?) -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(22.dp)) {
    (listOf(null) + Market.entries).forEach { one ->
        Box(Modifier.selectable(chosen == one, role = Role.RadioButton) { onChoose(one) }.heightIn(min = 48.dp), Alignment.Center) {
            Text(one?.label ?: "all", fontSize = 20.sp, color = if (chosen == one) Metro.Head else Metro.Muted)
        }
    }
}

/** In one line: the name, its Wi-Fi and brand, and when. A long name is cut: its page has all of it. */
@Composable
private fun NameLine(name: String, kind: NameKind, says: String, details: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(onClick = onClick).then(modifier).heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Text(
        name, Modifier.weight(1f), fontSize = 18.sp, lineHeight = 23.sp, color = if (kind == NameKind.PLAYFUL) Metro.Strong else Metro.Ink,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    if (details.isNotEmpty()) Text(details, Modifier.widthIn(max = 150.dp), fontSize = 14.sp, color = Metro.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (says.isNotEmpty()) Text(says, fontSize = 14.sp, color = Metro.Muted, maxLines = 1)
}

/** The scan that heard it best, and a place for it if GPS knew none in any scan. */
private class BestScan(val around: Around, val at: Long, val place: Place?)

/** All that is known of a name: where it was heard, and its boxes, as heard now or else in the scan that heard it best. */
@Composable
fun NamePage(name: String, now: Around, from: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val book by NetNames.book.collectAsStateWithLifecycle()
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val called = book.names[name]
    val best by produceState<BestScan?>(null, called?.best) {
        val at = called?.best ?: return@produceState
        value = withContext(Dispatchers.IO) {
            val scan = Recordings.read(context, at, log = false) ?: History.read(context, at, log = false) ?: return@withContext null
            val strongest = scan.points.filter { nameIn(it) == name }.maxByOrNull { it.level }
            BestScan(
                Around(at = scan.length, points = scan.points, recorded = true), at,
                if (called.spots.isEmpty() && strongest != null) Whereabouts.placeIn(context, scan, strongest.levels) else null,
            )
        }
    }
    Page {
        Crumbs(from to onBack)
        if (hidden) {
            Title("network")
            Body("Names are hidden now. The menu of the first page shows them again.")
            return@Page
        }
        Title(name)
        if (called != null) {
            if (called.details.isNotEmpty()) Body(called.details)
            when (called.market) {
                Market.BUSINESS -> Small("${called.brand} sells mostly to companies.")
                Market.HOME -> Small("${called.brand} boxes are mostly found in homes.")
                Market.UNCLEAR -> Unit
            }
            Small("First heard on ${Kept(called.first, 0, 0).whenText}, last on ${Kept(called.last, 0, 0).whenText}, in ${if (called.scans == 1) "1 scan" else "${called.scans} scans"}.")
            called.brand?.let { SearchBlock("$it Wi-Fi") }
            Heading("where")
            val about = best?.takeIf { called.spots.isEmpty() }?.let { scan -> scan.place?.let { HeardAt(scan.at, called.level, it) } }
            val spots = called.spots.ifEmpty { listOfNotNull(about) }
            if (about != null) Body("Not its exact place: GPS did not know it when this was heard. This is the closest that is known, within about ${about.place.accuracy} m.", warning = true)
            // No map without any place (the user's wish).
            if (spots.isEmpty()) Small("GPS did not know the place when it was heard.")
            else PlacesMap(spots.mapIndexed { i, one -> Mark(one.at, "${i + 1}", one.place) }, null, hidden)
            spots.forEachIndexed { i, one ->
                Column {
                    Body("${i + 1}: ${Kept(one.at, 0, 0).whenText}")
                    Small("${if (one.place.about) "about " else ""}${one.place.text}, within ${one.place.accuracy} m, heard with ${one.level} dBm${if (one.open) ", without a password" else ""}")
                }
            }
            if (spots.size > 1) Small("Places at least $SAME_PLACE_METRES m apart, where it was heard best first. The same name can belong to others.")
        }
        val live = now.points.any { nameIn(it) == name }
        val around = if (live) now else best?.around ?: return@Page
        val all = remember(around.points) { routersOf(around.points) }
        val own = remember(all) { all.filter { box -> box.points.any { nameIn(it) == name } } }
        if (own.isEmpty()) return@Page
        var chosen by rememberSaveable { mutableStateOf<String?>(null) }
        val box = own.find { one -> one.points.any { it.bssid == chosen } } ?: own.first()
        Heading(if (own.size == 1) "its box" else "its ${own.size} boxes")
        Small(if (live) "As heard now." else "As heard in the scan that heard it best, on ${Kept(best?.at ?: 0, 0, 0).whenText}.")
        if (own.size > 1) Column {
            own.forEachIndexed { i, one -> RadioRow("${i + 1}: ${one.nearest.level} dBm, ${one.points.map { it.band }.distinct().sorted().joinToString(" and ")}", one == box) { chosen = one.id } }
        }
        (box.names - name).takeIf { it.isNotEmpty() }?.let { Body("It also sends ${it.joinToString()}.") }
        RouterDetails(box, around, all)
    }
}
