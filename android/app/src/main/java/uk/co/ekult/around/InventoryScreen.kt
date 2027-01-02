package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Each source has its own colour, so that the small graphs are told apart. */
val Sense.color: Color get() = when (this) {
    Sense.SKY -> Accent.CYAN
    Sense.CELLS -> Accent.MAGENTA
    Sense.MOBILE -> Accent.VIOLET
    Sense.MAGNET -> Accent.RED
    Sense.TILT, Sense.TURN -> Accent.MAUVE
    Sense.SHAKE -> Accent.ORANGE
    Sense.LIGHT -> Accent.AMBER
    Sense.PHONE -> Accent.STEEL
    Sense.PLACE -> Accent.GREEN
    Sense.BLUETOOTH -> Accent.COBALT
    Sense.WIFI, Sense.LOAD, Sense.OWN -> Accent.TEAL
}.color

private enum class Span(val label: String) { DAY("a whole day"), SCAN("long scans"), OPEN("while the app was open") }

/** All that is recorded, as one picture: a small graph for each source, over the same time. A tap on one explains it. */
@Composable
fun InventoryScreen(kept: List<Kept>, hidden: Boolean, onPage: (String) -> Unit) = Page {
    val context = LocalContext.current
    Title("what is recorded")
    OpenRow("right now", listOf(Say("the same, live: move the phone and see"))) { onPage(Pages.LIVE) }
    OpenRow("satellites", listOf(Say("the sky above you, live: for outside"))) { onPage(Pages.SATELLITES) }
    OpenRow("Bluetooth now", listOf(Say("who calls, what for, and how often"))) { onPage(Pages.TALK) }
    OpenRow("antennas now", listOf(Say("which one serves your phone, and how far it is"))) { onPage(Pages.ANTENNA_NOW) }
    OpenRow("antennas until now", listOf(Say("all that served it, and where", quiet = true))) { onPage(Pages.ANTENNAS) }
    OpenRow("records", listOf(Say("brightest, fastest, most magnetic…", quiet = true))) { onPage(Pages.RECORDS) }
    Heading("one time, seen by every sense")
    var of by rememberSaveable { mutableStateOf(Span.DAY) }
    var at by rememberSaveable { mutableLongStateOf(0) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Chips(Span.entries, of.ordinal, { it.label }) { of = it }
    if (of == Span.DAY) return@Page DayBlock(open) { open = if (open == it) null else it }
    val live = of == Span.OPEN
    // What was measured until now must be there too, so its file is ended first.
    val opened by produceState<List<Long>?>(null, live) {
        if (live) value = withContext(Dispatchers.IO) { OpenTape.cut(); OpenTape.starts(context, 0).reversed() }
    }
    val times = if (live) opened else kept.map { it.at }
    if (times == null) {
        Body("Reading…")
        return@Page
    }
    if (times.isEmpty()) {
        Body(if (live) "Nothing yet. It is recorded since 2 January 2027." else "No long scan yet. A walk makes them.")
        return@Page
    }
    val shownAt = if (at in times) at else times.first()
    Chips(times, times.indexOf(shownAt), ::whenText) { at = it }
    val traces by produceState<List<Trace>?>(null, shownAt, live) {
        value = null
        value = withContext(Dispatchers.IO) {
            val text = if (live) OpenTape.logText(context, shownAt) else Recordings.logText(context, shownAt)
            text?.let { tracesOf(it.lineSequence()) }.orEmpty().let { all ->
                if (live) all.map { if (it.count == 0) it.copy(says = "Not measured then: only some pages do, as \"right now\".") else it } else all
            }
        }
    }
    val all = traces
    if (all == null) {
        Body("Reading…")
        return@Page
    }
    if (all.isEmpty()) {
        Body(if (live) "This file cannot be read." else "This scan has no raw log.")
        return@Page
    }
    Small("All graphs run over the same ${span(kept.find { !live && it.at == shownAt }?.length ?: (all.maxOf { it.steps.size } * STEP_MS))}, from left to right: what changes together stands above each other. Tap one.")
    val (shown, unseen) = all.partition { it.sense.use != null }
    listOf("on no page until now" to unseen, "already used" to shown).forEach { (title, group) ->
        Heading(title)
        group.forEach { trace ->
            val name = trace.sense.name
            key(name, shownAt) { TraceBlock(trace, open == name, hidden) { open = if (open == name) null else name } }
        }
    }
    Small("${countText(all.sumOf { it.count })} lines in ${if (live) "this file" else "this scan"}. The short scans record the same, but GPS and satellites only every 15 minutes. Sound is never recorded.")
}

/** Everything saved of a day together: long scans, short ones, and while the app was open. */
@Composable
private fun DayBlock(open: String?, onTap: (String) -> Unit) {
    val context = LocalContext.current
    val book by Surveys.book.collectAsStateWithLifecycle()
    CountOpen()
    StillReading()
    val days by produceState(emptyList<LocalDate>(), book) { value = withContext(Dispatchers.IO) { WholeDays.all(context) } }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    if (days.isEmpty()) return Body("Nothing read yet.")
    val day = days.find { "$it" == chosen } ?: days.first()
    Chips(days, days.indexOf(day), ::dayText) { chosen = "$it" }
    val whole by produceState<WholeDay?>(null, day, book) { value = withContext(Dispatchers.IO) { WholeDays.read(context, day) } }
    val all = whole ?: return Body("Reading…")
    Small("From 0:00 to 24:00, all that was saved: long scans, short ones, and while the app was open. Each bar is the most in 10 minutes. Tap one.")
    Sense.entries.filter { it.measure.isNotEmpty() }.forEach { sense ->
        val values = all.of(sense)
        val told = values.filterNotNull()
        fun says(ten: Int) = "${WholeDay.clock(ten)}: ${amountOf(values[ten]!!)} ${sense.unit.ifEmpty { sense.measure }}"
        val heights = values.map { value -> value?.let { (it - sense.floor).coerceAtLeast(0.0) } }
        key(sense, day) {
            OpenBlock(open == sense.name) {
                Column(Modifier.fillMaxWidth().tap(label = if (open == sense.name) "close" else "explain") { onTap(sense.name) }, Arrangement.spacedBy(6.dp)) {
                    Text(sense.label, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Light)
                    if (open != sense.name && told.isNotEmpty()) Spark(heights, sense.color)
                    Text(
                        if (told.isEmpty()) "Nothing on this day." + (sense.since?.let { " It is recorded since $it." } ?: "") else "The most at ${says(values.indices.filter { values[it] != null }.maxBy { values[it]!! })}.",
                        fontSize = 16.sp, lineHeight = 21.sp, color = if (told.isEmpty()) Metro.Muted else Metro.Ink,
                    )
                }
                if (open == sense.name) Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(14.dp)) {
                    if (told.isNotEmpty()) Columns(heights, ::says, sense.measure, listOf(0 to "0:00", 36 to "6:00", 72 to "12:00", 108 to "18:00"), missing = "nothing saved then", color = sense.color)
                    Small(sense.about, Metro.Ink)
                }
            }
        }
    }
    Small("How the phone is held has no height to draw: it is in the long scans and while the app was open.")
}

@Composable
private fun TraceBlock(trace: Trace, open: Boolean, hidden: Boolean, onTap: () -> Unit) = OpenBlock(open) {
    val sense = trace.sense
    Column(Modifier.fillMaxWidth().tap(label = if (open) "close" else "explain", onClick = onTap), Arrangement.spacedBy(6.dp)) {
        Text(sense.label, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Light)
        if (!open) Spark(trace.heights(), sense.color)
        if (trace.shares.isNotEmpty()) ShareBar(trace.shares)
        Text(trace.says, fontSize = 16.sp, lineHeight = 21.sp, color = if (trace.count == 0) Metro.Muted else Metro.Ink)
    }
    if (open) Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(14.dp)) {
        if (trace.steps.any { it != null }) {
            Small("${sense.measure}, every 10 s; tap a bar")
            Columns(
                trace.heights(), trace::stepText, sense.measure,
                labels = (0..trace.steps.lastIndex step 12).map { it to span(it * STEP_MS) }, missing = "nothing written then",
            )
        }
        if (trace.sky.isNotEmpty()) SkyView(trace.sky)
        Small(sense.about, Metro.Ink)
        Small("Used for: ${sense.use ?: "only the pages from here."}")
        if (trace.raw.isNotEmpty()) {
            if (hidden) Small("The raw lines are not shown while names are hidden.")
            else {
                Small("The first of ${countOf(trace.count, "line")}, as written (time in ms first):")
                trace.raw.forEach { Mono(it.drop(2).replace("\t", "  ").let { text -> if (text.length > MOST_RAW) text.take(MOST_RAW) + "…" else text }) }
            }
        }
    }
}

private const val MOST_RAW = 400

/** As far above the lowest that makes sense for it. */
fun Trace.heights() = steps.map { value -> value?.let { (it - sense.floor).coerceAtLeast(0.0) } }

/** A small graph without words: what it tells is written below it. */
@Composable
fun Spark(values: List<Double?>, color: Color, /** What fills it at least, so that small changes stay small. */ usual: Double = 0.1) {
    val most = values.maxOfOrNull { it ?: 0.0 }?.coerceAtLeast(usual) ?: return
    Canvas(Modifier.fillMaxWidth().height(44.dp)) {
        drawRect(Metro.Bar)
        val step = size.width / values.size
        values.forEachIndexed { i, value ->
            if (value == null) return@forEachIndexed
            val height = (size.height * value / most).toFloat().coerceAtLeast(1.5.dp.toPx())
            drawRect(color, Offset(i * step, size.height - height), Size((step - 1.dp.toPx()).coerceAtLeast(1f), height))
        }
    }
}

private val SHARES = listOf(Accent.VIOLET, Accent.STEEL, Accent.MAUVE)

@Composable
private fun ShareBar(shares: List<Pair<String, Int>>) {
    Row(Modifier.fillMaxWidth().height(28.dp)) {
        shares.forEachIndexed { i, (_, part) -> if (part > 0) Box(Modifier.weight(part.toFloat()).height(28.dp).background(SHARES[i % SHARES.size].color)) }
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) { shares.forEachIndexed { i, (name, _) -> Legend(SHARES[i % SHARES.size].color, name) } }
}

val SYSTEM_COLORS = listOf("GPS" to Accent.CYAN, "Galileo" to Accent.AMBER, "GLONASS" to Accent.MAGENTA, "BeiDou" to Accent.GREEN, "NavIC" to Accent.ORANGE, "QZSS" to Accent.VIOLET, "SBAS" to Accent.MAUVE, "other" to Accent.STEEL)

/** The sky from below: north is up, the rim is the horizon, the middle is above the head. */
@Composable
private fun SkyView(sky: List<Satellite>) {
    val colors = SYSTEM_COLORS.toMap()
    val used = sky.count { it.used }
    Small(if (used == 0) "The satellites that were in the sky. None could be used." else "The sky when most were used. Full: used ($used). Ring: not used.")
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Canvas(Modifier.fillMaxWidth(0.9f).aspectRatio(1f).semantics { contentDescription = "$used of ${sky.size} satellites used" }) {
            val radius = size.minDimension / 2 - 8.dp.toPx()
            listOf(1f, 2 / 3f, 1 / 3f).forEach { drawCircle(Metro.Faint, radius * it, style = Stroke(1.dp.toPx())) }
            drawLine(Metro.Faint, center.copy(y = center.y - radius), center.copy(y = center.y + radius), 1.dp.toPx())
            drawLine(Metro.Faint, center.copy(x = center.x - radius), center.copy(x = center.x + radius), 1.dp.toPx())
            sky.sortedBy { it.used }.forEach { one ->
                val angle = Math.toRadians(one.direction)
                val far = radius * (1 - one.height.coerceIn(0.0, 90.0) / 90)
                val spot = Offset((center.x + far * sin(angle)).toFloat(), (center.y - far * cos(angle)).toFloat())
                val color = (colors[one.system] ?: Accent.STEEL).color
                // The stronger, the larger: 50 is very strong.
                val dot = (4 + 7 * (one.strength / 50).coerceIn(0.0, 1.0)).dp.toPx()
                if (one.used) drawCircle(color, dot, spot) else drawCircle(color, dot, spot, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
    Small("Up is north, the rim is the horizon, the middle is above you. Larger is stronger.")
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        SYSTEM_COLORS.forEach { (name, accent) -> sky.count { it.system == name }.takeIf { it > 0 }?.let { Legend(accent.color, "$name $it") } }
    }
}
