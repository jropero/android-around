package uk.co.ekult.around

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What fills a graph at least: else the trembling of a phone on a table would look like an earthquake. */
private val Sense.usual get() = when (this) {
    Sense.SKY -> 40.0
    Sense.CELLS -> 80.0
    Sense.MOBILE -> 60.0
    Sense.OWN -> 70.0
    Sense.MAGNET, Sense.PHONE -> 100.0
    Sense.SHAKE -> 5.0
    Sense.TURN -> 90.0
    Sense.LIGHT -> 100.0
    Sense.PLACE -> 6.0
    else -> 20.0
}

/** Every sense of this moment, and its last minute. It measures only while it is on screen; all of it goes into [OpenTape]. */
@Composable
fun LiveScreen(hidden: Boolean, onPage: (String) -> Unit) = Page {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var senses by remember { mutableStateOf<List<Live>>(emptyList()) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val lines = LiveLines()
            OpenTape.use(context, "live", true)
            val meter = Senses(context, Tee(lines, OpenTape), start = 0, quick = true)
            Scanner.live = lines
            try {
                coroutineScope {
                    meter.start(this)
                    while (true) {
                        delay(LIVE_STEP_MS)
                        // Whole seconds, or each bar would change until it leaves.
                        val now = SystemClock.elapsedRealtime() / LIVE_STEP_MS * LIVE_STEP_MS
                        val window = lines.window(now)
                        senses = withContext(Dispatchers.Default) { liveOf(window) }
                    }
                }
            } finally {
                meter.stop()
                OpenTape.use(context, "live", false)
                if (Scanner.live === lines) Scanner.live = null
            }
        }
    }
    Title("right now")
    Small("Each graph is the last minute; now is on the right. All of it is saved. Tap one.")
    if (senses.isEmpty()) return@Page Body("Listening…")
    // What answers at once to a hand comes first.
    ORDER.mapNotNull { sense -> senses.find { it.sense == sense } }.forEach { one ->
        val name = one.sense.name
        key(name) { LiveBlock(one, open == name, hidden, onPage) { open = if (open == name) null else name } }
    }
}

private val ORDER = listOf(
    Sense.TILT, Sense.SHAKE, Sense.TURN, Sense.MAGNET, Sense.LIGHT, Sense.SKY, Sense.PLACE, Sense.CELLS, Sense.MOBILE,
    Sense.BLUETOOTH, Sense.WIFI, Sense.LOAD, Sense.OWN, Sense.PHONE,
)

/** What to do to see it change. */
private val TRY = mapOf(
    Sense.TILT to "Turn around with the phone.",
    Sense.SHAKE to "Shake it, or walk a few steps.",
    Sense.TURN to "Twist your hand.",
    Sense.MAGNET to "Hold it close to headphones, a fridge or a radiator.",
    Sense.LIGHT to "Cover the top of the screen with your hand.",
    Sense.SKY to "Go to a window, or outside. It can take a minute.",
    Sense.PLACE to "Needs a view of the sky.",
)

@Composable
private fun LiveBlock(one: Live, open: Boolean, hidden: Boolean, onPage: (String) -> Unit, onTap: () -> Unit) = OpenBlock(open) {
    val sense = one.sense
    val pose = if (sense == Sense.TILT) one.line?.let(::poseOf) else null
    Column(Modifier.fillMaxWidth().tap(label = if (open) "close" else "explain", onClick = onTap), Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.Bottom) {
            Text(sense.label, Modifier.weight(1f), fontSize = 20.sp, lineHeight = 25.sp, color = Metro.Muted)
            val value = when {
                pose != null -> directionOf(pose.heading)
                one.value == null -> "–"
                else -> "${amountOf(one.value)} ${sense.unit.ifEmpty { if (sense == Sense.BLUETOOTH) "messages/s" else "" }}".trim()
            }
            Text(value, fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Light)
        }
        if (pose != null) Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Compass(pose)
            Column {
                Text("${pose.heading.roundToInt() % 360}°", fontSize = 26.sp, fontWeight = FontWeight.Light)
                Small(pose.says, Metro.Ink)
                Small(if (pose.upright) "The needle is where its back points." else "The needle is where its top points.")
            }
        } else Spark(one.steps.map { value -> value?.let { (it - sense.floor).coerceAtLeast(0.0) } }, sense.color, sense.usual)
        val detail = when {
            one.value != null -> one.detail
            sense == Sense.PLACE -> "No position: it needs satellites."
            sense == Sense.WIFI || sense == Sense.LOAD -> "Android gives a list about every 35 s."
            else -> "Nothing now."
        }
        if (detail.isNotEmpty()) Small(detail, Metro.Ink)
    }
    if (open) Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(14.dp)) {
        TRY[sense]?.let { Small(it, Metro.Strong) }
        if (sense == Sense.SKY) SmallButton("Open the sky, which turns with you") { onPage(Pages.SATELLITES) }
        if (sense == Sense.CELLS || sense == Sense.MOBILE) SmallButton("Open the antennas of now") { onPage(Pages.ANTENNA_NOW) }
        if (sense == Sense.BLUETOOTH) SmallButton("See who calls, and what for") { onPage(Pages.TALK) }
        Small(sense.about, Metro.Ink)
        one.line?.takeIf { !hidden }?.let { line ->
            Small("The newest line, as a scan would write it:")
            Mono(line.split('\t').drop(2).joinToString("  ").take(300))
        }
    }
}

/** North is up; the needle turns. */
@Composable
private fun Compass(pose: Pose) = Canvas(Modifier.size(120.dp).semantics { contentDescription = "compass: ${directionOf(pose.heading)}" }) {
    val radius = size.minDimension / 2 - 2.dp.toPx()
    drawCircle(Metro.Faint, radius, style = Stroke(2.dp.toPx()))
    repeat(8) { i ->
        rotate(i * 45f) { drawLine(if (i == 0) Metro.Strong else Metro.Faint, Offset(center.x, center.y - radius), Offset(center.x, center.y - radius * if (i == 0) 0.78f else 0.88f), (if (i == 0) 4 else 2).dp.toPx()) }
    }
    rotate(pose.heading.toFloat()) {
        val needle = Path().apply {
            moveTo(center.x, center.y - radius * 0.7f)
            lineTo(center.x + radius * 0.2f, center.y + radius * 0.4f)
            lineTo(center.x, center.y + radius * 0.2f)
            lineTo(center.x - radius * 0.2f, center.y + radius * 0.4f)
            close()
        }
        drawPath(needle, Metro.Head)
    }
}
