package uk.co.ekult.around

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.CellInfo
import android.telephony.TelephonyManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val CELLS_EVERY_MS = 10_000L
private const val SKY_EVERY_MS = 10_000L
/** A little less than the second in which the satellites come. */
private const val QUICK_SKY_MS = 900L
private const val QUICK_ASK_MS = 2_000L
private const val SENSOR_US = 1_000_000
private const val FAST_US = 200_000
private val EVERY_MS = mapOf(
    Sensor.TYPE_ACCELEROMETER to 200L, Sensor.TYPE_GYROSCOPE to 200L, Sensor.TYPE_MAGNETIC_FIELD to 1000L,
    Sensor.TYPE_ROTATION_VECTOR to 1000L, Sensor.TYPE_LIGHT to 1000L,
)

fun Lines.fix(time: Long, fix: Location) = line("g", time, fix.latitude, fix.longitude, fix.accuracy, fix.altitude, fix.speed, fix.bearing)

fun Lines.sky(time: Long, status: GnssStatus) = line(
    "s", time,
    *Array(status.satelliteCount) {
        "${status.getConstellationType(it)}:${status.getSvid(it)}:${status.getCn0DbHz(it)}:${status.getElevationDegrees(it)}:${status.getAzimuthDegrees(it)}:${if (status.usedInFix(it)) 1 else 0}"
    },
)

/**
 * During a scan, everything that is not Bluetooth or Wi-Fi: the own way, satellites, mobile network cells, magnetic field,
 * acceleration and turn, light, and the state of the phone (screen, battery, network, location, Bluetooth, Wi-Fi).
 */
@SuppressLint("MissingPermission") // checked before the first page
class Senses(private val context: Context, private val log: Lines, private val start: Long, private val gps: Boolean = true, private val motion: Motion? = null, /** For the live page: what is asked every 10 s in a scan, more often. */ quick: Boolean = false) {
    private val location = context.getSystemService(LocationManager::class.java)
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val phone = context.getSystemService(TelephonyManager::class.java)
    private var skyAt = 0L
    private val skyEvery = if (quick) QUICK_SKY_MS else SKY_EVERY_MS
    private val askEvery = if (quick) QUICK_ASK_MS else CELLS_EVERY_MS

    /** The way, for the pages; the log has every position. */
    val fixes = ArrayList<Fix>()

    private fun since(elapsed: Long) = elapsed - start

    private val onFix = LocationListener { fix ->
        motion?.fix(fix.elapsedRealtimeNanos / 1_000_000, fix.speed.takeIf { fix.hasSpeed() }, fix.accuracy)
        val t = since(fix.elapsedRealtimeNanos / 1_000_000)
        if (t < 0) return@LocationListener
        log.fix(t, fix)
        if (fixes.isEmpty() || t - fixes.last().t >= 4_500) fixes += Fix(t, fix.latitude, fix.longitude, fix.accuracy)
    }

    private val onSky = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val now = SystemClock.elapsedRealtime()
            if (now - skyAt < skyEvery) return
            skyAt = now
            log.sky(since(now), status)
        }
    }

    private val onSensor = object : SensorEventListener {
        private val last = HashMap<Int, Long>()
        override fun onSensorChanged(event: SensorEvent) {
            val type = event.sensor.type
            val t = since(event.timestamp / 1_000_000)
            val every = EVERY_MS[type] ?: 1000L
            if (t - (last[type] ?: -every) < every - 50) return
            last[type] = t
            val v = event.values
            when (type) {
                Sensor.TYPE_ACCELEROMETER -> if (v.size >= 3) {
                    motion?.shake(event.timestamp / 1_000_000, v[0], v[1], v[2])
                    log.line("a", t, v[0], v[1], v[2])
                }
                Sensor.TYPE_GYROSCOPE -> if (v.size >= 3) log.line("y", t, v[0], v[1], v[2])
                Sensor.TYPE_LIGHT -> if (v.isNotEmpty()) log.line("i", t, v[0])
                Sensor.TYPE_MAGNETIC_FIELD -> log.line("m", t, *v.take(4).toTypedArray())
                else -> log.line("r", t, *v.take(4).toTypedArray())
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    @Suppress("DEPRECATION")
    private fun state(): List<Any?> {
        val power = context.getSystemService(PowerManager::class.java)
        val battery = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val networks = context.getSystemService(ConnectivityManager::class.java)
        val caps = networks?.getNetworkCapabilities(networks.activeNetwork)
        val network = when {
            caps == null -> "offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile"
            else -> "other"
        }
        val locationOn = runCatching { location.isLocationEnabled }.getOrDefault(false)
        val bluetooth = context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
        val wifi = context.getSystemService(WifiManager::class.java)?.isWifiEnabled == true
        return listOf(
            if (power?.isInteractive == true) 1 else 0, percent, if (charging) 1 else 0, network,
            if (locationOn) 1 else 0, if (bluetooth) 1 else 0, if (wifi) 1 else 0,
        )
    }

    /** Instead of GPS, while the phone rests: where it was before, [fix]. */
    fun stayedAt(fix: Fix) {
        log.line("p", 0, fix.lat, fix.lon, fix.accuracy)
        fixes += fix.copy(t = 0)
    }

    private val mobile = MobileWatch(context) { tell(it) }

    private fun tell(now: Mobile) = log.line("n", since(SystemClock.elapsedRealtime()), *now.parts())

    fun start(scope: CoroutineScope) {
        runCatching { mobile.start() }
        // One that is missing or refused must not stop the others.
        if (gps) runCatching { location.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0f, onFix, Looper.getMainLooper()) }
        if (gps) runCatching { location.registerGnssStatusCallback(onSky, Handler(Looper.getMainLooper())) }
        for (type in listOf(Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE, Sensor.TYPE_LIGHT)) {
            sensors.getDefaultSensor(type)?.let {
                sensors.registerListener(onSensor, it, if (type == Sensor.TYPE_ACCELEROMETER || type == Sensor.TYPE_GYROSCOPE) FAST_US else SENSOR_US)
            }
        }
        scope.launch {
            while (isActive) {
                log.line("x", since(SystemClock.elapsedRealtime()), *state().toTypedArray())
                mobile.tell()
                mobile.now?.let(::tell)
                runCatching { phone.requestCellInfoUpdate(context.mainExecutor, onCells) }
                delay(askEvery)
            }
        }
    }

    private val onCells = object : TelephonyManager.CellInfoCallback() {
        override fun onCellInfo(cells: MutableList<CellInfo>) = cells.forEach { log.line("c", since(it.timestampMillis), it) }
    }

    fun stop() {
        location.removeUpdates(onFix)
        location.unregisterGnssStatusCallback(onSky)
        sensors.unregisterListener(onSensor)
        runCatching { mobile.stop() }
    }
}

private const val CHEAP_MS = 20_000L
private const val LOOK_MS = 60_000L

/** Whether the phone goes somewhere just now. First only by its shaking; GPS, which costs more, only if that did not tell. The phone must be kept awake. */
@SuppressLint("MissingPermission")
suspend fun isGoing(context: Context): Boolean {
    val start = SystemClock.elapsedRealtime()
    val motion = Motion(start)
    val location = context.getSystemService(LocationManager::class.java)
    val sensors = context.getSystemService(SensorManager::class.java)
    val onShake = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) = motion.shake(event.timestamp / 1_000_000, event.values[0], event.values[1], event.values[2])
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    val onFix = LocationListener { motion.fix(it.elapsedRealtimeNanos / 1_000_000, it.speed.takeIf { _ -> it.hasSpeed() }, it.accuracy) }
    var gps = false
    try {
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(onShake, it, FAST_US) }
        while (motion.movedAt == null) {
            val passed = SystemClock.elapsedRealtime() - start
            if (passed >= LOOK_MS) return false
            if (!gps && passed >= CHEAP_MS) {
                gps = true
                runCatching { location.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0f, onFix, Looper.getMainLooper()) }
            }
            delay(1_000)
        }
        return true
    } finally {
        sensors.unregisterListener(onShake)
        location.removeUpdates(onFix)
    }
}
