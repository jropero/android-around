package uk.co.ekult.around

import android.annotation.SuppressLint
import android.content.Context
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
import android.telephony.CellInfo
import android.telephony.TelephonyManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Gets what the [Meter] reads, on the main thread. It may come more often than wished, if somebody else wants it faster. */
interface Reader {
    fun onFix(fix: Location) = Unit
    fun onSky(status: GnssStatus) = Unit
    fun onFirstFix(millis: Int) = Unit
    /** [at]: in ms since the phone started. */
    fun onSensor(type: Int, at: Long, values: FloatArray) = Unit
    fun onCells(cells: List<CellInfo>) = Unit
    fun onMobile(now: Mobile) = Unit
    /** Each time that the network is asked for this one. */
    fun onAsk() = Unit
}

/**
 * The only place that reads GPS, satellites, sensors and the mobile network: each is read once, however many want it (a walk, a short
 * scan, a page, all at the same time), and is off when nobody does. Bluetooth and Wi-Fi have the same in [Scanner]. Main thread only.
 */
@SuppressLint("MissingPermission", "StaticFieldLeak") // checked before the first page; the context is the one of the app
object Meter {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val readers = LinkedHashMap<Reader, Wish>()
    private val askedAt = HashMap<Reader, Long>()
    private var now = Wish()
    private var asking: Job? = null
    private var mobile: MobileWatch? = null
    /** The light is only told when it changes: who comes later would not know it. */
    private var light: FloatArray? = null

    private fun each(what: (Reader) -> Unit) = readers.keys.toList().forEach(what)

    private val onFix = LocationListener { fix -> each { it.onFix(fix) } }

    private val onSky = object : GnssStatus.Callback() {
        override fun onFirstFix(ttffMillis: Int) = each { it.onFirstFix(ttffMillis) }
        override fun onSatelliteStatusChanged(status: GnssStatus) = each { it.onSky(status) }
    }

    private val onSensor = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val type = event.sensor.type
            val at = event.timestamp / 1_000_000
            if (type == Sensor.TYPE_LIGHT) light = event.values.clone()
            readers.entries.filter { type in it.value.sensors }.forEach { it.key.onSensor(type, at, event.values) }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun add(context: Context, reader: Reader, wish: Wish) {
        val hadLight = Sensor.TYPE_LIGHT in now.sensors
        readers[reader] = wish
        askedAt -= reader
        refresh(context.applicationContext, fresh = wish.askMs != null)
        if (hadLight && Sensor.TYPE_LIGHT in wish.sensors) light?.let { reader.onSensor(Sensor.TYPE_LIGHT, SystemClock.elapsedRealtime(), it) }
    }

    fun remove(context: Context, reader: Reader) {
        if (readers.remove(reader) == null) return
        askedAt -= reader
        refresh(context.applicationContext, fresh = false)
    }

    /** Only what has changed is touched. One that is missing or refused must not stop the others. [fresh]: somebody new wants an answer at once. */
    private fun refresh(context: Context, fresh: Boolean) {
        val old = now
        val new = readers.values.toList().together()
        now = new
        val location = context.getSystemService(LocationManager::class.java)
        if (new.gps && !old.gps) {
            runCatching { location.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0f, onFix, Looper.getMainLooper()) }
            runCatching { location.registerGnssStatusCallback(onSky, Handler(Looper.getMainLooper())) }
        } else if (!new.gps && old.gps) {
            location.removeUpdates(onFix)
            location.unregisterGnssStatusCallback(onSky)
        }
        val sensors = context.getSystemService(SensorManager::class.java)
        for (type in old.sensors.keys + new.sensors.keys) {
            val every = new.sensors[type]
            if (every == old.sensors[type]) continue
            val sensor = sensors.getDefaultSensor(type) ?: continue
            if (type in old.sensors) sensors.unregisterListener(onSensor, sensor)
            if (every != null) sensors.registerListener(onSensor, sensor, every)
        }
        if (Sensor.TYPE_LIGHT !in new.sensors) light = null
        if (new.askMs != old.askMs || fresh) ask(context, new.askMs)
    }

    private fun ask(context: Context, every: Long?) {
        asking?.cancel()
        if (every == null) {
            mobile?.let { runCatching { it.stop() } }
            mobile = null
            return
        }
        val watch = mobile ?: MobileWatch(context) { new -> readers.entries.filter { it.value.askMs != null }.forEach { it.key.onMobile(new) } }.also {
            mobile = it
            runCatching { it.start() }
        }
        val phone = context.getSystemService(TelephonyManager::class.java)
        asking = scope.launch {
            while (true) {
                val time = SystemClock.elapsedRealtime()
                val due = readers.entries.filter { (reader, wish) -> wish.askMs?.let { isDue(time, askedAt[reader], it) } == true }.map { it.key }
                due.forEach { askedAt[it] = time }
                watch.tell()
                due.forEach { it.onAsk() }
                watch.now?.let { mobile -> due.forEach { it.onMobile(mobile) } }
                if (due.isNotEmpty()) runCatching {
                    phone.requestCellInfoUpdate(context.mainExecutor, object : TelephonyManager.CellInfoCallback() {
                        override fun onCellInfo(cells: MutableList<CellInfo>) = due.filter { it in readers }.forEach { it.onCells(cells) }
                    })
                }
                delay(every)
            }
        }
    }
}
