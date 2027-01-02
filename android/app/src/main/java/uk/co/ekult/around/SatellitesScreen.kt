package uk.co.ekult.around

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

/** 5 minutes, one a second. */
private const val LONGEST = 300

/** Listens to the satellites and to how the phone is turned, while the page is on screen. */
@SuppressLint("MissingPermission") // checked before the first page
private class SkyMeter(context: Context) {
    private val location = context.getSystemService(LocationManager::class.java)
    private val sensors = context.getSystemService(SensorManager::class.java)
    private var declination = 0.0
    private var east = 0.0
    private var north = 0.0
    private var height = 0.0

    var sky by mutableStateOf<List<Satellite>?>(null)
        private set
    /** Smoothed, and from true north, as the satellites are. */
    var aim by mutableStateOf<Aim?>(null)
        private set
    var fix by mutableStateOf<Location?>(null)
        private set
    /** How long the phone took to know where it is. */
    var found by mutableStateOf<Int?>(null)
        private set
    var startedAt by mutableLongStateOf(0L)
        private set
    /** How many were used, each second. */
    var used by mutableStateOf<List<Double?>>(emptyList())
        private set
    var isOn by mutableStateOf(true)
        private set

    private fun turnNorth(at: Location) {
        declination = GeomagneticField(at.latitude.toFloat(), at.longitude.toFloat(), at.altitude.toFloat(), System.currentTimeMillis()).declination.toDouble()
    }

    private val onFix = LocationListener { at ->
        OpenTape.fix(at.elapsedRealtimeNanos / 1_000_000, at)
        fix = at
        turnNorth(at)
    }

    private val onSky = object : GnssStatus.Callback() {
        override fun onFirstFix(ttffMillis: Int) { found = ttffMillis }
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            OpenTape.sky(SystemClock.elapsedRealtime(), status)
            val now = (0 until status.satelliteCount).map {
                Satellite(
                    systemOf(status.getConstellationType(it)), status.getCn0DbHz(it).toDouble(), status.getElevationDegrees(it).toDouble(),
                    status.getAzimuthDegrees(it).toDouble(), status.usedInFix(it), status.getSvid(it),
                )
            }.distinctBy { it.key }
            sky = now
            used = (used + now.count { it.used }.toDouble()).takeLast(LONGEST)
        }
    }

    private val onTurn = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val v = event.values
            if (v.size < 4) return
            OpenTape.line("r", event.timestamp / 1_000_000, *v.take(4).toTypedArray())
            val new = aimOf(v[0].toDouble(), v[1].toDouble(), v[2].toDouble(), v[3].toDouble())
            val angle = Math.toRadians(new.heading + declination)
            val part = if (aim == null) 1.0 else 0.2
            east += (sin(angle) - east) * part
            north += (cos(angle) - north) * part
            height += (new.height - height) * part
            aim = Aim((Math.toDegrees(kotlin.math.atan2(east, north)) + 360) % 360, height)
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start() {
        isOn = location.isLocationEnabled
        startedAt = SystemClock.elapsedRealtime()
        found = null
        fix = null
        runCatching { location.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()?.let(::turnNorth)
        runCatching { location.registerGnssStatusCallback(onSky, Handler(Looper.getMainLooper())) }
        runCatching { location.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0f, onFix, Looper.getMainLooper()) }
        sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let { sensors.registerListener(onTurn, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() {
        location.removeUpdates(onFix)
        location.unregisterGnssStatusCallback(onSky)
        sensors.unregisterListener(onTurn)
    }
}

/** Measures while the page is on screen, and keeps the screen on. */
@Composable
private fun rememberSky(): SkyMeter {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    val meter = remember { SkyMeter(context.applicationContext) }
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            OpenTape.use(context, "satellites", true)
            meter.start()
            try {
                awaitCancellation()
            } finally {
                meter.stop()
                OpenTape.use(context, "satellites", false)
            }
        }
    }
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    return meter
}

@Composable
private fun rememberKnown(): Map<String, Known> {
    val context = LocalContext.current
    val known by produceState(emptyMap<String, Known>()) {
        value = withContext(Dispatchers.IO) { runCatching { context.assets.open("satellites.txt").bufferedReader().useLines(::knownOf) }.getOrDefault(emptyMap()) }
    }
    return known
}

private const val FIRST_SATELLITES = 12

/** The satellites of this moment, for use outdoors: the sky turns with the phone. It keeps the screen on; what it measures goes into [OpenTape]. */
@Composable
fun SatellitesScreen(hidden: Boolean, onOne: (String) -> Unit) = Page {
    val meter = rememberSky()
    val known = rememberKnown()
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val sky = meter.sky
    Title("satellites")
    if (!meter.isOn) return@Page Body("Location is off in the phone: without it there are no satellites.", warning = true)
    if (sky == null) return@Page Body("Listening…")
    Status(sky, meter)
    val aim = meter.aim
    val pointed = pointedAt(sky, aim)
    val one = sky.find { it.key == chosen } ?: pointed
    SkyDome(sky, { meter.aim }, one?.key) { key -> chosen = key.takeIf { it != chosen } }
    Column(Modifier.fillMaxWidth().heightIn(min = 190.dp)) {
        if (one == null) Small("Top of the circle: what is in front of you. Middle: above your head. Hold the phone up to the sky, or tap a dot, to know which one it is.")
        else OpenRow(
            (if (one.key == chosen) "" else "you point at ") + one.key,
            (listOfNotNull(known[one.key]?.let { "${it.name}, launched ${it.year}" }) + aboutSatellite(one, known[one.key])).map { Say(it) }, strong = true,
        ) { onOne(one.key) }
    }
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Arrangement.spacedBy(4.dp)) {
        SYSTEM_COLORS.forEach { (name, accent) ->
            val mine = sky.filter { it.system == name }
            if (mine.isNotEmpty()) Legend(accent.color, "$name ${mine.count { it.used }} of ${mine.size}")
        }
    }
    Small("Full: used. Thick ring: heard. Thin ring: should be there, but is not heard. Larger is stronger.")

    Heading("how strong")
    Strengths(sky, one?.key) { key -> chosen = key.takeIf { it != chosen } }
    Small("One bar for each that is heard; pale ones are not used. Over 40 is very good, under 20 hardly enough.")

    Heading("since you opened this")
    Spark(List((60 - meter.used.size).coerceAtLeast(0)) { null } + meter.used, Sense.SKY.color, 30.0)
    Small("How many are used, each second, for up to 5 minutes. Go in and out of a door, and see it fall and rise.")
    val fix = meter.fix
    if (fix != null) Body(
        listOfNotNull(
            "Your position is known to ${fix.accuracy.roundToInt()} m",
            "${fix.mslAltitudeMeters.roundToInt()} m above the sea".takeIf { !hidden && fix.hasMslAltitude() },
        ).joinToString(", ") + ".",
    )

    Heading("each of them")
    Few(sky.sortedWith(compareBy({ !it.used }, { -it.strength }, { -it.height })), FIRST_SATELLITES) { _, each ->
        SatelliteRow(each, known[each.key]) { onOne(each.key) }
    }

    Heading("who they are")
    SYSTEM_COLORS.forEach { (name, accent) ->
        val system = SkySystem.of(name) ?: return@forEach
        if (sky.none { it.system == name }) return@forEach
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Legend(accent.color, "$name, ${system.owner}" + (system.km?.let { ", ${countText(it)} km high" } ?: ""))
            Small(system.about + (known.keys.count { it.startsWith("$name ") }.takeIf { it > 0 && system != SkySystem.SBAS }?.let { " $it have a number now." } ?: ""))
        }
    }
    Small("They are heard by radio: at this distance no eye can see them. The phone only listens, and they do not know about you. Where each should be comes from their timetable.")
}

/** The number that matters, and what it means. */
@Composable
private fun Status(sky: List<Satellite>, meter: SkyMeter) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val used = sky.count { it.used }
    val view = viewOf(sky)
    val seconds = (SystemClock.elapsedRealtime() - meter.startedAt) / 1000
    val waiting = if (view < View.PARTLY) "waiting for $seconds s" else meter.found?.let { "found you in ${(it / 1000).coerceAtLeast(1)} s" }
    BigNumber(
        used, if (used >= 4) Metro.Head else Metro.Muted, "satellites used", "${sky.count { it.heard }} heard, ${sky.size} in the sky", waiting.orEmpty(),
    )
    Text(view.says, fontSize = 20.sp, lineHeight = 25.sp, color = if (view < View.PARTLY) Metro.Strong else Metro.Ink, maxLines = 1)
}

/** Where a satellite is in the circle, when [heading] is at the top. */
private fun spotOf(one: Satellite, heading: Double, middle: Offset, radius: Float) = spotAt(one.direction - heading, one.height, middle, radius)

private fun spotAt(turn: Double, height: Double, middle: Offset, radius: Float): Offset {
    val far = radius * (1 - height.coerceIn(0.0, 90.0) / 90)
    val angle = Math.toRadians(turn)
    return Offset((middle.x + far * sin(angle)).toFloat(), (middle.y - far * cos(angle)).toFloat())
}

private val MARKS = listOf("N" to 0.0, "E" to 90.0, "S" to 180.0, "W" to 270.0)

/** The sky above, turned as the phone is. [aim] is read only while drawing, as it changes many times a second. */
@Composable
private fun SkyDome(sky: List<Satellite>, aim: () -> Aim?, chosen: String?, onTap: (String) -> Unit) {
    val colors = remember { SYSTEM_COLORS.toMap() }
    val words = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontSize = 18.sp)
    val now by rememberUpdatedState(sky)
    val tap by rememberUpdatedState(onTap)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "The sky: ${sky.count { it.used }} of ${sky.size} satellites used" }
            .pointerInput(Unit) {
                detectTapGestures { finger ->
                    val middle = Offset(size.width / 2f, size.height / 2f)
                    val radius = size.width / 2f - 26.dp.toPx()
                    now.map { it to (spotOf(it, aim()?.heading ?: 0.0, middle, radius) - finger).getDistance() }
                        .minByOrNull { it.second }?.takeIf { it.second < 32.dp.toPx() }?.let { tap(it.first.key) }
                }
            },
    ) {
        val heading = aim()?.heading ?: 0.0
        val radius = size.width / 2 - 26.dp.toPx()
        drawCircle(Metro.Bar, radius)
        listOf(1f, 2 / 3f, 1 / 3f).forEach { drawCircle(Metro.Faint, radius * it, style = Stroke(1.dp.toPx())) }
        // In front of you.
        drawPath(
            Path().apply {
                moveTo(center.x, center.y - 9.dp.toPx())
                lineTo(center.x + 6.dp.toPx(), center.y + 7.dp.toPx())
                lineTo(center.x - 6.dp.toPx(), center.y + 7.dp.toPx())
                close()
            },
            Metro.Faint,
        )
        MARKS.forEach { (name, direction) ->
            val text = words.measure(name, style.copy(color = if (name == "N") Metro.Strong else Metro.Ink))
            val angle = Math.toRadians(direction - heading)
            val far = radius + 13.dp.toPx()
            drawText(text, topLeft = Offset((center.x + far * sin(angle)).toFloat() - text.size.width / 2, (center.y - far * cos(angle)).toFloat() - text.size.height / 2))
        }
        // The used ones last, above the others.
        sky.sortedBy { if (it.used) 2 else if (it.heard) 1 else 0 }.forEach { one ->
            val spot = spotOf(one, heading, center, radius)
            val color = (colors[one.system] ?: Accent.STEEL).color
            val dot = (5 + 8 * (one.strength / 50).coerceIn(0.0, 1.0)).dp.toPx()
            when {
                one.used -> drawCircle(color, dot, spot)
                one.heard -> drawCircle(color, dot, spot, style = Stroke(3.dp.toPx()))
                else -> drawCircle(color, dot, spot, alpha = 0.6f, style = Stroke(1.dp.toPx()))
            }
            if (one.key == chosen) drawCircle(Metro.Strong, dot + 6.dp.toPx(), spot, style = Stroke(3.dp.toPx()))
        }
        // Where the back of the phone points, once it is held up.
        aim()?.takeIf { it.height > 5 }?.let {
            val spot = spotAt(0.0, it.height, center, radius)
            val arm = 14.dp.toPx()
            drawLine(Metro.Ink, spot.copy(x = spot.x - arm), spot.copy(x = spot.x + arm), 2.dp.toPx())
            drawLine(Metro.Ink, spot.copy(y = spot.y - arm), spot.copy(y = spot.y + arm), 2.dp.toPx())
        }
    }
}

/** The strongest first. */
@Composable
private fun Strengths(sky: List<Satellite>, chosen: String?, onTap: (String) -> Unit) {
    val heard = sky.filter { it.heard }.sortedByDescending { it.strength }
    if (heard.isEmpty()) return Body("None is heard now.")
    val colors = remember { SYSTEM_COLORS.toMap() }
    val now by rememberUpdatedState(heard)
    val tap by rememberUpdatedState(onTap)
    Canvas(
        Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = "Strength of ${heard.size} satellites" }
            .pointerInput(Unit) { detectTapGestures { finger -> now.getOrNull((finger.x / size.width * now.size.coerceAtLeast(12)).toInt())?.let { tap(it.key) } } },
    ) {
        drawRect(Metro.Bar)
        val step = size.width / heard.size.coerceAtLeast(12)
        listOf(20, 40).forEach { mark -> (size.height * (1 - mark / 55f)).let { y -> drawLine(Metro.Faint, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()) } }
        heard.forEachIndexed { i, one ->
            val height = size.height * (one.strength / 55).coerceIn(0.02, 1.0).toFloat()
            val color = if (one.key == chosen) Metro.Strong else (colors[one.system] ?: Accent.STEEL).color
            drawRect(color, Offset(i * step, size.height - height), Size((step - 2.dp.toPx()).coerceAtLeast(1f), height), alpha = if (one.used) 1f else 0.4f)
        }
    }
}

@Composable
private fun SatelliteRow(one: Satellite, known: Known?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(onClick = onClick).heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    val color = (SYSTEM_COLORS.toMap()[one.system] ?: Accent.STEEL).color
    Canvas(Modifier.size(18.dp)) { if (one.used) drawCircle(color) else drawCircle(color, size.minDimension / 2 - 2.dp.toPx(), style = Stroke((if (one.heard) 3 else 1).dp.toPx())) }
    Column(Modifier.weight(1f)) {
        Text(one.key, fontSize = 20.sp, lineHeight = 25.sp)
        known?.let { Small("${it.name}, ${it.year}") }
    }
    Text(if (one.heard) "${one.strength.roundToInt()} dB" else "not heard", fontSize = 18.sp, color = if (one.used) Metro.Ink else Metro.Muted)
    Text("›", fontSize = 28.sp, color = Metro.Muted)
}

/** All about one satellite, and where to look for it now. */
@Composable
fun SatellitePage(key: String, from: String, onBack: () -> Unit) = Page {
    val meter = rememberSky()
    val known = rememberKnown()[key]
    Crumbs(from to onBack)
    Title(key)
    val one = meter.sky?.find { it.key == key }
    val strengths = remember(key) { mutableStateListOf<Double?>() }
    LaunchedEffect(meter.sky) {
        if (meter.sky == null) return@LaunchedEffect
        strengths += one?.strength
        if (strengths.size > LONGEST) strengths.removeAt(0)
    }
    if (one == null) Body(if (meter.sky == null) "Listening…" else "It is not in the sky now.")
    else {
        meter.aim?.let { aim ->
            Text(turnTo(one, aim) + ", and look ${one.height.roundToInt()}° up.", color = Metro.Strong, fontSize = 24.sp, lineHeight = 30.sp)
            SkyDome(listOf(one), { meter.aim }, key) {}
            Small("Turn until the dot is at the top. 0° is the horizon, 90° above your head. You will see only sky: it is much too far.")
        }
        aboutSatellite(one, known).drop(1).forEach { Body(it.replaceFirstChar(Char::uppercase) + ".") }
        Spark(List((60 - strengths.size).coerceAtLeast(0)) { null } + strengths, (SYSTEM_COLORS.toMap()[one.system] ?: Accent.STEEL).color, 50.0)
        Small("Its strength, each second since you opened this. Hold your hand over the phone, or walk behind a wall.")
    }
    Heading("what it is")
    val parts = key.split(' ')
    val it = one ?: Satellite(parts[0], 0.0, 0.0, 0.0, false, parts.getOrNull(1)?.toIntOrNull() ?: 0)
    factsOf(it, known, LocalDate.now().toString()).forEach { (what, says) ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(96.dp)) { Small(what) }
            Text(says, Modifier.weight(1f), fontSize = 18.sp, lineHeight = 24.sp)
        }
    }
    if (known == null) Small("Nothing more is known: this number is not in the list of satellites in service. It may have retired, or be a test.")
    SkySystem.of(it.system)?.let { system -> Small(system.about) }
    SearchBlock("${known?.name ?: key} satellite")
    Small("Details: International GNSS Service and CelesTrak. The power is an estimate.")
}
