package uk.co.ekult.around

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun nameOf(router: Router) = router.names.firstOrNull() ?: "hidden network"

/** All about Wi-Fi in one list. [usedFirst]: the most used first, and not the nearest; the user can change it. */
@Composable
fun WifiScreen(around: Around, usedFirst: Boolean = false, onPast: () -> Unit, onOpen: (String) -> Unit) {
    var used by rememberSaveable { mutableStateOf(usedFirst) }
    val boxes = remember(around.points) { routersOf(around.points) }
    val routers = remember(boxes, used) { if (used) byUse(boxes) else boxes.sortedByDescending { it.nearest.level } }
    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding(), contentPadding = PaddingValues(GUTTER, 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { Title("networks") }
        around.wifiAt?.let { at ->
            item {
                Small("${around.points.size} access points, probably from ${boxes.size} boxes. ${around.points.count { it.hidden }} hide their name. " +
                    if (around.moment) "Heard about that moment." else if (around.recorded) "All that were heard while it listened." else "Heard ${span(around.at - at)} ago; Android allows a new look every half minute.")
            }
        } ?: item { Body("Listening…") }
        item { OpenRow("until now", listOf(Say("devices connected and how busy, in all your scans"))) { onPast() } }
        item {
            Column {
                RadioRow("the nearest first", !used) { used = false }
                RadioRow("the most used first", used) { used = true }
            }
        }
        item { Small("The light says how much of the time the channel is in use, by the box itself and by others nearby. “Others” are boxes on the same channel or overlapping it. Tap one to have its words explained.") }
        items(routers, { it.id }) { router -> RouterRow(router, around, boxes) { onOpen(router.id) } }
    }
}

/** The light of each of its bands, and how much it is in use. */
@Composable
fun BandLights(router: Router) = router.bands.forEach { (band, load) ->
    Row(Modifier.clearAndSetSemantics { contentDescription = "$band: ${load.busy}% in use, ${load.traffic.label}" }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Canvas(Modifier.size(16.dp)) { drawCircle(colorOf(load.traffic)) }
        Column {
            Text("${load.busy}%", fontSize = 18.sp, lineHeight = 21.sp)
            Text(band, fontSize = 12.sp, lineHeight = 15.sp, color = Metro.Muted)
        }
    }
}

/** A Wi-Fi box wherever one is listed: its name and lights, what matters most, and below, small, all else it tells. [all]: the boxes around it. */
@Composable
fun RouterRow(router: Router, around: Around, all: List<Router>, onClick: () -> Unit) {
    val airs = remember(router, all) { airsOf(router, neighbours(around, all)).map { it.text } }
    val facts = remember(router) { factsOf(router).joinToString(" · ") }
    val notes = remember(router) { notesOf(router).joinToString(" · ") { it.short } }
    Column(Modifier.fillMaxWidth().tap(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Text(nameOf(router), Modifier.weight(1f), fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Light, maxLines = 2, overflow = TextOverflow.Ellipsis)
            BandLights(router)
            if (router.use == null) Small("does not say\nhow busy")
        }
        // Many boxes have a name for each band: whoever looks for the other one must find it too.
        if (router.names.size > 1) Text("also called ${router.names.drop(1).joinToString()}", fontSize = 16.sp, lineHeight = 21.sp)
        if (router.inUse) Text("this phone is connected to it", fontSize = 16.sp, lineHeight = 21.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(router.guard.label, fontSize = 16.sp, lineHeight = 21.sp, color = if (router.guard.weak) Metro.Strong else Metro.Ink)
            Small(nearness(router.nearest.level))
        }
        (listOf(facts) + airs + notes).filter { it.isNotEmpty() }.forEach { Text(it, fontSize = 14.sp, lineHeight = 18.sp, color = Metro.Muted) }
    }
}

/** Who shares a channel can only be counted among those heard at one place, not along a way. */
private fun neighbours(around: Around, routers: List<Router>) = routers.takeIf { !around.recorded || around.moment || minutesIn(around.at) <= 1 }

@Composable
fun RouterPage(id: String, around: Around, from: String, onBack: () -> Unit, onPast: (String) -> Unit) {
    val kept = remember(id) { arrayOfNulls<Router>(1) }
    // Another of its access points may be the strongest by now.
    val all = remember(around.points) { routersOf(around.points) }
    val here = remember(around.points) { all.find { router -> router.points.any { it.bssid == id } } }
    if (here != null) kept[0] = here
    val router = kept[0]
    Page {
        Crumbs(from to onBack)
        if (router == null) {
            Title("gone")
            Body("It is not heard any more.")
            return@Page
        }
        Title(nameOf(router))
        if (here == null) Body("Not heard any more.", warning = true)
        val context = LocalContext.current
        val hidden by Hide.on.collectAsStateWithLifecycle()
        val maker by produceState<String?>(null, router.id) { value = withContext(Dispatchers.IO) { cardMaker(context, router) } }
        (searchOf(router, around, hidden) ?: maker?.let { "$it Wi-Fi" })?.let { SearchBlock(it) }
        if (router.names.size > 1) Body("Also called ${router.names.drop(1).joinToString()}.")
        router.names.firstOrNull()?.takeIf { !hidden }?.let { name -> OpenRow("until now", listOf(Say("what it told in all your scans"))) { onPast(name) } }
        NearRuler(router.nearest.level)
        RouterDetails(router, around, all)
    }
}

/** All that is known of it. Also in the collection. [all]: the boxes around it. */
@Composable
fun RouterDetails(router: Router, around: Around, all: List<Router>) {
    val context = LocalContext.current
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val maker by produceState<String?>(null, router.id) { value = withContext(Dispatchers.IO) { cardMaker(context, router) } }
    Heading("protection")
    router.points.map { guardOf(it.capabilities) }.distinct().sortedBy { it.ordinal }.forEach { guard ->
        Column {
            Body(guard.label, warning = guard.weak)
            Small(guard.about)
        }
    }
    Heading("what it tells everybody")
    router.devices?.let {
        Body("${countOf(it, "device is", "devices are")} connected to it.")
        if (it > 0) Squares(it, Accent.MAGENTA.color)
    }
    if (router.channels.isNotEmpty()) {
        router.channels.forEach { (band, load) -> TrafficLight(band, load) }
        Small("How much of the time its channel is in use. The router and other networks nearby share it and take turns. Measured by the router: it changes from moment to moment.")
    }
    router.box?.let { box ->
        box.title?.let { Body("Its make and model: $it. Useful for its owner, and for somebody who looks for a known weakness.") }
        box.name?.takeIf { it != box.title && !hidden }?.let { Body("Its own name: $it.") }
    }
    Heading("its channels")
    airsOf(router, neighbours(around, all)).forEach { Body(it.text) }
    Small("“Others” are boxes on the same channel or overlapping it. A wider channel is faster, but meets more of them. The speed is the best on paper: in practice it is half or less, and your device may not reach it. How strongly it sends is what it says itself: 20 dBm is usual.")
    val notes = notesOf(router)
    if (notes.isNotEmpty()) Heading("more about it")
    notes.forEach { note ->
        Column {
            Body(note.short)
            Small(note.about)
        }
    }
    maker?.let { Small("Radio made by $it.") }
    router.points.firstNotNullOfOrNull(::countryOf)?.let { Small("Set for ${countryName(it)}.") }
    if (router.devices == null && router.box == null) Small("Neither how many devices are connected nor what it is.")

    if (router.points.size == 1) {
        Heading("its access point")
    } else {
        Heading("its ${router.points.size} access points")
        Small("Put together because their addresses are neighbours: probably one box, but it could be two of the same kind.")
    }
    router.points.sortedByDescending { it.level }.forEach { point ->
        Column {
            Body(point.ssid.ifEmpty { "hidden" })
            Small(listOfNotNull(point.band, point.generation?.let { "Wi-Fi $it" }, "${point.level} dBm", loadOf(point)?.let { "${it.devices} connected" }).joinToString(" · "))
            if (!hidden) Mono(point.bssid)
        }
    }
    if (router.hidden > 0) Small("A hidden name protects nothing: whoever listens hears it when a device connects.")
    Heading("as received")
    if (hidden) Small("Hidden, because names are hidden.")
    else router.points.sortedByDescending { it.level }.forEach { point ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Mono(listOf(point.bssid, "${point.frequency} MHz", point.capabilities).joinToString("  "))
            point.elements.forEach { (number, data) ->
                Column {
                    Small(blockName(number))
                    Mono(data.hex())
                }
            }
        }
    }
}

/** The word says the same as the colour, for those who do not see it. */
@Composable
private fun TrafficLight(band: String, load: Load) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Lights(load.traffic, Modifier.size(28.dp, 76.dp))
    Column {
        Body("$band channel: ${load.busy}% in use, ${load.traffic.label}")
        Small(load.traffic.about)
    }
}

private fun colorOf(traffic: Traffic) = when (traffic) {
    Traffic.FREE -> Accent.GREEN.color
    Traffic.BUSY -> Metro.Amber
    Traffic.CROWDED -> Metro.Red
}

@Composable
private fun Lights(traffic: Traffic, modifier: Modifier) = Canvas(modifier) {
    drawRect(Color.Black)
    Traffic.entries.reversed().forEachIndexed { i, one ->
        drawCircle(colorOf(one), size.width * 0.32f, Offset(size.width / 2, size.height * (2 * i + 1) / 6), if (one == traffic) 1f else 0.2f)
    }
    // On black its housing would not be seen.
    drawRect(Metro.Faint, style = Stroke(1.dp.toPx()))
}

private fun cardMaker(context: Context, router: Router): String? {
    // One look in a long list, not kept: the page is opened now and then.
    val keys = router.points.map { it.bssid }.filterNot(::isMadeUp).map { it.replace(":", "").take(6).uppercase() + "\t" }.toSet()
    if (keys.isEmpty()) return null
    return runCatching {
        context.assets.open("oui.txt").bufferedReader().useLines { lines -> lines.firstOrNull { it.take(7) in keys } }?.substring(7)
    }.getOrNull()
}
