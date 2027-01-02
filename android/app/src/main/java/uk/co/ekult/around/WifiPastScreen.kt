package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DEVICES_COLOR = Accent.VIOLET.color
private val BUSY_COLOR = Accent.ORANGE.color
private const val DAYS_SHOWN = 14
private const val FIRST_NETWORKS = 12
private val HOUR_LABELS = listOf(0 to "0:00", 6 to "6:00", 12 to "12:00", 18 to "18:00")
private val ROW_DAY = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH)

private enum class PastOrder(val label: String) { HEARD("most heard"), DEVICES("most devices"), BUSY("fullest channel") }

private fun hourText(hour: Int) = "$hour:00 to ${hour + 1}:00"
private fun oneDigit(value: Double) = "%.1f".format(Locale.UK, value).removeSuffix(".0")

@Composable
private fun ReadingPast() {
    val left by WifiPast.reading.collectAsStateWithLifecycle()
    if (left > 0) Small("Reading ${countOf(left, "scan")}…", Metro.Strong)
}

/** The networks that are heard again and again, with what they told in all scans. */
@Composable
fun WifiPastScreen(onOpen: (String) -> Unit) = Page {
    val book by WifiPast.book.collectAsStateWithLifecycle()
    val hidden by Hide.on.collectAsStateWithLifecycle()
    Title("networks until now")
    ReadingPast()
    if (hidden) return@Page HiddenNote()
    val all = remember(book) { book.networks() }
    val often = remember(all) { all.filter { it.scans >= PAST_ENOUGH || it.own } }
    if (often.isEmpty()) return@Page Body("None was heard in $PAST_ENOUGH scans yet.")
    Body("${countOf(often.size, "network")} around you again and again, in ${countText(book.scans)} scans. A time with the app open counts as one.")
    Small("${countText(all.size - often.size)} others were only passed by.")
    often.find { it.own }?.let { own ->
        Heading("yours")
        PastRow(own) { onOpen(own.family) }
    }
    Heading("the others")
    var order by rememberSaveable { mutableStateOf(PastOrder.HEARD) }
    Chips(PastOrder.entries, order.ordinal, { it.label }) { order = it }
    val others = remember(often, order) {
        often.filter { !it.own }.sortedByDescending {
            when (order) {
                PastOrder.HEARD -> it.scans.toDouble()
                PastOrder.DEVICES -> it.devices ?: -1.0
                PastOrder.BUSY -> it.busy ?: -1.0
            }
        }
    }
    Small("The strip is the day from 0:00 to 24:00: the brighter, the fuller its channel.")
    Few(others, FIRST_NETWORKS) { _, one -> key(one.family) { PastRow(one) { onOpen(one.family) } } }
}

@Composable
private fun PastRow(one: PastNetwork, onClick: () -> Unit) = Column(Modifier.fillMaxWidth().tap(onClick = onClick), Arrangement.spacedBy(4.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Text(one.name, Modifier.weight(1f), fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis)
        one.devices?.let { Text(countTextOf(it), fontSize = 16.sp, color = Metro.Ink) }
        one.busy?.let { Text(percentText(it), fontSize = 16.sp, color = BUSY_COLOR) }
    }
    val fullest = remember(one) { one.told.maxByOrNull { it.second.total.meanBusy ?: 0.0 }?.second }
    if (fullest != null) HeatRow(List(24) { fullest.hour(it).meanBusy }, 100.0, BUSY_COLOR, Modifier.fillMaxWidth().height(12.dp))
    Small("heard in ${countOf(one.scans, "scan")}" + if (fullest == null) ", does not tell how busy it is" else "")
}

/** From dark to [color]; what is not known is left out. */
private fun heat(value: Double, most: Double, color: Color) = lerp(Metro.Bar, color, (0.15f + 0.85f * (value / most).toFloat()).coerceIn(0f, 1f))

@Composable
private fun HeatRow(values: List<Double?>, most: Double, color: Color, modifier: Modifier) = Canvas(modifier) {
    val step = size.width / values.size
    values.forEachIndexed { i, value ->
        if (value == null) drawRect(Metro.Faint, Offset(i * step, size.height - 1.dp.toPx()), Size(step, 1.dp.toPx()))
        else drawRect(heat(value, most, color), Offset(i * step, 0f), Size(step - 1.dp.toPx(), size.height))
    }
}

/** Nearly black for the lowest, past [color] towards white for the highest: so small differences are seen too. [part]: 0 to 1. */
private fun glow(part: Float, color: Color) =
    if (part < 0.65f) lerp(lerp(Color.Black, color, 0.22f), color, part / 0.65f) else lerp(color, Color.White, (part - 0.65f) / 0.35f * 0.6f)

/** A row for each day, a column for each hour, in colours from the lowest to the highest that there was. A tap tells what it was. */
@Composable
private fun HeatMap(days: List<LocalDate>, value: (LocalDate, Int) -> Double?, color: Color, about: String, says: (Double) -> String) {
    val values = remember(days, value) { days.map { day -> List(24) { value(day, it) } } }
    val told = values.flatten().filterNotNull().ifEmpty { return Small("Not known yet.") }
    val (least, most) = told.min() to told.max()
    fun part(value: Double) = if (most - least < 0.01) 1f else ((value - least) / (most - least)).toFloat()
    val peak = values.indices.maxBy { row -> values[row].maxOf { it ?: -1.0 } }
    var chosen by rememberSaveable(days.size) { mutableIntStateOf(peak * 24 + values[peak].indices.maxBy { values[peak][it] ?: -1.0 }) }
    val day = days[(chosen / 24).coerceAtMost(days.lastIndex)]
    Text("${day.format(ROW_DAY)}, ${hourText(chosen % 24)}: " + (values[days.indexOf(day)][chosen % 24]?.let(says) ?: "not known"), fontSize = 18.sp, color = Metro.Strong)
    val tall = 26.dp
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.width(58.dp)) { days.forEach { Text(it.format(ROW_DAY), Modifier.height(tall), fontSize = 14.sp, color = Metro.Muted, maxLines = 1) } }
        Canvas(
            Modifier.weight(1f).height(tall * days.size).semantics { contentDescription = "$about, for ${days.size} days and each hour" }
                .pointerInput(days) {
                    detectTapGestures { at -> chosen = (at.y / size.height * days.size).toInt().coerceIn(0, days.lastIndex) * 24 + (at.x / size.width * 24).toInt().coerceIn(0, 23) }
                },
        ) {
            val wide = size.width / 24
            val high = size.height / days.size
            val gap = 1.dp.toPx()
            values.forEachIndexed { row, hours ->
                hours.forEachIndexed { hour, it ->
                    val corner = Offset(hour * wide, row * high)
                    if (it != null) drawRect(glow(part(it), color), corner, Size(wide - gap, high - gap))
                    else drawRect(Metro.Faint, corner + Offset(wide / 2 - gap, high / 2 - gap), Size(2 * gap, 2 * gap))
                    if (row * 24 + hour == chosen) drawRect(Metro.Strong, corner + Offset(0f, high - 4 * gap), Size(wide - gap, 3 * gap))
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text("", Modifier.width(58.dp))
        HOUR_LABELS.forEach { (_, text) -> Text(text, Modifier.weight(1f), fontSize = 14.sp, color = Metro.Muted, maxLines = 1) }
    }
    if (most - least >= 0.01) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Small("lowest, ${says(least)}")
        Canvas(Modifier.weight(1f).height(12.dp)) {
            val steps = 24
            repeat(steps) { drawRect(glow(it / (steps - 1f), color), Offset(size.width * it / steps, 0f), Size(size.width / steps + 1f, size.height)) }
        }
        Small("highest, ${says(most)}")
    }
}

/** Where this one is among all others: each is a line, this one stands out. */
@Composable
private fun Among(mine: Double, all: List<Double>, unit: String) {
    val most = all.max().coerceAtLeast(1.0)
    Canvas(Modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = "${oneDigit(mine)}$unit, among ${all.size} networks up to ${oneDigit(most)}$unit" }) {
        drawRect(Metro.Bar)
        val wide = size.width - 4.dp.toPx()
        all.forEach { drawRect(Metro.Muted, Offset((wide * it / most).toFloat(), size.height * 0.3f), Size(2.dp.toPx(), size.height * 0.4f)) }
        drawRect(Metro.Strong, Offset((wide * mine / most).toFloat(), 0f), Size(4.dp.toPx(), size.height))
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Small("0"); Small("${oneDigit(most)}$unit") }
}

private fun partColor(i: Int, all: Int) = lerp(DEVICES_COLOR, Color.White, 0.65f * i / (all - 1).coerceAtLeast(1))

/** What its access points tell at this moment. Android's list is often only a part. */
@Composable
private fun NowConnected(one: PastNetwork, now: Around) {
    val told = one.told.map { (bssid, point) -> one.labelOf(point) to now.points.find { it.bssid == bssid }?.let(::loadOf)?.devices }
    val heard = told.mapNotNull { it.second }
    if (heard.isEmpty()) return Small("Not heard now.")
    Body("Now: ${heard.sum()}" + if (told.size == 1) "" else told.joinToString("; ", " (", ")") { (label, devices) -> if (devices == null) "$label not heard" else "$devices on $label" })
}

/** The devices of each hour, the parts on top of each other. */
@Composable
private fun Stacked(one: PastNetwork) {
    val hours = remember(one) { List(24) { one.devicesAt(it) } }
    val sums = hours.map { parts -> parts.filterNotNull().takeIf { it.isNotEmpty() }?.sum() }
    val most = sums.maxOf { it ?: 0.0 }.coerceAtLeast(0.1)
    var chosen by rememberSaveable { mutableIntStateOf(sums.indices.maxBy { sums[it] ?: -1.0 }) }
    val says = { hour: Int ->
        val parts = hours[hour]
        "${hourText(hour)}: " + (sums[hour]?.let { countTextOf(it) + if (null in parts) ", not all heard" else "" } ?: "not known")
    }
    Text(says(chosen), fontSize = 18.sp, color = Metro.Strong)
    Canvas(
        Modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = "Devices by the hour: " + sums.indices.filter { sums[it] != null }.joinToString("; ", transform = says) }
            .pointerInput(one) { detectTapGestures { chosen = (it.x / size.width * 24).toInt().coerceIn(0, 23) } },
    ) {
        val step = size.width / 24
        drawRect(Metro.Faint, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        hours.forEachIndexed { hour, parts ->
            if (hour == chosen) drawRect(Metro.Bar, Offset(hour * step, 0f), Size(step, size.height))
            var bottom = size.height
            parts.forEachIndexed { i, devices ->
                val high = (size.height * (devices ?: 0.0) / most).toFloat()
                drawRect(partColor(i, parts.size), Offset(hour * step + 1.dp.toPx(), bottom - high), Size(step - 2.dp.toPx(), high))
                bottom -= high
            }
        }
    }
    Row(Modifier.fillMaxWidth()) { HOUR_LABELS.forEach { (_, text) -> Text(text, Modifier.weight(1f), fontSize = 14.sp, color = Metro.Muted, maxLines = 1) } }
    if (one.parts.size > 1) FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        one.parts.forEachIndexed { i, (label, _) -> Legend(partColor(i, one.parts.size), label + (hours[chosen][i]?.let { ": ${oneDigit(it)}" } ?: ": not heard")) }
    }
}

/** One network in all scans. */
@Composable
fun NetworkPastPage(family: String, now: Around, from: String, onBack: () -> Unit, onName: (String) -> Unit) = Page {
    val book by WifiPast.book.collectAsStateWithLifecycle()
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val all = remember(book) { book.networks() }
    Crumbs(from to onBack)
    if (hidden) {
        Title("network")
        return@Page HiddenNote()
    }
    val one = all.find { it.family == family }
    if (one == null) {
        Title("network")
        ReadingPast()
        return@Page Body("Not read yet.")
    }
    Title(one.name)
    ReadingPast()
    if (one.names.size > 1) Small("Together with ${one.names.drop(1).joinToString()}, by their names.")
    val first = remember(one) { one.points.flatMap { it.second.days.keys }.min() }
    Body("${if (one.own) "Yours. " else ""}Heard in ${countText(one.scans)} of ${countText(book.scans)} scans, since ${LocalDate.parse(first).format(ROW_DAY)}.")
    if (one.devices == null) Body("It does not tell how busy it is.")
    else {
        val fullest = one.told.maxBy { it.second.total.meanBusy ?: 0.0 }.second
        Pair2(
            { Tile(if (one.isOne) "devices" else "devices each", oneDigit(one.devices), it, DEVICES_COLOR, detail = if (one.parts.size > 1) "on average, on its ${one.parts.size} access points together" else "connected, on average") },
            { Tile("channel in use", percentText(one.busy ?: 0.0), it, BUSY_COLOR, ink = Color.Black, detail = "${fullest.band}, ${Load(0, (one.busy ?: 0.0).toInt()).traffic.label}") },
        )
        if (one.isOne && one.names.any(::isRepeater)) Small("A repeater is itself connected to the main box, so it counts as one device more.")

        val days = remember(book) { book.lastDays(DAYS_SHOWN) }
        Heading("devices connected")
        if (one.isOne) NowConnected(one, now)
        Small(if (one.parts.size > 1) "By the hour, on average of all days: all together, one part on top of the other." else "By the hour, on average of all days.")
        Stacked(one)
        Small("Day by day" + if (one.parts.size > 1) ", all together. A dot: not all of them were heard." else ".")
        HeatMap(days, remember(one) { { day: LocalDate, hour: Int -> one.devicesAt(hour, day.toString()).let { parts -> if (null in parts) null else parts.sumOf { it!! } } } }, DEVICES_COLOR, "Devices connected") { countTextOf(it) }

        Heading("channel in use")
        val told = one.told.take(PastNetwork.MOST_OF_ONE)
        var at by rememberSaveable { mutableStateOf(told.first().first) }
        val (bssid, point) = told.find { it.first == at } ?: told.first()
        Small("Each access point has a channel of its own. Others on the same channel count too.")
        if (told.size > 1) Chips(told, told.indexOfFirst { it.first == bssid }, { one.labelOf(it.second) }) { at = it.first }
        val total = point.total
        Small("Channel ${channelText(point)}, at most ${total.mostBusy}% in use. It arrives with ${total.levels / total.scans} dBm, ${nearness(total.levels / total.scans)}.")
        key(bssid) {
            val hours = remember(point) { List(24) { point.hour(it) } }
            Small("By the hour, on average of all days.")
            Columns(hours.map { it.meanBusy }, { "${hourText(it)}: ${percentText(hours[it].meanBusy ?: 0.0)}, at most ${hours[it].mostBusy}%" }, "Channel in use by the hour", HOUR_LABELS, missing = "not known then", color = BUSY_COLOR)
            Small("Day by day.")
            HeatMap(days, remember(point) { { day: LocalDate, hour: Int -> point.days[day.toString()]?.get(hour)?.meanBusy } }, BUSY_COLOR, "Channel in use") { percentText(it) }
        }

        val others = remember(all) { all.filter { it.devices != null && (it.scans >= PAST_ENOUGH || it.own) } }
        if (others.size > 3) {
            Heading("among the others")
            Small("Each line is one of the ${others.size} networks that you hear again and again.")
            Body("Devices: more than ${others.count { it.devices!! < one.devices }} of them")
            Among(one.devices, others.map { it.devices!! }, "")
            Body("Channel: fuller than ${others.count { it.busy!! < one.busy!! }} of them")
            Among(one.busy!!, others.map { it.busy!! }, "%")
        }
        Small("The box tells this to everybody. A device can be a phone, but also a TV, a lamp or a printer that is always on: the number does not tell who is at home.")
    }
    one.names.forEach { name -> OpenRow(name, listOf(Say("map of where you heard it, its boxes and protection"))) { onName(name) } }
}

private fun countTextOf(devices: Double) = if (oneDigit(devices) == "1") "1 device" else "${oneDigit(devices)} devices"

/** All it was on, the most used first. */
private fun channelText(point: PastPoint): String {
    val all = point.channels.entries.sortedByDescending { it.value }.mapNotNull { channelOf(it.key) }.distinct()
    return "${all.firstOrNull() ?: "not known"}" + if (all.size > 1) " (also on ${all.drop(1).joinToString()})" else ""
}
