package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One line of the list of all scans. */
@Composable
fun WalkRow(walk: Walk, scans: List<Kept>, onOpen: () -> Unit) = DrawnRow(
    scans.first().whenText,
    listOf(Say("a walk: ${longSpan(scans.sumOf { it.length })} of listening, ${metresText(walk.metres)}" + if (walk.end == null) ", goes on" else "")),
    start = { Icon(WALK_PICTURE, Accent.TEAL.color) },
    below = {
        // Each of its scans, so that the shape of the walk is seen.
        Canvas(Modifier.fillMaxWidth().padding(top = 4.dp).height(28.dp)) {
            val most = scans.maxOf { it.devices }.coerceAtLeast(1)
            val step = size.width / scans.size.coerceAtLeast(7)
            scans.forEachIndexed { i, one -> (size.height * one.devices / most).coerceAtLeast(1.dp.toPx()).let { drawRect(Accent.TEAL.color, Offset(i * step, size.height - it), Size(step - 2.dp.toPx(), it)) } }
        }
    },
    onClick = onOpen,
)

@Composable
fun WalkScreen(walk: Walk?, kept: List<Kept>, album: Album, onPlay: (Kept) -> Unit, onScan: (Kept) -> Unit, onType: (Species) -> Unit) = Page {
    Title("a walk")
    val context = LocalContext.current
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val scans = remember(walk, kept) { walk?.scans(kept).orEmpty() }
    if (walk == null || scans.isEmpty()) {
        Body(if (walk == null) "It is not there any more." else "Its first scan is not finished yet.")
        return@Page
    }
    val last = scans.last()
    Small("${scans.first().whenText} to ${clockText(last.at + last.length)}" + if (walk.end == null) ", and it goes on." else ".")
    val hauls = remember(album, scans) { scans.mapTo(HashSet()) { it.at }.let { starts -> album.hauls.filter { it.at in starts } } }
    val pace = paceOf(hauls)
    val rests = restsOf(scans)
    val fresh = remember(album, scans) { scans.flatMap { album.newIn(it.at) }.sortedByDescending { it.grade } }
    val fullest = hauls.filter { (it.crowd?.devices ?: 0) > 0 }.maxByOrNull { it.crowd!!.devices }
    Pair2(
        { Tile("walked", metresText(pace.walked), it, Accent.EMERALD.color, detail = if (pace.rode > 0) "and rode ${metresText(pace.rode)}" else null) },
        { Tile("listened", longSpan(scans.sumOf { one -> one.length }), it, Accent.TEAL.color, ink = inkFor(Accent.TEAL.color), detail = if (rests.isEmpty()) "without a rest" else "${countOf(rests.size, "rest")}, ${longSpan(rests.sum())}") },
    )
    Pair2(
        { Tile("most at once", fullest?.let { one -> countText(one.crowd!!.devices) } ?: "–", it, Accent.VIOLET.color, detail = fullest?.let { one -> "devices, at ${clockText(one.crowd!!.momentOf(one.at))}" }) },
        { Tile("new types", "${fresh.size}", it, Accent.INDIGO.color, detail = "for your collection") },
    )
    BigButton("play the walk") { onPlay(scans.first()) }
    Small("One scan after the other, without the rests. 10 minutes take 2.")

    val story by produceState<Story?>(null, scans) {
        value = withContext(Dispatchers.IO) { storyOf(scans.asSequence().mapNotNull { readScan(context, it.at, log = false) }, scans.first().at, last.at + last.length) }
    }
    val told = story
    Heading("what was around you")
    if (told == null) Small("Reading ${countOf(scans.size, "scan")}…")
    else {
        val each = if (told.slot > 60_000) "${told.slot / 60_000} minutes" else "minute"
        val labels = clockLabels(told.devices.size, told::clock)
        Columns(told.devices.map { it?.toDouble() }, { "${told.clock(it)}: ${told.devices[it]} devices" }, "devices around you", labels, missing = "it rested", color = Accent.VIOLET.color)
        Small("Devices heard within 30 seconds, the most in each $each. A gap is a rest.")
        Heading("how you moved")
        if (told.metres.all { it == null }) Small("No position was known.")
        else {
            Columns(told.metres.map { it?.toDouble() }, { "${told.clock(it)}: ${told.metres[it]} m" }, "metres moved", labels, missing = "no position, or it rested", color = Accent.EMERALD.color)
            Small("Metres in each $each, at the same times as above. A minute on foot is about 80 m; indoors GPS often knows nothing.")
        }
        Heading("your way")
        if (hidden) Small("Hidden, because names are hidden.")
        else if (told.stops.size < 2) Small("No position was known.")
        else WayPicture(told, remember(fresh, album) { fresh.mapNotNull { one -> album.firstOf(one)?.place?.let { one to told.spotOf(it) } } })
    }

    Heading("new in the collection: ${fresh.size}")
    if (fresh.isEmpty()) Small("Nothing new this time.") else CaughtTiles(fresh, album, onType)
    Heading(countOf(scans.size, "scan"))
    val most = scans.maxOf { it.devices }.coerceAtLeast(1)
    scans.forEach { one ->
        DrawnRow("${clockText(one.at)} to ${clockText(one.at + one.length)}", listOf(Say("${countText(one.devices)} addresses in ${span(one.length)}", quiet = true)), below = { ShareBar(one.devices / most.toFloat(), Accent.VIOLET.color) }) { onScan(one) }
    }
}

private val QUIET = Color(0xFF1F3A8A)
private val FULL = Color(0xFFFFC400)

/** From above, north up, without a map. Its colour tells how much was around; the squares are what was found for the first time. */
@Composable
private fun WayPicture(story: Story, finds: List<Pair<Species, Spot>>) {
    var chosen by remember(story) { mutableStateOf<Species?>(null) }
    val stops = story.stops
    val least = stops.minOf { it.devices }
    val most = stops.maxOf { it.devices }
    val xs = stops.map { it.x } + finds.map { it.second.x }
    val ys = stops.map { it.y } + finds.map { it.second.y }
    val wide = maxOf(xs.max() - xs.min(), ys.max() - ys.min(), 30.0)
    // In the middle, also when the way is long and narrow.
    val west = (xs.max() + xs.min() - wide) / 2
    val south = (ys.max() + ys.min() - wide) / 2
    fun colorAt(devices: Int) = lerp(QUIET, FULL, if (most == least) 0f else (devices - least) / (most - least).toFloat())
    Small(chosen?.let { "${it.name}, ${it.grade.label}" } ?: "Tap a square: a new find.", Metro.Strong)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "Your way, about ${metresText(wide.toInt())} across. New finds: ${finds.joinToString { it.first.name }}" }
            .pointerInput(story, finds) {
                val edge = 20.dp.toPx()
                detectTapGestures { tap ->
                    val scale = (size.width - 2 * edge) / wide
                    chosen = finds.minByOrNull { (_, spot) -> (Offset((edge + (spot.x - west) * scale).toFloat(), (size.height - edge - (spot.y - south) * scale).toFloat()) - tap).getDistanceSquared() }?.first
                }
            },
    ) {
        val edge = 20.dp.toPx()
        val scale = (size.width - 2 * edge) / wide
        fun at(x: Double, y: Double) = Offset((edge + (x - west) * scale).toFloat(), (size.height - edge - (y - south) * scale).toFloat())
        drawRect(Metro.Bar)
        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx()))
        stops.zipWithNext().forEach { (a, b) ->
            if (b.joined) drawLine(colorAt(b.devices), at(a.x, a.y), at(b.x, b.y), 6.dp.toPx(), StrokeCap.Round)
            else drawLine(Metro.Faint, at(a.x, a.y), at(b.x, b.y), 2.dp.toPx(), pathEffect = dash)
        }
        drawCircle(Metro.Ink, 6.dp.toPx(), at(stops.first().x, stops.first().y))
        finds.sortedBy { it.first == chosen }.forEach { (one, spot) ->
            val half = (if (one == chosen) 9 else 6).dp.toPx()
            val middle = at(spot.x, spot.y)
            drawRect(Metro.Ink, middle - Offset(half + 2.dp.toPx(), half + 2.dp.toPx()), Size(2 * half + 4.dp.toPx(), 2 * half + 4.dp.toPx()))
            drawRect(one.grade.color, middle - Offset(half, half), Size(2 * half, 2 * half))
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Small("$least")
        Canvas(Modifier.width(120.dp).height(10.dp)) { drawRect(Brush.horizontalGradient(listOf(QUIET, FULL))) }
        Small("$most devices around you")
    }
    Small("North is up, about ${metresText(wide.toInt())} across; the white dot is where it began. Dashed: no position was known. A find is drawn where you heard it best, not where it was.")
}
