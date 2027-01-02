package uk.co.ekult.around

import android.annotation.SuppressLint
import android.os.SystemClock
import android.telephony.CellInfo
import android.telephony.TelephonyManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private val STRENGTHS = listOf(-140.0 to "nothing", -115.0 to "weak", -100.0 to "fair", -85.0 to "strong", -50.0 to "best")
private val CLEANNESS = listOf(-10.0 to "lost", 0.0 to "noisy", 13.0 to "clear", 30.0 to "perfect")
/** The quality without its minus. */
private val BUSYNESS = listOf(3.0 to "empty", 6.0 to "quiet", 10.0 to "busy", 13.0 to "full")
private const val FIRST_NEIGHBOURS = 8

/** The antenna that serves the phone at this moment, and the others it hears. It asks only while on screen; what it hears goes into [OpenTape]. */
@SuppressLint("MissingPermission") // checked before the first page
@Composable
fun AntennaNowScreen(hidden: Boolean, onAll: () -> Unit) = Page {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    var mobile by remember { mutableStateOf<Mobile?>(null) }
    var looks by remember { mutableStateOf(Glimpses()) }
    val book by Surveys.book.collectAsStateWithLifecycle()
    val known = remember(book) { book.antennas() }
    LaunchedEffect(owner) {
        val phone = context.getSystemService(TelephonyManager::class.java)
        val onCells = object : TelephonyManager.CellInfoCallback() {
            override fun onCellInfo(cells: MutableList<CellInfo>) {
                cells.forEach { OpenTape.line("c", it.timestampMillis, it) }
                looks = looks.with(lookOf(System.currentTimeMillis(), cells.map { "c\t0\t$it" } + listOfNotNull(mobile?.let { "n\t0\t" + it.parts().joinToString("\t") { part -> part?.toString().orEmpty() } })))
            }
        }
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            fun write(now: Mobile) = OpenTape.line("n", SystemClock.elapsedRealtime(), *now.parts())
            OpenTape.use(context, "antennas", true)
            val watch = MobileWatch(context) { mobile = it; write(it) }
            try {
                runCatching { watch.start() }
                while (true) {
                    watch.tell()
                    watch.now?.let(::write)
                    runCatching { phone.requestCellInfoUpdate(context.mainExecutor, onCells) }
                    delay(Glimpses.EVERY_MS)
                }
            } finally {
                runCatching { watch.stop() }
                OpenTape.use(context, "antennas", false)
            }
        }
    }
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Title("antennas now")
    StillReading()
    val look = looks.last ?: return@Page Body("Asking…")
    val cell = look.serving
    if (cell == null) Body("No antenna serves your phone now.", warning = true)
    else {
        val met = metOf(cell, known)
        BigNumber(
            cell.power ?: 0, Metro.Head, "dBm, ${cell.power?.let(::powerText) ?: "not known"}", "${cell.operator}, ${cell.air()}",
            listOfNotNull(met?.let { "number ${it.number}" } ?: "new to you", met?.antenna?.mast?.takeIf { !hidden }?.let { "mast $it" }).joinToString(", "), width = 140.dp,
        )
        cell.power?.let { Ruler(it.toDouble(), STRENGTHS) }

        Heading("how far it is")
        val far = looks.advance
        Text(far?.let { farText(it.second).replaceFirstChar(Char::uppercase) } ?: "Not told yet", fontSize = 24.sp, lineHeight = 30.sp, color = if (far == null) Metro.Muted else Metro.Strong)
        far?.let { Way(it.second) }
        Small(
            (far?.let { "Told at ${secondsText(it.first)}. " } ?: "") +
                "Worked out from how long the signal travels. The phone knows it only while it talks with the antenna: turn Wi-Fi off and open a web page. Walls can make the way longer.",
        )

        cell.clean?.let {
            Heading("how clear it is")
            Ruler(it.toDouble(), CLEANNESS)
            Small("$it dB above the noise of all the others. A strong signal can still be unclear, where many antennas are heard.")
        }
    }

    if (cell != null) {
        Heading("quiet or busy")
        val quality = qualityNow(looks.all, look.time)
        val bustle = quality?.let(::bustleOf)
        Text(bustle?.says ?: "Cannot be told now", fontSize = 24.sp, lineHeight = 30.sp, color = bustle?.let(::bustleColor) ?: Metro.Muted)
        quality?.let { Ruler(-it.toDouble(), BUSYNESS) }
        Small(
            if (quality == null) "The signal must be clear for that, as it often is outside."
            else "A guess: the more it sends, the lower the quality of its signal, now $quality dB. Your own downloads count too. How many people use it is not told.",
        )
        metOf(cell, known)?.antenna?.mostly()?.let { Small("In your scans it was mostly ${it.label}.") }
    }

    Heading("4G or 5G")
    mobile.let { now ->
        Text(now?.let { it.reach?.says ?: "Neither 4G nor 5G" } ?: "Not told yet", fontSize = 24.sp, lineHeight = 30.sp, color = if (now?.reach == null) Metro.Muted else reachColor(now.reach!!))
        if (now?.reach == Reach.POSSIBLE) Small("Your phone shows the 5G sign, but that only means that this antenna can add it.")
        now?.power?.let { Ruler(it.toDouble(), STRENGTHS); Small("5G arrives with $it dBm.") }
        Channels(now?.joined.orEmpty())
        Small(
            if (now?.flows == true) "${now.megahertz} MHz together: the channels your phone has joined. Wider is faster."
            else "At rest: no mobile data flows. Load something without Wi-Fi, to see channels join.",
        )
        Together(looks)
        Small("How wide they were together, since you opened this.")
    }

    Heading("since you opened this")
    SinceThen(looks)

    Heading("heard at the same time")
    val all = (listOfNotNull(cell) + look.others).sortedByDescending { it.power ?: -140 }
    Small(if (look.others.isEmpty()) "No other antenna is told now." else "Your phone compares them all the time, to change to a better one. Weaker ones are often the same mast in another direction or frequency.")
    Few(all, FIRST_NEIGHBOURS) { _, one -> NeighbourLine(one, metOf(one, known)) }

    val met = cell?.let { metOf(it, known) }
    if (met != null) {
        Heading("when you met it before")
        val share = met.antenna.times * 100.0 / known.sumOf { it.times }.coerceAtLeast(1)
        Body("Since ${shortDayText(met.antenna.first)}, and ${percentText(share)} of the time in your scans. At best ${met.antenna.best} dBm.")
        met.antenna.place?.let { place ->
            val marks = remember(met.number, met.antenna.id, place) { listOf(Mark(0, "${met.number}", place)) }
            PlacesMap(marks, null, hidden, "Where your phone heard it best, not where it stands.")
        }
    }
    OpenRow("all until now: ${known.size}", listOf(Say("every antenna that served your phone, on a map"))) { onAll() }
}

/** You on the left, the antenna on the right, as far as it is. */
@Composable
private fun Way(advance: Int) {
    val metres = metresOf(advance)
    val most = listOf(500, 1_000, 2_000, 5_000, 10_000, 100_000).first { it >= metres.last }
    Canvas(Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = farText(advance) }) {
        val y = size.height - 8.dp.toPx()
        val edge = 8.dp.toPx()
        val wide = size.width - 2 * edge
        drawLine(Metro.Faint, Offset(edge, y), Offset(edge + wide, y), 2.dp.toPx())
        drawCircle(Metro.Ink, 6.dp.toPx(), Offset(edge, y))
        val from = edge + wide * metres.first / most
        val to = edge + wide * metres.last / most
        drawRect(Metro.Strong, Offset(from, y - 4.dp.toPx()), Size((to - from).coerceAtLeast(3.dp.toPx()), 8.dp.toPx()))
        // A mast in the middle of where it can be.
        val x = (from + to) / 2
        drawLine(Metro.Strong, Offset(x, y), Offset(x, 4.dp.toPx()), 3.dp.toPx())
        drawLine(Metro.Strong, Offset(x - 7.dp.toPx(), 6.dp.toPx()), Offset(x + 7.dp.toPx(), 6.dp.toPx()), 3.dp.toPx())
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Small("you")
        Small(metresText(most))
    }
}

/** The signal of the last minutes, in the colour of the cell that gave it. */
@Composable
private fun SinceThen(looks: Glimpses) {
    Canvas(Modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = "Signal since the page was opened, ${looks.ids.size} cells" }) {
        drawRect(Metro.Bar)
        val slots = looks.all.size.coerceAtLeast(60)
        val step = size.width / slots
        looks.all.forEachIndexed { i, look ->
            val cell = look.serving ?: return@forEachIndexed
            val part = cell.power?.let { ((it + 140) / 80f).coerceIn(0.05f, 1f) } ?: 0.05f
            drawRect(
                cellColor(looks.ids.indexOf(cell.id)), Offset(size.width - (looks.all.size - i) * step, size.height * (1 - part)),
                Size((step - 1.dp.toPx()).coerceAtLeast(1f), size.height * part),
            )
        }
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        looks.ids.take(CELL_COLORS.size).forEachIndexed { i, id ->
            val air = looks.all.lastOrNull { it.serving?.id == id }?.serving?.air()
            Legend(cellColor(i), listOfNotNull("${'A' + i}", air).joinToString(" "))
        }
    }
    if (looks.handovers.isEmpty()) Small("Not passed on yet. Walk, or take a tram: a new colour is a new antenna.")
    looks.handovers.takeLast(5).asReversed().forEach { Small("${secondsText(it.time)}: passed on from ${'A' + it.from % 26} to ${'A' + it.to % 26}", Metro.Ink) }
}

@Composable
private fun NeighbourLine(cell: Cell, met: KnownCell?) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
    val color = if (cell.serving) Metro.Strong else Metro.Ink
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        val who = if (cell.serving) "yours" else met?.let { "probably number ${it.number}" } ?: "never served you"
        Text("${cell.air()}, $who", Modifier.weight(1f), fontSize = 18.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${cell.power ?: "–"} dBm", fontSize = 18.sp, color = color, maxLines = 1)
    }
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        drawRect(Metro.Bar)
        drawRect(if (cell.serving) Metro.Strong else Accent.MAGENTA.color, size = Size(size.width * (((cell.power ?: -140) + 140) / 80f).coerceIn(0.01f, 1f), size.height))
    }
}

fun bustleColor(bustle: Bustle) = when (bustle) {
    Bustle.QUIET -> Accent.LIME
    Bustle.SOME -> Accent.YELLOW
    Bustle.BUSY -> Accent.ORANGE
}.color

fun reachColor(reach: Reach) = when (reach) {
    Reach.NONE -> Accent.STEEL
    Reach.POSSIBLE -> Accent.CYAN
    Reach.HEARD -> Accent.YELLOW
    Reach.USED -> Accent.LIME
}.color

/** What the usual picture has room for, in MHz: three channels of 4G. */
private const val ROOM = 60

/** One next to the other, each as wide as it is. Always as high, as they come and go every second. */
@Composable
private fun Channels(widths: List<Int>) = Row(Modifier.fillMaxWidth().height(44.dp).background(Metro.Bar), Arrangement.spacedBy(3.dp)) {
    val room = maxOf(ROOM * 1000, widths.sum())
    widths.forEach { width ->
        Box(Modifier.weight(width.toFloat()).fillMaxHeight().background(if (isWide(width)) Accent.LIME.color else Accent.VIOLET.color), Alignment.Center) {
            Text("${width / 1000}", fontSize = 18.sp, color = if (isWide(width)) Color.Black else Color.White, maxLines = 1)
        }
    }
    if (room > widths.sum()) Spacer(Modifier.weight((room - widths.sum()).toFloat()))
}

/** How much was joined, in the colour of what there was of 5G. */
@Composable
private fun Together(looks: Glimpses) {
    val most = maxOf(ROOM, looks.all.maxOfOrNull { it.mobile?.megahertz ?: 0 } ?: 0)
    Canvas(Modifier.fillMaxWidth().height(70.dp).semantics { contentDescription = "Width of the channels since the page was opened" }) {
        drawRect(Metro.Bar)
        val step = size.width / looks.all.size.coerceAtLeast(60)
        looks.all.forEachIndexed { i, look ->
            val mobile = look.mobile ?: return@forEachIndexed
            val part = (mobile.megahertz.toFloat() / most).coerceIn(0.03f, 1f)
            drawRect(mobile.reach?.let(::reachColor) ?: Metro.Faint, Offset(size.width - (looks.all.size - i) * step, size.height * (1 - part)), Size((step - 1.dp.toPx()).coerceAtLeast(1f), size.height * part))
        }
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) { Reach.entries.forEach { Legend(reachColor(it), it.label) } }
}
