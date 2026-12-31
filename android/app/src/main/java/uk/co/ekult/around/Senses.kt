package uk.co.ekult.around

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.CellInfo
import android.telephony.TelephonyManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val CELLS_EVERY_MS = 10_000L
private const val SKY_EVERY_MS = 10_000L
private const val SENSOR_US = 1_000_000

/** During a scan, everything that is not Bluetooth or Wi-Fi: the own way, satellites, mobile network cells, magnetic field. */
@SuppressLint("MissingPermission") // checked before the first page
class Senses(private val context: Context, private val log: RawLog, private val start: Long, private val gps: Boolean = true) {
    private val location = context.getSystemService(LocationManager::class.java)
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val phone = context.getSystemService(TelephonyManager::class.java)
    private var skyAt = 0L

    /** The way, for the pages; the log has every position. */
    val fixes = ArrayList<Fix>()

    private fun since(elapsed: Long) = elapsed - start

    private val onFix = LocationListener { fix ->
        val t = since(fix.elapsedRealtimeNanos / 1_000_000)
        if (t < 0) return@LocationListener
        log.line("g", t, fix.latitude, fix.longitude, fix.accuracy, fix.altitude, fix.speed, fix.bearing)
        if (fixes.isEmpty() || t - fixes.last().t >= 4_500) fixes += Fix(t, fix.latitude, fix.longitude, fix.accuracy)
    }

    private val onSky = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val now = SystemClock.elapsedRealtime()
            if (now - skyAt < SKY_EVERY_MS) return
            skyAt = now
            val sky = (0 until status.satelliteCount).map {
                "${status.getConstellationType(it)}:${status.getSvid(it)}:${status.getCn0DbHz(it)}:${status.getElevationDegrees(it)}:${status.getAzimuthDegrees(it)}:${if (status.usedInFix(it)) 1 else 0}"
            }
            log.line("s", since(now), *sky.toTypedArray())
        }
    }

    private val onSensor = object : SensorEventListener {
        private val last = HashMap<Int, Long>()
        override fun onSensorChanged(event: SensorEvent) {
            // The wish for one per second is only a hint to Android.
            val t = since(event.timestamp / 1_000_000)
            if (t - (last[event.sensor.type] ?: -1000) < 900) return
            last[event.sensor.type] = t
            log.line(if (event.sensor.type == Sensor.TYPE_MAGNETIC_FIELD) "m" else "r", t, *event.values.take(4).toTypedArray())
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start(scope: CoroutineScope) {
        // One that is missing or refused must not stop the others.
        if (gps) runCatching { location.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0f, onFix, Looper.getMainLooper()) }
        if (gps) runCatching { location.registerGnssStatusCallback(onSky, Handler(Looper.getMainLooper())) }
        for (type in listOf(Sensor.TYPE_MAGNETIC_FIELD, Sensor.TYPE_ROTATION_VECTOR)) {
            sensors.getDefaultSensor(type)?.let { sensors.registerListener(onSensor, it, SENSOR_US) }
        }
        scope.launch {
            while (isActive) {
                runCatching { phone.requestCellInfoUpdate(context.mainExecutor, onCells) }
                delay(CELLS_EVERY_MS)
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
    }
}
