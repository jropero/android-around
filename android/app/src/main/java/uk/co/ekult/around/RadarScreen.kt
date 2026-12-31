package uk.co.ekult.around

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val LABELS = 9
private const val MOVE_MS = 240

private enum class Dot(val label: String, val kinds: Set<Kind>) {
    TAGS("tags", setOf(Kind.LOST, Kind.FINDABLE)),
    PEOPLE("carried", setOf(Kind.APPLE, Kind.PHONE, Kind.AUDIO, Kind.WEARABLE)),
    FIXED("things", setOf(Kind.DRONE, Kind.COMPUTER, Kind.SCREEN, Kind.HOME, Kind.BEACON, Kind.INPUT, Kind.MACHINE)),
    REST("unknown", setOf(Kind.MAKER, Kind.SILENT));

    val color get() = when (this) {
        TAGS -> Metro.Amber
        PEOPLE -> Accent.CYAN.color
        FIXED -> Accent.GREEN.color
        REST -> Metro.Faint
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

private fun spot(sight: Sight, size: Size): Offset {
    val reach = farness(sight.level) * size.minDimension / 2 * 0.94f
    val angle = angleOf(sight.id)
    return Offset(size.width / 2 + (reach * cos(angle)).toFloat(), size.height / 2 + (reach * sin(angle)).toFloat())
}

/** A change from what was there before to what is there now. */
private class Move(val before: Map<String, Sight>, val now: List<Sight>) {
    val progress = Animatable(0f)
}

@Composable
fun RadarScreen(around: Around, onOpen: (String) -> Unit) = Page {
    Title("radar")
    Radar(around, onOpen)
}

/** The dots, their legend, and the one that was tapped. */
@Composable
fun Radar(around: Around, onOpen: (String) -> Unit) {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val sights by rememberUpdatedState(around.sights)
    val last = remember { arrayOf<List<Sight>>(emptyList()) }
    val move = remember(around.sights) { Move(last[0].associateBy { it.id }, around.sights).also { last[0] = around.sights } }
    LaunchedEffect(move) { move.progress.animateTo(1f, tween(MOVE_MS)) }
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val style = LocalTextStyle.current.copy(fontSize = 15.sp, color = Metro.Ink)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "Radar with ${around.sights.size} devices" }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val area = Size(size.width.toFloat(), size.height.toFloat())
                    picked = sights.map { it.id to (spot(it, area) - tap).getDistance() }.filter { it.second < 32.dp.toPx() }.minByOrNull { it.second }?.first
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
        // Names only where they fit.
        val taken = ArrayList<Rect>()
        move.now.filter { it.name != null || it.id == picked || it.meaning.airTag }
            .sortedWith(compareBy({ it.id != picked }, { !it.meaning.airTag }, { -it.level })).forEach { sight ->
                if (taken.size >= LABELS) return@forEach
                val text = measurer.measure(if (sight.meaning.airTag) "AirTag" else sight.title.take(18), style, maxLines = 1)
                val dot = spot(sight, size)
                val left = (dot.x - text.size.width / 2).coerceIn(0f, size.width - text.size.width)
                val top = (dot.y + 8.dp.toPx()).coerceAtMost(size.height - text.size.height)
                val box = Rect(Offset(left, top), Size(text.size.width.toFloat(), text.size.height.toFloat()))
                if (taken.none { it.overlaps(box) }) {
                    taken += box
                    drawText(text, topLeft = box.topLeft)
                }
            }
    }
    val counts = around.sights.groupingBy(Dot::of).eachCount()
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Dot.entries.forEach { dot ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.size(12.dp)) { drawCircle(dot.color) }
                Small("${counts[dot] ?: 0} ${dot.label}", Metro.Ink)
            }
        }
    }
    val chosen = around.sights.find { it.id == picked }
    if (chosen != null) {
        SightRow(chosen, around.at) { onOpen(chosen.id) }
    } else if (picked != null && around.moment) {
        Small("The one you tapped is not heard at this moment.")
    } else {
        Small("Tap a dot to see what it is. Closer to the middle is a stronger signal. The direction is not known: each device just gets its own. Large dots can be recognised again.")
    }
}
