package uk.co.ekult.around

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Without Wi-Fi for so long: shorter is only a hiccup, or the change to another box. */
const val LEFT_AFTER_MS = 60_000L
/** With Wi-Fi for so long: shorter is only passing by. */
const val BACK_AFTER_MS = 2 * 60_000L

/** What to do about a walk now. */
sealed interface Step {
    /** Look again in [ms]. */
    data class Wait(val ms: Long) : Step
    /** Begin one, if the phone moves. */
    data object Begin : Step
    data object End : Step
    data object Nothing : Step
}

/**
 * When a walk begins and ends by itself. [wifiSince], [offSince]: one of them is known, in ms since the phone started.
 * [byItself]: of the walk that runs, null without one. [paused]: one was ended by hand since the last Wi-Fi, so none begins until the next.
 */
fun stepOf(now: Long, wifiSince: Long?, offSince: Long?, byItself: Boolean?, paused: Boolean): Step = when {
    wifiSince != null -> if (byItself != true) Step.Nothing else if (now - wifiSince >= BACK_AFTER_MS) Step.End else Step.Wait(wifiSince + BACK_AFTER_MS - now)
    offSince == null || byItself != null || paused -> Step.Nothing
    now - offSince >= LEFT_AFTER_MS -> Step.Begin
    else -> Step.Wait(offSince + LEFT_AFTER_MS - now)
}

/**
 * Starts a walk when the phone leaves its Wi-Fi and moves, and ends that walk when it is back. It lives in [HistoryService], as Android lets
 * only a service that is already there begin to listen in the background. Only on the main thread.
 */
class Leaving(private val context: Context, private val scope: CoroutineScope) {
    private val networks = HashSet<Network>()
    private var wifiSince: Long? = null
    private var offSince: Long? = null
    private var job: Job? = null
    private var watching: Job? = null
    private val lock = context.wakeLock("leaving")
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val connections = context.getSystemService(ConnectivityManager::class.java)

    private val onWifi = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            networks += network
            if (wifiSince != null) return
            wifiSince = SystemClock.elapsedRealtime()
            offSince = null
            pause(context, false)
            look(again = true)
        }

        override fun onLost(network: Network) {
            networks -= network
            if (networks.isNotEmpty() || offSince != null) return
            left()
            look(again = true)
        }
    }

    private val onMotion = object : TriggerEventListener() {
        override fun onTrigger(event: TriggerEvent) = look()
    }

    private fun left() {
        offSince = SystemClock.elapsedRealtime()
        wifiSince = null
    }

    fun start() {
        left()
        connections.registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), onWifi, Handler(Looper.getMainLooper()))
        // Also when a walk has ended because the phone did not move for hours: then the next one may begin.
        watching = scope.launch { ListenService.walks.collect { look() } }
    }

    fun stop() {
        runCatching { connections.unregisterNetworkCallback(onWifi) }
        watching?.cancel()
        job?.cancel()
        rest()
    }

    private fun rest() {
        sensors.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)?.let { sensors.cancelTriggerSensor(onMotion, it) }
        if (lock.isHeld) lock.release()
    }

    private fun step() = ListenService.walks.value.let { walk ->
        // Not in the middle of a scan that somebody started.
        if (ListenService.until.value != null) Step.Nothing else stepOf(SystemClock.elapsedRealtime(), wifiSince, offSince, walk?.byItself, isPaused(context))
    }

    /** Called with each sign that something may have changed. [again]: what was being waited for does not count any more. */
    fun look(again: Boolean = false) {
        if (job?.isActive == true) if (again) job?.cancel() else return
        rest()
        job = scope.launch {
            while (true) {
                // The phone must not sleep while it waits; given back by itself if something hangs.
                lock.acquire(BACK_AFTER_MS + 60_000)
                when (val step = step()) {
                    is Step.Wait -> delay(step.ms)
                    Step.Nothing -> break
                    Step.End -> {
                        Log.i(TAG, "back on Wi-Fi: the walk ends")
                        ListenService.stop(context)
                        break
                    }
                    Step.Begin -> {
                        val going = isGoing(context)
                        if (going && step() == Step.Begin) {
                            Log.i(TAG, "left the Wi-Fi: a walk begins")
                            runCatching { ListenService.startWalk(context, byItself = true) }.onFailure { Log.w(TAG, "it could not begin: ${it.javaClass.simpleName}") }
                        } else if (!going) {
                            Log.i(TAG, "no Wi-Fi, but the phone stays where it is: no walk")
                            // The next short scan looks too, in case that the sensor says nothing.
                            sensors.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)?.let { sensors.requestTriggerSensor(onMotion, it) }
                        }
                        break
                    }
                }
            }
            if (lock.isHeld) lock.release()
        }
    }

    companion object {
        private val switch = MutableStateFlow(false)
        val on: StateFlow<Boolean> = switch

        private fun prefs(context: Context) = context.getSharedPreferences("leaving", Context.MODE_PRIVATE)
        fun isOn(context: Context) = prefs(context).getBoolean("on", false).also { switch.value = it }

        fun set(context: Context, on: Boolean) {
            prefs(context).edit { putBoolean("on", on).putBoolean("paused", false) }
            switch.value = on
            // It needs the service of the short scans.
            if (on && !History.isOn(context)) HistoryService.set(context, true) else HistoryService.leavingChanged()
        }

        private fun isPaused(context: Context) = prefs(context).getBoolean("paused", false)

        /** A walk was ended by hand, or the battery is low: no other one until the next Wi-Fi. */
        fun pause(context: Context, paused: Boolean) {
            if (isPaused(context) != paused) prefs(context).edit { putBoolean("paused", paused) }
        }
    }
}
