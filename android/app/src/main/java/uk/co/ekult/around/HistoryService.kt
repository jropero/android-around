package uk.co.ekult.around

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import java.time.Duration
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CHANNEL = "history"

/**
 * A scan of 30 s every 5 minutes, while the user has it on. The service stays, because Android lets it scan in the background only so;
 * an alarm wakes it, because its own timers stand still while the phone sleeps (as in Ping).
 */
class HistoryService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var stopScan: (() -> Unit)? = null
    private var before = emptySet<String>()
    private lateinit var lock: PowerManager.WakeLock
    private var leaving: Leaving? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lock = wakeLock("history")
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "History", NotificationManager.IMPORTANCE_MIN))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(HISTORY_ID, notice(null), SCANNING)
        } catch (e: RuntimeException) {
            // Started by Android in the background without the location "all the time": it goes on when the app is opened.
            Log.w(TAG, "history could not start: ${e.javaClass.simpleName}")
            stopSelf()
            return START_NOT_STICKY
        }
        running = this
        watchLeaving()
        schedule(this)
        scan()
        return START_STICKY
    }

    private fun watchLeaving() {
        val on = Leaving.isOn(this)
        if (on && leaving == null) leaving = Leaving(this, scope).also { it.start() }
        if (!on) {
            leaving?.stop()
            leaving = null
        }
    }

    private fun scan() {
        if (job?.isActive == true || Scanner.tapeAt != null || !canScan(this)) return
        lock.acquire(SNAP_MS + 30_000)
        val at = System.currentTimeMillis()
        val start = SystemClock.elapsedRealtime()
        val log = History.openLog(this, at)
        // GPS on some scans only: every 15 minutes, so it is not on all the time.
        // Nor while a walk rests: the phone is still where it was.
        val place = ListenService.restingPlace()
        val motion = Motion(start)
        // While the app is open, GPS is on anyway: this scan takes it over from the first page, which pauses, and keeps its tiles going.
        val senses = Senses(this, Tee(log, Newest.now), start, gps = place == null && (OpenTape.isOpen || gpsForShort(LocalDateTime.now())), motion = motion)
        place?.let(senses::stayedAt)
        val end = {
            Scanner.endTape()
            Scanner.use(this, "history", false)
            senses.stop()
            log.close()
            stopScan = null
        }
        stopScan = { end(); History.dropLog(this, at) }
        job = scope.launch {
            senses.start()
            Scanner.startTape(at, start, log, senses.fixes, fresh = false)
            Scanner.use(this@HistoryService, "history", true)
            delay(SNAP_MS)
            val recording = Scanner.tapeSoFar()
            end()
            if (recording != null) {
                val snap = Snap.of(recording, Scanner.explain(this@HistoryService, recording, hide = false).sights, before)
                before = recording.points.mapTo(HashSet()) { it.bssid }
                withContext(Dispatchers.IO) { History.save(applicationContext, snap, recording) }
                Log.i(TAG, "history: ${snap.devices} devices and ${snap.wifi} access points")
                getSystemService(NotificationManager::class.java).notify(HISTORY_ID, notice(snap))
            }
            coroutineContext[Job]?.children?.forEach { it.cancel() }
            if (motion.movedAt != null) {
                ListenService.mayMove()
                leaving?.look()
            }
            lock.release()
            // Apart from this scan, so that the next one is on time also if many must be read.
            scope.launch(Dispatchers.IO) { runCatching { News.after(applicationContext) }.onFailure { Log.w(TAG, "no news: ${it.javaClass.simpleName}") } }
        }
    }

    private fun giveWay() {
        job?.cancel()
        stopScan?.invoke()
        if (lock.isHeld) lock.release()
    }

    override fun onDestroy() {
        giveWay()
        leaving?.stop()
        leaving = null
        scope.cancel()
        running = null
        super.onDestroy()
    }

    private fun notice(snap: Snap?) = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_radar).setOngoing(true)
        .setContentTitle("A short scan every $SNAP_MINUTES minutes")
        .setContentText(snap?.let { "The last one: ${it.devices} devices, ${it.wifi} Wi-Fi senders" })
        .setContentIntent(openApp(this)).build()

    /** The alarm, a restart of the phone or an update of the app. */
    class Wake : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            ListenService.goOn(context)
            if (!History.isOn(context)) return
            val service = running
            if (service != null) {
                schedule(context)
                service.scan()
            } else {
                start(context)
            }
        }
    }

    companion object {
        /** In the same process, only used on the main thread. */
        @SuppressLint("StaticFieldLeak") // null when it ends
        private var running: HistoryService? = null

        /** Never fails: without permission it starts the next time the app is opened. */
        fun start(context: Context) {
            if (running != null) return
            runCatching { context.startForegroundService(Intent(context, HistoryService::class.java)) }.onFailure { schedule(context) }
        }

        fun set(context: Context, on: Boolean) {
            History.set(context, on)
            if (on) return start(context)
            Leaving.set(context, false)
            context.getSystemService(AlarmManager::class.java).cancel(alarm(context))
            context.stopService(Intent(context, HistoryService::class.java))
        }

        /** The setting of [Leaving]. */
        fun leavingChanged() = running?.watchLeaving()

        /** A 10-minute scan has more to tell: a short one that is running is dropped. */
        fun giveWay() = running?.giveWay()

        private fun alarm(context: Context) = PendingIntent.getBroadcast(context, WAKE_REQUEST, Intent(context, Wake::class.java), PendingIntent.FLAG_IMMUTABLE)

        @SuppressLint("MissingPermission") // asked before
        private fun schedule(context: Context) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val now = LocalDateTime.now()
            val at = SystemClock.elapsedRealtime() + Duration.between(now, nextSnap(now)).toMillis()
            // Exact only with the exception from saving battery; without it Android may be late.
            if (alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, alarm(context))
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, alarm(context))
            }
        }
    }
}
