package uk.co.ekult.around

import android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
/** Of each scan, while a day is played: a full day in a minute. */
private const val SLOT_MS = 210f

/** The days, from the short scans. */
@Composable
fun HistoryScreen(onOpen: (Snap) -> Unit) {
    val context = LocalContext.current
    val on by History.on.collectAsStateWithLifecycle()
    val all by History.all.collectAsStateWithLifecycle()
    Page {
        Title("history")
        MetroSwitch("a scan of 30 seconds every $SNAP_MINUTES minutes", on) { HistoryService.set(context, it) }
        if (on) Needs() else Small("In the background, also with the screen off. It saves the Bluetooth devices, networks and mobile cells around you, and every 15 minutes your position. It stays on this phone until you remove the app.")
        val days = remember(all) { all.map { it.day }.distinct() }
        if (days.isEmpty()) {
            if (on) Body("The first scan takes half a minute.")
            return@Page
        }
        var picked by rememberSaveable { mutableStateOf<String?>(null) }
        val chosen = picked?.let(LocalDate::parse)?.takeIf { it in days } ?: days.last()
        Chips(days, days.indexOf(chosen), { it.format(DAY) }) { picked = it.toString() }
        val day = remember(all, chosen) { Day(all.filter { it.day == chosen }) }
        DayView(day, chosen, onOpen)
    }
}

/** What Android must allow so that no scans are missing. Nothing when all is well. */
@SuppressLint("BatteryLife") // the user turned on something that runs every 5 minutes
@Composable
private fun Needs() {
    val context = LocalContext.current
    var always by remember { mutableStateOf(isAlways(context)) }
    var free by remember { mutableStateOf(isFree(context)) }
    LifecycleResumeEffect(Unit) {
        always = isAlways(context)
        free = isFree(context)
        onPauseOrDispose {}
    }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { always = it }
    if (!free) {
        Body("To save battery, Android delays the scans while the phone rests.", warning = true)
        SmallButton("Let them run on time") {
            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
        }
    }
    if (!always) {
        Body("After the phone restarts, it only goes on when you open Around.", warning = true)
        SmallButton("Go on by itself: location \"all the time\"") { ask.launch(ACCESS_BACKGROUND_LOCATION) }
    }
}

private fun isAlways(context: Context) = context.checkSelfPermission(ACCESS_BACKGROUND_LOCATION) == PERMISSION_GRANTED
private fun isFree(context: Context) = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

@Composable
private fun DayView(day: Day, date: LocalDate, onOpen: (Snap) -> Unit) {
    var slot by rememberSaveable(date.toString()) { mutableIntStateOf(day.last) }
    var time by remember(date) { mutableFloatStateOf(Film.restAt(slot)) }
    var playing by remember(date) { mutableStateOf(false) }
    val current by rememberUpdatedState(day)

    fun rest(at: Int) {
        playing = false
        slot = at.coerceIn(0, SLOTS - 1)
        time = Film.restAt(slot)
    }
    /** To the next scan in that direction: over the gaps. */
    fun move(by: Int) {
        var to = slot + by
        while (to in day.first..day.last && day.at(to) == null) to += by
        if (to in day.first..day.last) rest(to)
    }
    if (playing) {
        LaunchedEffect(date) {
            var before = withFrameNanos { it }
            while (time < Film.restAt(current.last)) {
                val frame = withFrameNanos { it }
                time = (time + (frame - before) / 1_000_000f / SLOT_MS * STEP_MS).coerceAtMost(Film.restAt(current.last))
                before = frame
                slot = Film.stepAt(time)
            }
            playing = false
        }
    }
    val snap = day.at(slot)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
        Text(Day.clock(slot), color = Metro.Head, fontSize = 46.sp, lineHeight = 50.sp, fontWeight = FontWeight.Light)
        Text(snap?.let { "${it.devices} devices" } ?: "no scan", fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Light)
    }
    FilmTiles(day, { time }, slot, Modifier.fillMaxWidth().height(400.dp)) { if (playing) rest(slot) else snap?.let(onOpen) }
    Text(day.captionAt(slot), fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Light, minLines = 2)
    DayLine(day, { time }, slot, ::rest)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { listOf("0:00", "6:00", "12:00", "18:00", "24:00").forEach { Small(it) } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        PlayerButton("‹", "the scan before", Modifier.weight(1f)) { move(-1) }
        PlayerButton(if (playing) "stop" else "play", null, Modifier.weight(2f)) {
            if (playing) rest(slot) else {
                if (slot >= day.last) time = day.first * STEP_MS.toFloat()
                playing = true
            }
        }
        PlayerButton("›", "the next scan", Modifier.weight(1f)) { move(1) }
        PlayerButton("list", "all that was heard in this scan", Modifier.weight(1.4f)) { rest(slot); day.at(slot)?.let(onOpen) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
        Legend(Metro.Cobalt, "devices")
        Legend(Accent.GREEN.color, "another place")
        Legend(Metro.Amber, "AirTag")
    }
    Small("${day.size} scans on this day. Where there is no bar there was no scan." + if (isPaused(date.atTime(0, 0))) " Until 7 January there are none from 0:00 to 7:00, because Ping measures its battery use then." else "")
}

@Composable
private fun DayLine(day: Day, time: () -> Float, slot: Int, onSlot: (Int) -> Unit) {
    val go by rememberUpdatedState(onSlot)
    Canvas(
        Modifier.fillMaxWidth().height(88.dp)
            .semantics {
                contentDescription = "Time of the day"
                progressBarRangeInfo = ProgressBarRangeInfo(slot.toFloat(), 0f..(SLOTS - 1).toFloat())
                setProgress { go(it.toInt()); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown().also { it.consume() }
                    go((down.position.x / size.width * SLOTS).toInt())
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        go((change.position.x / size.width * SLOTS).toInt())
                    }
                }
            },
    ) {
        val lane = 6.dp.toPx()
        val floor = size.height - lane - 3.dp.toPx()
        val width = size.width / SLOTS
        drawRect(Metro.Bar, size = Size(size.width, floor))
        val head = time() / STEP_MS * width
        for (i in 0 until SLOTS) {
            val snap = day.at(i) ?: continue
            val x = i * width
            val alpha = if (x <= head) 1f else 0.35f
            // Never invisible: a scan that heard nothing is not a gap.
            val high = maxOf(2.dp.toPx(), (floor - lane) * snap.devices / day.most.coerceAtLeast(1))
            drawRect(Metro.Cobalt, Offset(x, floor - high), Size(width, high), alpha)
            if (snap.airTags > 0) drawRect(Metro.Amber, Offset(x, 0f), Size(width, lane * 0.7f), alpha)
            if (snap.moved) drawRect(Accent.GREEN.color, Offset(x, size.height - lane), Size(maxOf(width, 2.dp.toPx()), lane), alpha)
        }
        val line = 3.dp.toPx()
        drawRect(Metro.Ink, Offset((head - line / 2).coerceIn(0f, size.width - line), 0f), Size(line, size.height))
    }
}
