package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Small drawings for lists and pages, so that they can be read at a glance. The words beside them say the same. */

/** A line drawing of 24 by 24 on a square of its colour. */
@Composable
fun Icon(picture: String, color: Color, size: Dp = 48.dp, ink: Color = inkFor(color)) {
    val path = remember(picture) { PathParser().parsePathString(picture).toPath() }
    Canvas(Modifier.size(size).background(color).padding(size / 6)) {
        scale(this.size.width / 24, this.size.height / 24, Offset.Zero) { drawPath(path, ink, style = Stroke(1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

fun groupOf(kind: Kind) = Group.entries.first { kind in it.kinds }

@Composable
fun KindIcon(kind: Kind, size: Dp = 48.dp) = Icon(pictureOf(kind), groupOf(kind).color, size)

/** As on a phone: five bars, more of them lit the stronger it is heard. */
@Composable
fun SignalBars(level: Int) = Canvas(Modifier.size(30.dp, 26.dp).semantics { contentDescription = nearness(level) }) {
    val step = size.width / BARS
    val lit = barsOf(level)
    repeat(BARS) { i ->
        val height = size.height * (i + 1) / BARS
        drawRect(if (i < lit) Accent.EMERALD.color else Metro.Faint, Offset(i * step, size.height - height), Size(step * 0.7f, height))
    }
}

private const val BARS = 5

/** 1 to 5; each [nearness] has its own number, and the best has two. */
fun barsOf(level: Int) = when {
    level >= -45 -> 5
    level >= -55 -> 4
    level >= -70 -> 3
    level >= -85 -> 2
    else -> 1
}

/** How much of the most in a list this one is. */
@Composable
fun ShareBar(part: Float, color: Color) = Canvas(Modifier.fillMaxWidth().padding(top = 4.dp).height(8.dp)) {
    drawRect(Metro.Bar)
    drawRect(color, size = Size(size.width * part.coerceIn(0.01f, 1f), size.height))
}

/** What all of them are: one strip, each [Group] as wide as its part. Its colours are those of the drawings. */
@Composable
fun MixStrip(sights: List<Sight>) {
    val parts = remember(sights) { Group.entries.map { group -> group to sights.count { it.meaning.kind in group.kinds } }.filter { it.second > 0 }.sortedByDescending { it.second } }
    if (parts.isEmpty()) return
    Canvas(Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = parts.joinToString { "${it.first.label}: ${it.second}" } }) {
        val all = parts.sumOf { it.second }
        val gap = 2.dp.toPx()
        var x = 0f
        parts.forEach { (group, count) ->
            val wide = size.width * count / all
            drawRect(group.color, Offset(x, 0f), Size((wide - gap).coerceAtLeast(1f), size.height))
            x += wide
        }
    }
}

/** One square for each of them, such as the devices of a Wi-Fi box. */
@Composable
fun Squares(count: Int, color: Color) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    (0 until count.coerceAtMost(48)).chunked(12).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { _ -> Box(Modifier.size(18.dp).background(color)) } } }
}

/** How strong a signal is, among what is known. */
@Composable
fun NearRuler(level: Int) = Ruler(level.toDouble(), listOf(-100.0 to "hardly heard", -85.0 to "further away", -70.0 to "near", -55.0 to "very near"))
