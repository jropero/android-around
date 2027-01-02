package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StillReading() {
    val left by Surveys.reading.collectAsStateWithLifecycle()
    if (left > 0) Small("Reading ${countOf(left, "scan")}…", Metro.Strong)
}

/** The pages about all scans also count what was measured until now while the app was open. */
@Composable
fun CountOpen() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { Surveys.countOpen(context) } }
}

val CELL_COLORS = listOf(Accent.CYAN, Accent.MAGENTA, Accent.LIME, Accent.ORANGE, Accent.VIOLET, Accent.YELLOW, Accent.TEAL, Accent.RED, Accent.BROWN, Accent.PINK)
fun cellColor(i: Int) = (CELL_COLORS.getOrNull(i) ?: Accent.STEEL).color
private fun Antenna.air() = mhz?.let { "$it MHz" } ?: if (modern) "5G" else "other"
private const val FIRST_CELLS = 10

/** The cells of the mobile network that served the phone: in one scan, and in all. */
@Composable
fun AntennasScreen(hidden: Boolean, onNow: () -> Unit) = Page {
    val book by Surveys.book.collectAsStateWithLifecycle()
    val all = remember(book) { book.antennas() }
    CountOpen()
    Title("antennas until now")
    OpenRow("antennas now", listOf(Say("the one that serves your phone at this moment"))) { onNow() }
    StillReading()
    if (all.isEmpty()) return@Page Body("None read yet.")
    val masts = remember(all) { all.mapNotNull { one -> one.mast?.let { one.operator to it } }.distinct().size }
    Pair2(
        { Tile("cells", "${all.size}", it, Accent.MAGENTA.color, detail = "served your phone") },
        { Tile("masts", "about $masts", it, detail = "by their numbers") },
    )
    Small("A mast has several cells: one for each direction and frequency. Your phone is always with one, and is passed on as you move.")

    val scans = remember(book) { book.long.filter { it.antennas.isNotEmpty() }.asReversed() }
    if (scans.isNotEmpty()) {
        Heading("passed from one to the next")
        var at by rememberSaveable { mutableLongStateOf(scans.first().at) }
        val scan = scans.find { it.at == at } ?: scans.first()
        Chips(scans, scans.indexOf(scan), { whenText(it.at) }) { at = it.at }
        key(scan.at) { Ribbon(scan) }
    }

    Heading("frequencies")
    val total = all.sumOf { it.times }.coerceAtLeast(1)
    Bars(all.groupBy { it.air() }.map { (air, same) -> same.sumOf { it.times }.let { Part(air, it, it * 100.0 / total) } }.sortedByDescending { it.percent })
    Small("How often your phone was on each. Low ones reach far and through walls, high ones carry more but not as far.")

    Heading("quiet or busy")
    val told = remember(all) { all.withIndex().mapNotNull { (i, one) -> one.mostly()?.let { Triple(i, one, it) } } }
    if (told.isEmpty()) Small("Not known of any yet: the signal must be clear for that.")
    else {
        val kinds = Bustle.entries.filter { kind -> told.any { it.third == kind } }
        Bars(kinds.map { kind -> told.count { it.third == kind }.let { Part(kind.label, it, it * 100.0 / told.size) } })
        Small("How ${countOf(told.size, "antenna")} seemed, mostly. A guess from the quality of a clear signal; of the others it cannot be told.")
        var bustle by rememberSaveable { mutableStateOf<String?>(null) }
        val kind = kinds.find { it.name == bustle } ?: kinds.last()
        Chips(kinds, kinds.indexOf(kind), { it.label }) { bustle = it.name }
        val dots = remember(told, kind) { told.filter { it.third == kind }.mapNotNull { (i, one) -> one.place?.let { Mark(i.toLong(), "${i + 1}", it) } } }
        key(kind) { PlacesMap(dots, null, hidden, "Where your phone heard them best, by their number in the list below.") }
    }

    Heading("4G or 5G")
    val spots = remember(book) { book.allSpots() }
    if (spots.isEmpty()) Small("Nothing yet: it is recorded since 2 January 2027.")
    else {
        val sum = spots.sumOf { it.times }
        val levels = Reach.entries.filter { reach -> spots.any { it.reach == reach.ordinal } }
        Bars(levels.map { reach -> spots.filter { it.reach == reach.ordinal }.sumOf { it.times }.let { Part(reach.label, it, it * 100.0 / sum) } })
        Small("What your phone really had, in each minute of a long scan or of a page about it, and in each short scan. 5G is mostly added only while much data flows.")
        var level by rememberSaveable { mutableStateOf<Int?>(null) }
        val reach = levels.find { it.ordinal == level } ?: levels.last()
        Chips(levels, levels.indexOf(reach), { it.label }) { level = it.ordinal }
        val dots = remember(spots, reach) { spots.filter { it.reach == reach.ordinal }.mapIndexedNotNull { i, one -> one.place?.let { Mark(i.toLong(), "${one.times}", it) } } }
        key(reach) { PlacesMap(dots, null, hidden, "Where it was so, and how often.") }
    }

    Heading("where you heard them best")
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    val marks = remember(all) { all.mapIndexedNotNull { i, one -> one.place?.let { Mark(i.toLong(), "${i + 1}", it) } } }
    PlacesMap(marks, chosen, hidden, "Where your phone was, not where the mast stands. Tap a dot.") { under -> chosen = under.firstOrNull() }
    chosen?.toInt()?.let { i -> all.getOrNull(i)?.let { CellLine(i, it, total, hidden, strong = true) } }

    Heading("the most used")
    Few(all, FIRST_CELLS) { i, one -> CellLine(i, one, total, hidden) }
}

/** Not the number of its mast while names are hidden: it can be looked up. Its number in the list, how often it served, and how strong it was at best. */
@Composable
private fun CellLine(i: Int, one: Antenna, total: Int, hidden: Boolean, strong: Boolean = false) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Text("${i + 1}  ${one.operator.ifEmpty { "no name" }}, ${one.air()}", Modifier.weight(1f), fontSize = 18.sp, color = if (strong) Metro.Strong else Metro.Ink)
        Text(percentText(one.times * 100.0 / total), fontSize = 18.sp, color = Metro.Muted)
    }
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        drawRect(Metro.Bar)
        drawRect(Accent.MAGENTA.color, size = Size((size.width * one.times / total).coerceAtLeast(2.dp.toPx()), size.height))
    }
    Small(listOfNotNull("at best ${one.best} dBm".takeIf { one.best != 0 }, "since ${shortDayText(one.first)}", one.mostly()?.let { "seems ${it.label}" }, one.mast?.takeIf { !hidden }?.let { "mast $it" }).joinToString(" · "))
}

/** A bar every 10 s: as high as the signal, in the colour of the cell. */
@Composable
private fun Ribbon(scan: Survey) {
    var chosen by rememberSaveable { mutableIntStateOf(scan.cells.indices.maxByOrNull { scan.powers[it].let { p -> if (p == 0) -999 else p } } ?: 0) }
    fun says(step: Int): String {
        val cell = scan.antennas.getOrNull(scan.cells.getOrElse(step) { -1 }) ?: return "${span(step * STEP_MS)}: nothing read"
        return "${span(step * STEP_MS)}: ${'A' + scan.cells[step] % 26}, ${cell.air()}" + scan.powers[step].let { if (it == 0) "" else ", $it dBm" }
    }
    val changes = scan.cells.filter { it >= 0 }.zipWithNext().count { (a, b) -> a != b }
    Body("${countOf(scan.antennas.size, "cell")}, and ${countOf(changes, "change")}.")
    Text(says(chosen), fontSize = 18.sp, color = Metro.Strong)
    Canvas(
        Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = "Signal of the serving cell over the scan, ${scan.antennas.size} cells" }
            .pointerInput(scan) { detectTapGestures { chosen = (it.x / size.width * scan.cells.size).toInt().coerceIn(0, scan.cells.lastIndex) } },
    ) {
        val step = size.width / scan.cells.size
        drawRect(Metro.Bar)
        scan.cells.forEachIndexed { i, cell ->
            if (cell < 0) return@forEachIndexed
            // -140 dBm is nothing, -60 very strong; an unknown one is only a foot.
            val part = if (scan.powers[i] == 0) 0.05f else ((scan.powers[i] + 140) / 80f).coerceIn(0.05f, 1f)
            drawRect(if (i == chosen) Metro.Ink else cellColor(cell), Offset(i * step, size.height * (1 - part)), Size((step - 1.dp.toPx()).coerceAtLeast(1f), size.height * part))
        }
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        scan.antennas.take(CELL_COLORS.size).forEachIndexed { i, one -> Legend(cellColor(i), "${'A' + i} ${one.air()}") }
        if (scan.antennas.size > CELL_COLORS.size) Legend(Accent.STEEL.color, "others")
    }
    Small("Higher is a stronger signal. A new colour is a new antenna.")
}

/** What is usual, to compare a record with: from low to high, drawn at equal distances. */
private val USUAL = mapOf(
    Feat.LIGHT to listOf(0.0 to "dark", 300.0 to "room", 10_000.0 to "cloudy day", 100_000.0 to "sun"),
    Feat.MAGNET to listOf(0.0 to "none", 25.0 to "Earth, least", 65.0 to "Earth, most", 200.0 to "near iron", 3_000.0 to "magnet"),
    Feat.SPEED to listOf(0.0 to "still", 5.0 to "walk", 20.0 to "bicycle", 50.0 to "town", 120.0 to "train"),
)

private fun valueText(value: Double) = if (value < 10) "%.1f".format(Locale.UK, value).removeSuffix(".0") else countText(value.roundToInt())

/** The most of each, in everything that was saved: long scans, short ones, and while the app was open. */
@Composable
fun RecordsScreen(hidden: Boolean, onScan: (Kept) -> Unit, kept: List<Kept>, snaps: List<Snap>) = Page {
    val book by Surveys.book.collectAsStateWithLifecycle()
    CountOpen()
    Title("records")
    StillReading()
    val best = remember(book) { book.records() }
    if (best.isEmpty()) return@Page Body("None read yet.")
    Small("The most of each, in all that was saved: long scans, short ones, and while the app was open. One bar is an hour with something measured, or a day when there are many; the oldest on the left. Tap it.")
    best.forEachIndexed { i, record ->
        val feat = record.feat
        val scan = record.scan?.let { at -> kept.find { it.at == at } ?: snaps.find { it.at == at }?.kept }
        val bars = remember(book, feat) { book.bars(feat) }
        val color = feat.sense?.color ?: Sense.CELLS.color
        key(feat) {
            Tile(
                "${i + 1}  ${feat.label}", "${valueText(record.value)} ${feat.unit}",
                Modifier.fillMaxWidth().tap(enabled = scan != null, label = "open the scan") { scan?.let(onScan) },
                color, ink = if (contrast(color, Color.White) < 3f) Color.Black else Color.White,
                detail = if (record.scan == null) "measured while the app was open, ${whenText(record.at)}" else whenText(record.at),
            )
            USUAL[feat]?.let { Ruler(record.value, it) }
            if (feat == Feat.SHAKE || feat == Feat.SPEED) Small("Taken over 10 s: \"right now\" can show more for a moment.")
            if (bars.size > 1) Columns(bars.map { it.value }, { n -> "${whenText(bars[n].at)}: ${valueText(bars[n].value)} ${feat.unit}" }, feat.label)
            if (feat == Feat.CELLS) Small("Here a bar is a long scan: only those are equally long.")
        }
    }
    Heading("where")
    val marks = best.mapIndexedNotNull { i, record -> record.place?.let { Mark(i.toLong(), "${i + 1}", it) } }
    PlacesMap(marks, null, hidden, "The numbers are those of the records.")
}

/** Where a value is among things that are known. */
@Composable
fun Ruler(value: Double, usual: List<Pair<Double, String>>) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
    val next = usual.indexOfFirst { it.first > value }
    val last = usual.lastIndex
    val part = if (next < 0) 1f else if (next == 0) 0f else {
        val (from, to) = usual[next - 1].first to usual[next].first
        (next - 1 + ((value - from) / (to - from)).toFloat()) / last
    }
    Canvas(Modifier.fillMaxWidth().height(24.dp).semantics { contentDescription = "compared with: " + usual.joinToString { it.second } }) {
        val y = size.height / 2
        val edge = 8.dp.toPx()
        val wide = size.width - 2 * edge
        drawLine(Metro.Faint, Offset(edge, y), Offset(edge + wide, y), 2.dp.toPx())
        usual.indices.forEach { i -> drawCircle(Metro.Faint, 4.dp.toPx(), Offset(edge + wide * i / last, y)) }
        drawCircle(Metro.Strong, 8.dp.toPx(), Offset(edge + wide * part, y))
    }
    Row(Modifier.fillMaxWidth()) {
        usual.forEachIndexed { i, (_, name) ->
            // The ends have half the room, so that each name is at its point.
            Text(
                name, Modifier.weight(if (i == 0 || i == last) 0.5f else 1f), fontSize = 14.sp, lineHeight = 17.sp, color = Metro.Muted, fontWeight = FontWeight.Normal,
                textAlign = if (i == 0) TextAlign.Start else if (i == last) TextAlign.End else TextAlign.Center,
            )
        }
    }
}
