package uk.co.ekult.around

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOOK_EVERY_MS = 500L
/** So much later than now, so that a message has always arrived before its place is drawn. */
private const val BEHIND_MS = 800L
private const val FIRST_TALKERS = 15

/** A recorded moment: the scan, and the time in it where it ends. */
data class TalkMoment(val at: Long, val end: Long)

/** The Bluetooth messages of this moment, or of a recorded [moment]: how many, from whom, what for, and in which rhythm. Saves nothing. */
@Composable
fun TalkScreen(around: Around, moment: TalkMoment?, onDevice: (String) -> Unit) = Page {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(around)
    var talk by remember { mutableStateOf<Talk?>(null) }
    var clock by remember { mutableLongStateOf(0L) }
    var only by rememberSaveable { mutableStateOf<String?>(null) }
    var round by remember { mutableIntStateOf(0) }
    var over by remember { mutableStateOf(false) }
    if (moment == null) LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val chatter = Chatter()
            Scanner.live = chatter
            try {
                coroutineScope {
                    launch { while (true) withFrameMillis { clock = SystemClock.elapsedRealtime() - BEHIND_MS } }
                    while (true) {
                        delay(LOOK_EVERY_MS)
                        talk = chatter.now(SystemClock.elapsedRealtime()) { latest.ids[it] }
                    }
                }
            } finally {
                if (Scanner.live === chatter) Scanner.live = null
            }
        }
    } else LaunchedEffect(moment, round) {
        // The time before is there at once; then it plays until the moment, and stops.
        over = false
        val said = withContext(Dispatchers.IO) {
            (Recordings.logText(context, moment.at) ?: History.logText(context, moment.at))?.let { saidIn(it.lineSequence(), moment.end - 2 * TALK_MS, moment.end) }.orEmpty()
        }
        val chatter = Chatter()
        val start = SystemClock.elapsedRealtime()
        var next = 0
        coroutineScope {
            val moving = launch { while (true) withFrameMillis { clock = (moment.end - TALK_MS + SystemClock.elapsedRealtime() - start).coerceAtMost(moment.end) } }
            while (true) {
                // A little ahead, as it is known what comes.
                val now = (moment.end - TALK_MS + SystemClock.elapsedRealtime() - start + BEHIND_MS).coerceAtMost(moment.end)
                while (next < said.size && said[next].time <= now) said[next++].let { chatter.line("b", it.time, it.address, "", 0, it.what) }
                talk = chatter.now(now) { latest.ids[it] }
                if (clock >= moment.end) break
                delay(LOOK_EVERY_MS)
            }
            moving.cancel()
        }
        over = true
    }
    Title(if (moment == null) "Bluetooth now" else "Bluetooth then")
    if (moment != null) Small("Played again from your scan, ${whenText(moment.at + moment.end)}.")
    val sights = remember(around) { around.sights.associateBy { it.id } }
    // Of those that came just now, nothing is known for a second.
    val pairs = talk?.talkers.orEmpty().mapNotNull { one -> sights[one.id]?.let { one to it } }
    val all = talk
    if (all == null || pairs.isEmpty()) {
        around.problems.forEach { Body(it, warning = true) }
        return@Page Body("Listening…")
    }
    BigNumber(all.perSecond.roundToInt(), Metro.Head, "messages a second", "from ${countOf(pairs.size, "device")}", "${all.repeated} % say nothing new")
    if (moment != null) SmallButton(if (over) "Play it again" else "Playing…") { if (over) round++ }
    val kinds = pairs.groupBy { it.second.meaning.kind }.entries
        // In the order of all since the page was opened, or they would change places all the time.
        .sortedByDescending { (_, same) -> same.sumOf { it.first.total } }.map { (kind, same) -> kind to same.sumOf { it.first.times.size } }
    val sum = kinds.sumOf { it.second }.coerceAtLeast(1)

    Heading("everybody at once")
    CrowdView(pairs, only) { clock }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        Dot.entries.filter { dot -> pairs.any { Dot.of(it.second) == dot } }.forEach { dot -> Legend(dot.color, "${dot.label} ${pairs.count { Dot.of(it.second) == dot }}") }
    }
    Small("Each line is a device, each dot a message, in the last ${TALK_MS / 1000} s. A full line calls all the time, a lonely dot only once. Brighter is nearer.")

    Heading("what they call")
    Small("In our words. The longer the bar, the more of the messages. Tap one to see who calls it.")
    kinds.forEach { (kind, count) ->
        key(kind) {
            val chosen = only == kind.name
            val same = pairs.filter { it.second.meaning.kind == kind }
            OpenBlock(chosen) {
                CallRow(kind, same.size, count.toFloat() / sum, chosen) { only = if (chosen) null else kind.name }
                if (chosen) Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(14.dp)) {
                    Few(same, FIRST_TALKERS) { _, (one, sight) -> key(one.id) { Lane(one, sight, { clock }, framed = true) { onDevice(one.id) } } }
                }
            }
        }
    }

    Heading("their rhythm")
    Small("Each stroke is one message, in the last ${TALK_MS / 1000} s; they enter on the right. Taller is nearer. The busiest first. Tap one to know more.")
    Few(pairs, FIRST_TALKERS) { _, (one, sight) -> key(one.id) { Lane(one, sight, { clock }) { onDevice(one.id) } } }
    Small("They repeat because nobody answers: each must be heard by whoever comes by, at any time. Your phone only listens, and misses some, so a real rhythm can be faster.")
}

private val CROWD_HEIGHT = 300.dp

/** All devices in one picture, which keeps its size: with many the lines get thinner. Those of one colour are together. */
@Composable
private fun CrowdView(pairs: List<Pair<Talker, Sight>>, /** The kind that stands out, if one was chosen. */ only: String?, clock: () -> Long) {
    val rows = remember(pairs) { pairs.sortedWith(compareBy({ Dot.of(it.second).ordinal }, { it.first.id })) }
    Canvas(Modifier.fillMaxWidth().height(CROWD_HEIGHT).semantics { contentDescription = "The messages of ${pairs.size} devices" }) {
        drawRect(Metro.Bar)
        val now = clock()
        val row = size.height / rows.size.coerceAtLeast(20)
        val tall = (row * 0.75f).coerceIn(1f, 8.dp.toPx())
        val wide = 2.5.dp.toPx()
        rows.forEachIndexed { i, (one, sight) ->
            val color = colorOf(sight)
            val bright = if (only != null && sight.meaning.kind.name != only) 0.12f else ((sight.level + 105) / 45f).coerceIn(0.35f, 1f)
            one.times.forEach { time ->
                val x = size.width * (1 - (now - time).toFloat() / TALK_MS)
                if (x in 0f..size.width - wide) drawRect(color, Offset(x, row * i + (row - tall) / 2), Size(wide, tall), alpha = bright)
            }
        }
    }
}

/** A sentence, as in a speech bubble, and how much of all it is. */
@Composable
private fun CallRow(kind: Kind, devices: Int, share: Float, chosen: Boolean, onTap: () -> Unit) {
    val color = Dot.entries.first { kind in it.kinds }.color
    Column(Modifier.fillMaxWidth().tap(label = if (chosen) "close" else "show who calls it", onClick = onTap), Arrangement.spacedBy(5.dp)) {
        Text("“${kind.call}”", fontSize = 20.sp, lineHeight = 26.sp, color = if (chosen) Metro.Strong else Metro.Ink)
        Box(Modifier.fillMaxWidth(share.coerceIn(0.01f, 1f)).height(10.dp).background(color))
        Small("${kind.label}: $devices, ${percentText(share * 100.0)} of the messages")
    }
}

/** The messages of one device as strokes that move to the left. [clock] is read only while drawing. */
@Composable
private fun Lane(one: Talker, sight: Sight, clock: () -> Long, /** In an open block, which is grey itself. */ framed: Boolean = false, onTap: () -> Unit) = Column(Modifier.fillMaxWidth().tap(label = "open the device", onClick = onTap), Arrangement.spacedBy(3.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
        Text(sight.title, Modifier.weight(1f), fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Small(sight.nearness)
    }
    val color = colorOf(sight)
    // From hardly heard to next to it.
    val tall = ((sight.level + 100) / 60f).coerceIn(0.2f, 1f)
    Canvas(Modifier.fillMaxWidth().height(32.dp)) {
        drawRect(if (framed) Metro.Paper else Metro.Bar)
        val now = clock()
        val wide = 2.5.dp.toPx()
        one.times.forEach { time ->
            val x = size.width * (1 - (now - time).toFloat() / TALK_MS)
            if (x in 0f..size.width - wide) drawRect(color, Offset(x, size.height * (1 - tall) / 2), Size(wide, size.height * tall))
        }
    }
    Small(listOfNotNull(one.beat?.let(::beatText) ?: "now and then", if (one.said == 1) "always the same" else "${one.said} different messages").joinToString(", "))
}
