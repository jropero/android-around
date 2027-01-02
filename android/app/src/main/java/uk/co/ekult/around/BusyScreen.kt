package uk.co.ekult.around

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val FIRST = 10
private const val GROW_MS = 700

private fun momentText(haul: Haul) = Kept(haul.crowd!!.momentOf(haul.at), 0, 0).whenText

/** The way to the ranking; nothing before the first scan. */
@Composable
fun BusyRow(album: Album, onClick: () -> Unit) {
    val best = album.busiest.firstOrNull() ?: return
    OpenRow("busiest moment: ${best.crowd!!.devices} devices", listOf(Say("${momentText(best)}, and the ranking", quiet = true)), onClick = onClick)
}

/** The fullest moment of each scan, the fullest scan first. [kept]: those whose radar can still be shown. */
@Composable
fun BusyScreen(album: Album, kept: List<Kept>, onRadar: (Long, Crowd) -> Unit) = Page {
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val busiest = album.busiest
    val there = remember(kept) { kept.mapTo(HashSet()) { it.at } }
    var all by rememberSaveable { mutableStateOf(false) }
    Title("busiest moments")
    ReadingNote()
    val best = busiest.firstOrNull() ?: return@Page Body("Nothing yet. Every 10-minute scan and every walk comes in by itself.")
    Small("Devices heard within 30 s, the fullest moment of each scan. Tap one for its radar.")
    Tile(
        "the busiest of all", "${best.crowd!!.devices} devices",
        Modifier.fillMaxWidth().tap(enabled = best.at in there, label = "open the radar") { onRadar(best.at, best.crowd) },
        large = true, detail = momentText(best),
    )
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp)) {
        Dot.entries.filter { it != Dot.OWN }.forEach { dot ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(12.dp)) { drawCircle(dot.color) }
                Small(dot.label, Metro.Ink)
            }
        }
    }
    val grown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grown.animateTo(1f, tween(GROW_MS)) }
    busiest.take(if (all) busiest.size else FIRST).forEachIndexed { i, haul ->
        BusyLine(i + 1, haul, best.crowd.devices, haul.at in there, { grown.value }) { onRadar(haul.at, haul.crowd!!) }
    }
    if (!all && busiest.size > FIRST) SmallButton("Show all ${busiest.size}") { all = true }
    Heading("where")
    val marks = remember(busiest) { busiest.take(FIRST).mapIndexedNotNull { i, haul -> haul.crowd?.place?.let { Mark(haul.at, "${i + 1}", it) } } }
    PlacesMap(marks, null, hidden, "The numbers are those of the ranking.")
}

/** Its place, when, how many, and a bar as long as that, in the colours of the radar. */
@Composable
private fun BusyLine(rank: Int, haul: Haul, most: Int, open: Boolean, grown: () -> Float, onClick: () -> Unit) {
    val crowd = haul.crowd ?: return
    Row(Modifier.fillMaxWidth().tap(enabled = open, label = "open the radar", onClick = onClick).heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text("$rank", Modifier.width(44.dp), fontSize = 32.sp, fontWeight = FontWeight.Light, color = if (rank <= 3) Metro.Strong else Metro.Muted, maxLines = 1)
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(momentText(haul), fontSize = 18.sp, maxLines = 1)
                Text("${crowd.devices}", fontSize = 18.sp, color = if (rank <= 3) Metro.Strong else Metro.Ink, maxLines = 1)
            }
            Canvas(Modifier.fillMaxWidth().height(10.dp)) {
                drawRect(Metro.Bar)
                var from = 0f
                crowd.kinds.forEachIndexed { i, count ->
                    val width = size.width * count / most * grown()
                    drawRect(Dot.entries[i].color, Offset(from, 0f), Size(width, size.height))
                    from += width
                }
            }
        }
        Text(if (open) "›" else " ", fontSize = 32.sp, color = Metro.Muted)
    }
}
