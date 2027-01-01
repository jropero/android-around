package uk.co.ekult.around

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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun nameOf(router: Router) = router.names.firstOrNull() ?: "hidden network"

@Composable
fun WifiScreen(around: Around, onOpen: (String) -> Unit) {
    val routers = remember(around.points) { routersOf(around.points) }
    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding(), contentPadding = PaddingValues(GUTTER, 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { Title("networks") }
        around.wifiAt?.let { at ->
            item {
                Small("${around.points.size} access points, probably from ${routers.size} boxes. ${around.points.count { it.hidden }} hide their name. " +
                    if (around.moment) "Heard about that moment." else if (around.recorded) "All that were heard while it listened." else "Heard ${span(around.at - at)} ago; Android allows a new look every half minute.")
            }
        } ?: item { Body("Listening…") }
        items(routers, { it.id }) { router ->
            OpenRow(
                nameOf(router),
                listOfNotNull(
                    // Many boxes have a name for each band: whoever looks for the other one must find it too.
                    Say("also called ${router.names.drop(1).joinToString()}").takeIf { router.names.size > 1 },
                    Say("this phone is connected to it").takeIf { router.inUse },
                    Say(router.guard.label, strong = router.guard.weak),
                    router.box?.title?.let { Say(it) },
                    router.devices?.let { Say(if (it == 1) "1 device connected" else "$it devices connected") },
                    Say(nearness(router.nearest.level), quiet = true),
                ),
            ) { onOpen(router.id) }
        }
    }
}

/** Who shares a channel can only be counted among those heard at one place, not along a way. */
private fun neighbours(around: Around, routers: List<Router>) = routers.takeIf { !around.recorded || around.moment || minutesIn(around.at) <= 1 }

/** For each box its name with the colour of the light of each of its bands, and below, small, all else it tells. */
@Composable
fun UseScreen(around: Around, onOpen: (String) -> Unit) {
    val routers = remember(around.points) { byUse(routersOf(around.points)) }
    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding(), contentPadding = PaddingValues(GUTTER, 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Title("Wi-Fi in use") }
        item { Small("How much of the time the channel of each one is in use, by itself and by others nearby. Most used first: with two bands, the busier one counts. “Others” are boxes on the same channel or overlapping it. Tap one to have its words explained.") }
        if (around.wifiAt == null) item { Body("Listening…") }
        items(routers, { it.id }) { router ->
            val airs = remember(router) { airsOf(router, neighbours(around, routers)).map { it.text } }
            val facts = remember(router) { factsOf(router).joinToString(" · ") }
            val notes = remember(router) { (listOf(router.guard.label) + notesOf(router).map { it.short }).joinToString(" · ") }
            Column(Modifier.fillMaxWidth().tap { onOpen(router.id) }) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Text(router.names.joinToString(" / ").ifEmpty { "hidden network" }, Modifier.weight(1f), fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    router.bands.forEach { (band, load) ->
                        Row(Modifier.clearAndSetSemantics { contentDescription = "$band: ${load.busy}% in use, ${load.traffic.label}" }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                            Canvas(Modifier.size(16.dp)) { drawCircle(colorOf(load.traffic)) }
                            Column {
                                Text("${load.busy}%", fontSize = 18.sp, lineHeight = 21.sp)
                                Text(band, fontSize = 12.sp, lineHeight = 15.sp, color = Metro.Muted)
                            }
                        }
                    }
                    if (router.use == null) Small("does not say")
                }
                (listOf(facts) + airs + notes).forEach { Text(it, fontSize = 14.sp, lineHeight = 18.sp, color = Metro.Muted) }
            }
        }
    }
}

@Composable
fun RouterPage(id: String, around: Around, from: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val kept = remember(id) { arrayOfNulls<Router>(1) }
    // Another of its access points may be the strongest by now.
    val all = remember(around.points) { routersOf(around.points) }
    val here = remember(around.points) { all.find { router -> router.points.any { it.bssid == id } } }
    if (here != null) kept[0] = here
    val router = kept[0]
    val maker by produceState<String?>(null, router?.id) { value = withContext(Dispatchers.IO) { router?.let { cardMaker(context, it) } } }
    val hidden by Hide.on.collectAsStateWithLifecycle()
    Page {
        Crumbs(from to onBack)
        if (router == null) {
            Title("gone")
            Body("It is not heard any more.")
            return@Page
        }
        Title(nameOf(router))
        if (here == null) Body("Not heard any more.", warning = true)
        if (router.names.size > 1) Body("Also called ${router.names.drop(1).joinToString()}.")
        Heading("protection")
        router.points.map { guardOf(it.capabilities) }.distinct().sortedBy { it.ordinal }.forEach { guard ->
            Column {
                Body(guard.label, warning = guard.weak)
                Small(guard.about)
            }
        }
        Heading("what it tells everybody")
        router.devices?.let { Body(if (it == 1) "1 device is connected to it." else "$it devices are connected to it.") }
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
        router.points.firstNotNullOfOrNull(::countryOf)?.let { Small("Set for ${Locale.of("", it).getDisplayCountry(Locale.ENGLISH)}.") }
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

private fun cardMaker(context: android.content.Context, router: Router): String? {
    // One look in a long list, not kept: the page is opened now and then.
    val keys = router.points.map { it.bssid }.filterNot(::isMadeUp).map { it.replace(":", "").take(6).uppercase() + "\t" }.toSet()
    if (keys.isEmpty()) return null
    return runCatching {
        context.assets.open("oui.txt").bufferedReader().useLines { lines -> lines.firstOrNull { it.take(7) in keys } }?.substring(7)
    }.getOrNull()
}
