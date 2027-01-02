package uk.co.ekult.around

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val MOVE_MS = 240

private enum class Dot(val label: String, val kinds: Set<Kind>) {
    TAGS("tags", setOf(Kind.LOST, Kind.FINDABLE)),
    PEOPLE("carried", setOf(Kind.APPLE, Kind.PHONE, Kind.AUDIO, Kind.WEARABLE)),
    FIXED("things", setOf(Kind.DRONE, Kind.COMPUTER, Kind.SCREEN, Kind.HOME, Kind.BEACON, Kind.INPUT, Kind.MACHINE)),
    REST("unknown", setOf(Kind.MAKER, Kind.SILENT)),
    /** No Bluetooth: the boxes of the Wi-Fi network in use, as squares. */
    OWN("my network", emptySet());

    val color get() = when (this) {
        TAGS -> Metro.Amber
        PEOPLE -> Accent.CYAN.color
        FIXED -> Accent.GREEN.color
        REST -> Metro.Faint
        OWN -> Accent.MAGENTA.color
    }

    companion object {
        fun of(sight: Sight) = entries.first { sight.meaning.kind in it.kinds }
    }
}

fun colorOf(sight: Sight) = Dot.of(sight).color

/** From 0 (next to the phone) to 1 (hardly heard). */
private fun farness(level: Int) = ((-level - 40) / 55f).coerceIn(0.1f, 1f)

/** Always the same for one device: the real direction is not known. */
private fun angleOf(id: String) = ((id.hashCode() * -0x61c88647) ushr 8) / (1 shl 24).toDouble() * 2 * PI

private fun spot(sight: Sight, size: Size) = spot(sight.id, sight.level, size)

private fun spot(id: String, level: Int, size: Size): Offset {
    val reach = farness(level) * size.minDimension / 2 * 0.94f
    val angle = angleOf(id)
    return Offset(size.width / 2 + (reach * cos(angle)).toFloat(), size.height / 2 + (reach * sin(angle)).toFloat())
}

/** Another of its points can be the nearest one at any time: the mark must not jump for that. */
private val Router.mark get() = "box " + points.minOf { it.bssid }

/** A change from what was there before to what is there now. */
private class Move(val before: Map<String, Sight>, val now: List<Sight>) {
    val progress = Animatable(0f)
}

@Composable
fun RadarScreen(around: Around, onRouter: (String) -> Unit, onOpen: (String) -> Unit) {
    // Only these, in the radar and in the list; without a choice, all.
    var only by rememberSaveable { mutableStateOf<Dot?>(null) }
    val shown = remember(around.sights, only) { around.sights.filter { only == null || Dot.of(it) == only } }
    val own = remember(around.points) { ownOf(around.points) }
    val boxes = if (only == null || only == Dot.OWN) own else emptyList()
    val sights = remember(shown) { byDistance(shown) }
    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding(), contentPadding = PaddingValues(GUTTER, 16.dp)) {
        item { Column(verticalArrangement = Arrangement.spacedBy(18.dp)) { Title("radar"); Radar(around, shown, own, boxes, only, { only = it }, onRouter, onOpen) } }
        if (boxes.isNotEmpty()) {
            item { Box(Modifier.padding(top = 18.dp)) { Heading("my network") } }
            items(boxes, { it.mark }) { box -> BoxLine(box) { onRouter(box.id) } }
        }
        if (only != Dot.OWN) item { Box(Modifier.padding(top = 18.dp)) { Heading(only?.let { "${it.label}, nearest first" } ?: "nearest first") } }
        if (sights.isEmpty() && only != null && only != Dot.OWN) item { Small(if (around.recorded) "None was heard." else "None is heard now.") }
        items(sights, { it.id }) { sight -> DeviceLine(sight) { onOpen(sight.id) } }
    }
}

/** By what the line says, so that the order never contradicts it; equal ones keep their places. */
internal fun byDistance(sights: List<Sight>) =
    sights.sortedWith(compareBy({ roughMetres(it.level).last }, { -((it.level + 200) / 5) }, { it.first }, { it.id }))

/** Name, type and distance on one line. Without a name, the type stands for it. */
@Composable
private fun DeviceLine(sight: Sight, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(onClick = onClick).heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Canvas(Modifier.size(12.dp)) { drawCircle(colorOf(sight)) }
    Text(sight.title, Modifier.weight(1f), fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (sight.name != null && sight.meaning.kind != Kind.SILENT) {
        Text(sight.meaning.title, Modifier.weight(0.8f), fontSize = 16.sp, color = Metro.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Text(distanceText(sight.level).removePrefix("about "), fontSize = 16.sp, color = Metro.Muted, maxLines = 1)
}

/** No metres: the signals of Wi-Fi do not give any that make sense. */
@Composable
private fun BoxLine(box: Router, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(onClick = onClick).heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Canvas(Modifier.size(12.dp)) { drawRect(Dot.OWN.color) }
    Text(nameOf(box), Modifier.weight(1f), fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    BandLights(box)
    Text(if (box.inUse) "this phone" else nearness(box.nearest.level), fontSize = 16.sp, color = Metro.Muted, maxLines = 1)
}

/** The dots, their legend, which also chooses what is [shown], and the one that was tapped. */
@Composable
private fun Radar(
    around: Around, shown: List<Sight>, own: List<Router>, boxes: List<Router>,
    only: Dot?, onOnly: (Dot?) -> Unit, onRouter: (String) -> Unit, onOpen: (String) -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val sights by rememberUpdatedState(shown)
    val squares by rememberUpdatedState(boxes)
    val last = remember { arrayOf<List<Sight>>(emptyList()) }
    val move = remember(shown) { Move(last[0].associateBy { it.id }, shown).also { last[0] = shown } }
    LaunchedEffect(move) { move.progress.animateTo(1f, tween(MOVE_MS)) }
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val style = LocalTextStyle.current.copy(fontSize = 12.sp, color = Metro.Ink)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "Radar with ${shown.size} devices" + if (boxes.isEmpty()) "" else " and ${if (boxes.size == 1) "1 box" else "${boxes.size} boxes"} of your network" }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val area = Size(size.width.toFloat(), size.height.toFloat())
                    val spots = sights.map { it.id to spot(it, area) } + squares.map { it.mark to spot(it.mark, it.nearest.level, area) }
                    picked = spots.map { (id, at) -> id to (at - tap).getDistance() }.filter { it.second < 32.dp.toPx() }.minByOrNull { it.second }?.first
                }
            },
    ) {
        val t = move.progress.value
        val centre = Offset(size.width / 2, size.height / 2)
        listOf(1 / 3f, 2 / 3f, 1f).forEach { drawCircle(Metro.Faint, size.minDimension / 2 * 0.94f * it, centre, 0.5f, Stroke(1.dp.toPx())) }
        drawCircle(Metro.Ink, 4.dp.toPx(), centre)
        val ids = move.now.mapTo(HashSet()) { it.id }
        val gone = move.before.values.filter { it.id !in ids }
        // The unknown first, so that the others are on top.
        for (sight in (gone + move.now).sortedByDescending { Dot.of(it).ordinal }) {
            val old = move.before[sight.id]
            val alpha = if (sight.id !in ids) 1 - t else if (old == null) t else 1f
            if (alpha <= 0f) continue
            val to = spot(sight, size)
            val at = if (old == null) to else spot(old, size).let { it + (to - it) * t }
            val half = (if (sight.recognisable) 7 else 5).dp.toPx()
            drawCircle(Dot.of(sight).color, half, at, alpha)
            if (sight.id == picked) drawCircle(Metro.Ink, half + 6.dp.toPx(), at, alpha, Stroke(2.dp.toPx()))
        }
        // All names, also on top of each other (the user asked for it): the nearest are drawn last. Without anything to say, no label.
        move.now.filter { it.name != null || it.meaning.kind != Kind.SILENT || it.id == picked }
            .sortedWith(compareBy({ it.id == picked }, { it.level })).forEach { sight ->
                val text = measurer.measure(if (sight.meaning.airTag) "AirTag" else sight.title.take(18), style, maxLines = 1)
                val dot = spot(sight, size)
                val left = (dot.x - text.size.width / 2).coerceIn(0f, size.width - text.size.width)
                val top = (dot.y + 6.dp.toPx()).coerceAtMost(size.height - text.size.height)
                drawText(text, topLeft = Offset(left, top))
            }
        for (box in boxes) {
            val at = spot(box.mark, box.nearest.level, size)
            val half = 8.dp.toPx()
            drawRect(Dot.OWN.color, at - Offset(half, half), Size(half * 2, half * 2))
            if (box.mark == picked) drawCircle(Metro.Ink, half + 8.dp.toPx(), at, style = Stroke(2.dp.toPx()))
            val text = measurer.measure(nameOf(box).take(18), style, maxLines = 1)
            drawText(text, topLeft = Offset((at.x - text.size.width / 2).coerceIn(0f, size.width - text.size.width), (at.y + half).coerceAtMost(size.height - text.size.height)))
        }
    }
    val counts = around.sights.groupingBy(Dot::of).eachCount()
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp)) {
        // A recording does not say which network was in use.
        Dot.entries.filter { it != Dot.OWN || !around.recorded }.forEach { dot ->
            val lit = only == null || only == dot
            Row(
                Modifier.tap(label = if (only == dot) "show all" else "show only ${dot.label}") {
                    picked = null
                    onOnly(if (only == dot) null else dot)
                }.semantics { selected = only == dot }.heightIn(min = 48.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                // An empty circle for those that are hidden.
                Canvas(Modifier.size(12.dp)) {
                    val line = 2.dp.toPx()
                    when {
                        dot == Dot.OWN && lit -> drawRect(dot.color)
                        dot == Dot.OWN -> drawRect(dot.color, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), style = Stroke(line))
                        lit -> drawCircle(dot.color)
                        else -> drawCircle(dot.color, (size.minDimension - line) / 2, style = Stroke(line))
                    }
                }
                Small("${if (dot == Dot.OWN) own.size else counts[dot] ?: 0} ${dot.label}", if (lit) Metro.Ink else Metro.Muted)
            }
        }
    }
    val chosen = shown.find { it.id == picked }
    val box = boxes.find { it.mark == picked }
    if (box != null) {
        RouterRow(box, around, remember(around.points) { routersOf(around.points) }) { onRouter(box.id) }
    } else if (chosen != null) {
        SightRow(chosen, around.at) { onOpen(chosen.id) }
    } else if (picked != null && around.moment) {
        Small("The one you tapped is not heard at this moment.")
    } else if (only == Dot.OWN) {
        Small((if (own.isEmpty()) "This phone uses no Wi-Fi network now." else "The boxes of the Wi-Fi network this phone uses, also others with its name.") +
            " Which devices have joined it cannot be heard. Tap \"my network\" again to see all.")
    } else if (only != null) {
        Small("Only ${only.label} are shown. Tap \"${only.label}\" again to see all.")
    } else {
        Small("Tap a dot for more about it. Closer to the middle is a stronger signal. The direction is not known: each device just gets its own. Large dots can be recognised again. Tap a word above to see only those.")
    }
}
