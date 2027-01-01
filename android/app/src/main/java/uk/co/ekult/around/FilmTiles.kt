package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val Group.color get() = when (this) {
    Group.APPLE -> Metro.Cobalt
    Group.CARRIED -> Accent.VIOLET.color
    Group.FINDABLE -> Accent.BROWN.color
    Group.AWAY -> Metro.Amber
    Group.SCREENS -> Accent.EMERALD.color
    Group.THINGS -> Accent.MAUVE.color
    Group.WIFI -> Accent.MAGENTA.color
    Group.QUIET -> Metro.Steel
}
/** White is too pale on amber. */
private val Group.ink get() = if (this == Group.AWAY) Color.Black else Color.White

/** Tiles lower than this have one line. */
private val LOW = 64.dp

/** Two in a row, always at the same place; the more there are of a kind, the more room it takes. */
private fun tiles(film: Tiles, time: Float, size: Size, gap: Float): List<Pair<Group, Rect>> {
    val rows = Group.entries.chunked(2)
    val counts = Group.entries.associateWith { film.countAt(it, time) }
    val all = counts.values.sum().coerceAtLeast(1f)
    val weights = rows.map { row -> 1 + 0.5f * row.sumOf { counts.getValue(it).toDouble() }.toFloat() / all }
    val room = size.height - gap * (rows.size - 1)
    var top = 0f
    return rows.flatMapIndexed { i, (left, right) ->
        val height = room * weights[i] / weights.sum()
        val a = counts.getValue(left) + 3
        val b = counts.getValue(right) + 3
        val split = (size.width - gap) * (a / (a + b)).coerceIn(0.42f, 0.58f)
        listOf(left to Rect(0f, top, split, top + height), right to Rect(split + gap, top, size.width, top + height)).also { top += height + gap }
    }
}

/** What is around, by kind. The curve in each tile is how many there were until now. [time] is only read while drawing. */
@Composable
fun FilmTiles(film: Tiles, time: () -> Float, step: Int, modifier: Modifier, onTap: (Group) -> Unit) {
    val measurer = rememberTextMeasurer(cacheSize = 128)
    val base = LocalTextStyle.current
    val tap by rememberUpdatedState(onTap)
    Canvas(
        modifier.semantics {
            contentDescription = Group.entries.joinToString { "${film.count(it, step)} ${it.label}" }
            customActions = Group.entries.map { CustomAccessibilityAction(it.label) { tap(it); true } }
        }.pointerInput(film) {
            detectTapGestures { at ->
                tiles(film, time(), Size(size.width.toFloat(), size.height.toFloat()), 6.dp.toPx()).firstOrNull { it.second.contains(at) }?.let { tap(it.first) }
            }
        },
    ) {
        val now = time()
        val shown = Film.stepAt(now).coerceIn(0, film.steps - 1)
        val pad = 10.dp.toPx()
        val coarse = 16.dp.toPx()
        for ((group, box) in tiles(film, now, size, 6.dp.toPx())) {
            drawRect(group.color, box.topLeft, box.size)
            clipRect(box.left, box.top, box.right, box.bottom) {
                val most = film.most(group).coerceAtLeast(1)
                val curve = Path().apply {
                    moveTo(box.left, box.bottom)
                    var i = 0
                    while (i < shown) {
                        lineTo(box.left + box.width * (i + 1) / film.steps, box.bottom - box.height * 0.8f * film.count(group, i) / most)
                        i++
                    }
                    val x = box.left + box.width * (now / STEP_MS) / film.steps
                    lineTo(x, box.bottom - box.height * 0.8f * film.countAt(group, now) / most)
                    lineTo(x, box.bottom)
                    close()
                }
                drawPath(curve, group.ink, 0.16f)
                // The width in coarse parts, so that a text is not measured again in every frame.
                val width = (((box.width - 2 * pad) / coarse).toInt() * coarse).toInt().coerceAtLeast(1)
                var y = box.top + pad * 0.5f
                fun write(text: String, style: TextStyle, lines: Int) {
                    if (text.isEmpty()) return
                    val laid = measurer.measure(text, style, TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints(maxWidth = width))
                    if (y + laid.size.height > box.bottom) return
                    drawText(laid, topLeft = Offset(box.left + pad, y))
                    y += laid.size.height
                }
                val number = if (!film.isKnown(group, shown)) "–" else "${film.countAt(group, now).roundToInt()}"
                if (box.height < LOW.toPx()) {
                    // No room for two lines: the number and the kind side by side.
                    val large = measurer.measure(number, base.copy(color = group.ink, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Light), maxLines = 1)
                    val left = large.size.width + pad * 0.8f
                    val label = measurer.measure(
                        group.label, base.copy(color = group.ink, fontSize = 17.sp, lineHeight = 21.sp), TextOverflow.Ellipsis, maxLines = 1,
                        constraints = Constraints(maxWidth = (box.width - 1.5f * pad - left).toInt().coerceAtLeast(1) / 8 * 8 + 1),
                    )
                    val baseline = box.top + (box.height - large.size.height) / 2 + large.firstBaseline
                    drawText(large, topLeft = Offset(box.left + pad, baseline - large.firstBaseline))
                    drawText(label, topLeft = Offset(box.left + pad + left, baseline - label.firstBaseline))
                    return@clipRect
                }
                write(number, base.copy(color = group.ink, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Light), 1)
                write(group.label, base.copy(color = group.ink, fontSize = 18.sp, lineHeight = 22.sp), 1)
                val small = base.copy(color = group.ink, fontSize = 16.sp, lineHeight = 20.sp)
                val room = ((box.bottom - y - pad * 0.5f) / small.lineHeight.toPx()).toInt()
                if (room > 0) write(film.examples(group, shown), small, room)
            }
        }
    }
}
