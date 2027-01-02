package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** The own way seen from above, north up, without a map: only the collection has one, as it needs the internet. */
@Composable
fun RouteView(route: Route, whole: Around, moment: Around, step: Int) {
    val hidden by Hide.on.collectAsStateWithLifecycle()
    Heading("your way")
    if (hidden) {
        Small("Hidden, because names are hidden.")
        return
    }
    val spots = remember(route) { route.spots }
    // Where each device was heard strongest: near there it was, or passed.
    val loudest = remember(whole) {
        whole.sights.filter { it.levels.isNotEmpty() }.associate { sight ->
            sight.id to sight.levels.indices.filter { sight.levels[it] != 0 }.maxByOrNull { sight.levels[it] }?.let { route.spotAt(Route.middle(it)) }
        }
    }
    val west = spots.minOf { it.x }
    val south = spots.minOf { it.y }
    val wide = maxOf(spots.maxOf { it.x } - west, spots.maxOf { it.y } - south, 30.0)
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "The way walked, ${route.metres} metres" }) {
        val edge = 16.dp.toPx()
        val scale = (size.width - 2 * edge) / wide
        fun at(spot: Spot) = Offset((edge + (spot.x - west) * scale).toFloat(), (size.height - edge - (spot.y - south) * scale).toFloat())
        drawRect(Metro.Bar)
        spots.zipWithNext().forEach { (a, b) -> drawLine(Metro.Faint, at(a), at(b), 3.dp.toPx(), StrokeCap.Round) }
        moment.sights.forEach { sight -> loudest[sight.id]?.let { drawCircle(colorOf(sight), (if (sight.meaning.airTag) 7 else 4).dp.toPx(), at(it), 0.8f) } }
        route.spotAt(Route.middle(step))?.let {
            drawCircle(Metro.Paper, 10.dp.toPx(), at(it))
            drawCircle(Metro.Ink, 7.dp.toPx(), at(it))
        }
    }
    Small("North is up, and the picture is about ${wide.toInt()} m wide. The large dot is you. The others are heard at this moment, drawn where they were strongest: their real place can be tens of metres away.")
}
