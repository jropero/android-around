package uk.co.ekult.around

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "Around"
private const val CHANNEL = "listen"
private const val RUNNING_ID = 1
private const val DONE_ID = 2
private const val STOP = "stop"
private const val SAVE_EVERY_MS = 60_000L

/** Keeps listening for 10 minutes, also with the screen off. Only the user starts it, from the first page. */
class ListenService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lock: PowerManager.WakeLock? = null
    private var log: RawLog? = null
    private var senses: Senses? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            if (state.value == null) stopSelf() else scope.launch { finish() }
            return START_NOT_STICKY
        }
        if (state.value != null) return START_NOT_STICKY
        HistoryService.giveWay()
        val start = SystemClock.elapsedRealtime()
        val end = start + LISTEN_MS
        getSystemService(NotificationManager::class.java).run {
            createNotificationChannel(NotificationChannel(CHANNEL, "Listening for 10 minutes", NotificationManager.IMPORTANCE_LOW))
            cancel(DONE_ID)
        }
        startForeground(RUNNING_ID, runningNotice(), FOREGROUND_SERVICE_TYPE_LOCATION or FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "around:listen")
            .apply { acquire(LISTEN_MS + 30_000) }
        state.value = end
        val at = System.currentTimeMillis()
        val log = Recordings.openLog(this, at).also { log = it }
        val senses = Senses(this, log, start).also { senses = it }
        senses.start(scope)
        Scanner.startTape(at, start, log, senses.fixes)
        Scanner.use(this, "service", true)
        Log.i(TAG, "listening for 10 min")
        scope.launch {
            while (true) {
                val left = end - SystemClock.elapsedRealtime()
                if (left <= 0) break
                delay(minOf(left, SAVE_EVERY_MS))
                // So that not everything is lost if Android stops the app.
                Scanner.tapeSoFar()?.let { save(it) }
                log.flush()
            }
            finish()
        }
        return START_NOT_STICKY
    }

    private suspend fun save(recording: Recording) = withContext(Dispatchers.IO) { Recordings.save(applicationContext, recording) }

    private suspend fun finish() {
        val recording = Scanner.tapeSoFar() ?: return
        closeAll()
        save(recording)
        val around = Scanner.explain(this, recording, hide = false)
        val fresh = withContext(Dispatchers.IO) { Collection.add(applicationContext, recording, around, Scanner.tally(applicationContext, around)) }
        val tags = around.sights.count { it.meaning.airTag && it.meaning.kind == Kind.LOST }
        Log.i(TAG, "heard ${recording.heard.size} devices and ${recording.points.size} access points in ${recording.length / 1000} s")
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).notify(DONE_ID, doneNotice(recording, tags, fresh))
        stopSelf()
    }

    private fun closeAll() {
        Scanner.endTape()
        Scanner.use(this, "service", false)
        senses?.stop()
        senses = null
        log?.close()
        log = null
        state.value = null
    }

    override fun onDestroy() {
        scope.cancel()
        closeAll()
        lock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun notice() = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_radar)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))

    private fun runningNotice() = notice().setContentTitle("Listening to what is around")
        .setOngoing(true).setUsesChronometer(true).setChronometerCountDown(true).setWhen(System.currentTimeMillis() + LISTEN_MS)
        .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        .addAction(
            Notification.Action.Builder(
                null, "Stop now",
                PendingIntent.getService(this, 1, Intent(this, ListenService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE),
            ).build(),
        ).build()

    private fun doneNotice(recording: Recording, tags: Int, fresh: List<Species>) = notice().setAutoCancel(true)
        .setContentTitle("${recording.heard.size} Bluetooth addresses, ${recording.points.size} access points")
        .setContentText(if (fresh.isNotEmpty()) "New in the collection: ${freshText(fresh)}" else if (tags == 0) "No AirTag away from its owner" else "AirTags away from their owner: $tags").build()

    companion object {
        private val state = MutableStateFlow<Long?>(null)

        /** When it ends, in ms since the phone started; null while it does not run. */
        val until: StateFlow<Long?> = state

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ListenService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ListenService::class.java).setAction(STOP))
        }
    }
}
