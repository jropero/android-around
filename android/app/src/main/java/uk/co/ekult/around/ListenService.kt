package uk.co.ekult.around

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.os.BatteryManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private const val TAG = "Around"
private const val CHANNEL = "listen"
private const val RUNNING_ID = 1
private const val DONE_ID = 2
private const val LISTEN = "listen"
private const val WALK = "walk"
private const val STOP = "stop"
private const val SAVE_EVERY_MS = 60_000L
private const val TICK_MS = 5_000L
/** Longer than a tick and than a look whether the phone moves: if the app hangs, the phone still sleeps. */
private const val AWAKE_MS = 90_000L

/** A walk that goes on. [since] and [changed] are dates; [changed]: when it began to move or to rest. */
data class Walking(val since: Long, val moving: Boolean, val changed: Long, val metres: Int)

/**
 * Keeps listening, also with the screen off: for 10 minutes, or for a whole walk. Only the user starts it, from the first page.
 *
 * A walk is one 10-minute scan after another while the phone moves. At rest this only waits for the sensor that wakes the phone
 * when it is carried away (as in Ping), and [HistoryService] scans as usual. The service stays meanwhile, or Android would not let
 * it listen again in the background.
 */
class ListenService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var lock: PowerManager.WakeLock
    private var part: Part? = null
    private var walkJob: Job? = null
    private var walk: Walk? = null
    /** The scans of a walk are saved one after the other, while the next one runs. */
    private var saving: Job? = null
    private var ending = false

    /** One scan. */
    private class Part(val at: Long, val start: Long, val log: RawLog, val senses: Senses, val scope: CoroutineScope)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "around:listen").apply { setReferenceCounted(false) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Listening", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Without an intent Android starts it again after it stopped the app: only walks ask for that.
        val action = intent?.action ?: WALK
        if (action == STOP) {
            when {
                walking.value != null -> scope.launch { endWalk(null) }
                state.value != null -> scope.launch { finish() }
                !ending -> stopSelf()
            }
            return START_NOT_STICKY
        }
        // Then it may only go on with a walk, never begin one.
        if (intent == null && Walks.current(this)?.isForgotten(System.currentTimeMillis()) != false) {
            stopSelf()
            return START_NOT_STICKY
        }
        val busy = state.value != null || walking.value != null || ending
        try {
            if (!busy) startForeground(RUNNING_ID, if (action == WALK) walkNotice(true) else runningNotice(), TYPES)
        } catch (e: RuntimeException) {
            // In the background, without the location "all the time": the walk goes on when the app is opened.
            Log.w(TAG, "could not listen: ${e.javaClass.simpleName}")
            stopSelf()
            return START_NOT_STICKY
        }
        if (busy) return if (walking.value != null) START_STICKY else START_NOT_STICKY
        getSystemService(NotificationManager::class.java).cancel(DONE_ID)
        if (action == WALK) {
            startWalk()
            return START_STICKY
        }
        listenOnce()
        return START_NOT_STICKY
    }

    private fun listenOnce() {
        HistoryService.giveWay()
        lock.acquire(LISTEN_MS + 30_000)
        val part = begin(null)
        val end = part.start + LISTEN_MS
        state.value = end
        Log.i(TAG, "listening for 10 min")
        scope.launch {
            while (true) {
                val left = end - SystemClock.elapsedRealtime()
                if (left <= 0) break
                delay(minOf(left, SAVE_EVERY_MS))
                saveSoFar()
            }
            finish()
        }
    }

    /** A scan begins; one that still runs must have been taken from the [Scanner] before. */
    private fun begin(motion: Motion?): Part {
        val at = System.currentTimeMillis()
        val start = SystemClock.elapsedRealtime()
        val log = Recordings.openLog(this, at)
        val senses = Senses(this, log, start, motion = motion)
        val partScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
        senses.start(partScope)
        // On a walk the page that somebody may be looking at is not emptied.
        Scanner.startTape(at, start, log, senses.fixes, fresh = motion == null)
        Scanner.use(this, "service", true)
        return Part(at, start, log, senses, partScope).also { part = it }
    }

    /** So that not everything is lost if Android stops the app. */
    private suspend fun saveSoFar() {
        val recording = Scanner.tapeSoFar() ?: return
        part?.log?.flush()
        withContext(Dispatchers.IO) { Recordings.save(applicationContext, recording) }
    }

    /** For good, and into the collection. Its log must be complete for that. */
    private suspend fun keep(part: Part, recording: Recording): Pair<Around, List<Species>> {
        withContext(Dispatchers.IO) {
            part.log.close()
            Recordings.save(applicationContext, recording)
        }
        val around = Scanner.explain(this, recording, hide = false)
        val tally = Scanner.tally(applicationContext, around)
        val fresh = withContext(Dispatchers.IO) { Collection.add(applicationContext, recording, around, tally) }
        Log.i(TAG, "heard ${recording.heard.size} devices and ${recording.points.size} access points in ${recording.length / 1000} s")
        return around to fresh
    }

    private fun Part.release() {
        scope.cancel()
        senses.stop()
    }

    private suspend fun finish() {
        val part = part ?: return
        val recording = Scanner.tapeSoFar() ?: return
        ending = true
        closeAll()
        val (around, fresh) = keep(part, recording)
        val tags = around.sights.count { it.meaning.airTag && it.meaning.kind == Kind.LOST }
        leave(doneNotice("${recording.heard.size} Bluetooth addresses, ${recording.points.size} access points", tags, fresh))
    }

    private fun leave(notice: Notification?) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        notice?.let { getSystemService(NotificationManager::class.java).notify(DONE_ID, it) }
        ending = false
        stopSelf()
    }

    // The walk

    private fun startWalk() {
        val now = System.currentTimeMillis()
        val open = Walks.current(this)
        // Stopped by Android in the middle: it goes on, unless that was long ago.
        open?.takeIf { it.isForgotten(now) }?.let { Walks.put(this, it.copy(end = it.seen)) }
        val walk = open?.takeIf { !it.isForgotten(now) } ?: Walk(now)
        update(walk)
        walking.value = Walking(walk.at, true, now, walk.metres)
        Log.i(TAG, if (walk.at == now) "walk begins" else "walk goes on")
        walkJob = scope.launch {
            var why: String? = null
            while (why == null) {
                show(true)
                why = listenWhileMoving()
                if (why == null) {
                    show(false)
                    if (!waitUntilMoving()) why = "It ended by itself: you did not move for ${WALK_ENDS_MS / 3_600_000} hours."
                }
            }
            // On its own, as ending the walk ends this job.
            scope.launch { endWalk(why) }
        }
    }

    private fun update(new: Walk) {
        walk = new
        Walks.put(this, new)
    }

    private fun show(moving: Boolean) {
        walking.value = walking.value?.copy(moving = moving, changed = System.currentTimeMillis())
        getSystemService(NotificationManager::class.java).notify(RUNNING_ID, walkNotice(moving))
        Log.i(TAG, if (moving) "walk: moving" else "walk: resting")
    }

    /** One scan after the other, until the phone rests: null. Otherwise why the walk must end. */
    private suspend fun listenWhileMoving(): String? {
        lock.acquire(AWAKE_MS)
        HistoryService.giveWay()
        restsAt = null
        val motion = Motion(SystemClock.elapsedRealtime())
        beginPart(motion)
        var savedAt = SystemClock.elapsedRealtime()
        while (true) {
            val part = part ?: return null
            delay(minOf(TICK_MS, part.start + LISTEN_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            lock.acquire(AWAKE_MS)
            val now = SystemClock.elapsedRealtime()
            val place = part.senses.fixes.lastOrNull { it.accuracy <= 40f }
            if (place != null) restsAt = place.copy(t = part.start + place.t)
            walking.value = walking.value?.copy(metres = (walk?.metres ?: 0) + Route(part.senses.fixes).metres)
            if (isBatteryLow()) {
                endPart()
                return "It ended by itself: the battery is at $WALK_BATTERY% or less."
            }
            if (motion.stillFor(now) >= REST_AFTER_MS) {
                endPart()
                // Only a position from this stay.
                restsAt = restsAt?.takeIf { now - it.t <= REST_AFTER_MS }
                Scanner.use(this, "service", false)
                // The last scan is saved before the phone may sleep.
                saving?.join()
                lock.release()
                return null
            }
            if (now >= part.start + LISTEN_MS) {
                endPart { beginPart(motion) }
                savedAt = now
            } else if (now - savedAt >= SAVE_EVERY_MS) {
                savedAt = now
                saveSoFar()
                walk?.let { update(it.copy(seen = System.currentTimeMillis() - motion.stillFor(now))) }
            }
        }
    }

    private fun beginPart(motion: Motion) {
        val part = begin(motion)
        walk?.let { update(it.copy(parts = it.parts + part.at, seen = part.at)) }
    }

    /** [next] begins before this one is saved, so that nothing is missed between them. */
    private fun endPart(next: (() -> Unit)? = null) {
        val old = part ?: return
        val recording = Scanner.tapeSoFar()
        Scanner.endTape()
        part = null
        next?.invoke()
        old.release()
        if (recording == null) return
        walk?.let { update(it.copy(metres = it.metres + Route(recording.fixes).metres)) }
        val before = saving
        saving = scope.launch {
            before?.join()
            keep(old, recording)
        }
    }

    private fun isBatteryLow() = getSystemService(BatteryManager::class.java).let { !it.isCharging && it.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..WALK_BATTERY }

    /** False if the walk was forgotten. The phone sleeps meanwhile. */
    private suspend fun waitUntilMoving(): Boolean {
        val over = SystemClock.elapsedRealtime() + WALK_ENDS_MS - REST_AFTER_MS
        while (true) {
            waitForSign(over)
            if (isGoing(this)) return true
            if (SystemClock.elapsedRealtime() >= over) return false
            Log.i(TAG, "walk: touched, but it stays")
            lock.release()
        }
    }

    /** Until the sensor says that the phone is carried away, a short scan saw it shaking, or the time is over. Then the phone is awake. */
    private suspend fun waitForSign(over: Long) = suspendCancellableCoroutine { go ->
        val sensors = getSystemService(SensorManager::class.java)
        val alarms = getSystemService(AlarmManager::class.java)
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)
        var clean = {}
        val wake = {
            if (go.isActive) {
                lock.acquire(AWAKE_MS)
                clean()
                go.resume(Unit)
            }
        }
        val onMotion = object : TriggerEventListener() {
            override fun onTrigger(event: TriggerEvent) = wake()
        }
        val onTime = AlarmManager.OnAlarmListener { wake() }
        clean = {
            sign = null
            sensors.cancelTriggerSensor(onMotion, sensor)
            alarms.cancel(onTime)
        }
        sign = wake
        if (sensor == null || !sensors.requestTriggerSensor(onMotion, sensor)) Log.w(TAG, "walk: only the short scans can tell when it goes on")
        alarms.setWindow(AlarmManager.ELAPSED_REALTIME_WAKEUP, over, 10 * 60_000L, "around:walk", onTime, Handler(Looper.getMainLooper()))
        go.invokeOnCancellation { clean() }
    }

    private suspend fun endWalk(why: String?) {
        if (ending) return
        ending = true
        lock.acquire(AWAKE_MS)
        walkJob?.cancelAndJoin()
        walking.value = null
        restsAt = null
        endPart()
        Scanner.use(this, "service", false)
        saving?.join()
        val now = System.currentTimeMillis()
        val done = walk?.let { it.copy(end = if (why == null) now else maxOf(it.seen, it.at)) }
        done?.let { update(it) }
        walk = null
        Log.i(TAG, "walk ends")
        val scans = done?.scans(Recordings.all.value).orEmpty()
        val album = Collection.album.value
        val fresh = scans.flatMap { album.newIn(it.at) }
        leave(
            notice().setAutoCancel(true).setContentTitle("The walk: ${span(scans.sumOf { it.length })} of listening, ${metresText(done?.metres ?: 0)}")
                .setContentText(listOfNotNull(why, if (fresh.isEmpty()) "Nothing new in the collection." else "New in the collection: ${freshText(fresh)}.").joinToString(" ")).build(),
        )
    }

    private fun closeAll() {
        // While a walk rests, the tape is one of the history.
        if (part != null) Scanner.endTape()
        Scanner.use(this, "service", false)
        part?.release()
        part = null
        state.value = null
        walking.value = null
        restsAt = null
    }

    override fun onDestroy() {
        val cut = part
        closeAll()
        cut?.log?.close()
        scope.cancel()
        if (lock.isHeld) lock.release()
        super.onDestroy()
    }

    private fun notice() = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_radar)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))

    private fun Notification.Builder.withStop(text: String) = setOngoing(true).setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        .addAction(
            Notification.Action.Builder(
                null, text,
                PendingIntent.getService(this@ListenService, 1, Intent(this@ListenService, ListenService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE),
            ).build(),
        ).build()

    private fun runningNotice() = notice().setContentTitle("Listening to what is around")
        .setUsesChronometer(true).setChronometerCountDown(true).setWhen(System.currentTimeMillis() + LISTEN_MS).withStop("Stop now")

    private fun walkNotice(moving: Boolean) = notice()
        .setContentTitle(if (moving) "Walk: listening all the time" else "Walk: resting")
        .setContentText(if (moving) "It rests when you sit down." else "It goes on by itself when you move.")
        .setOnlyAlertOnce(true).withStop("End the walk")

    private fun doneNotice(title: String, tags: Int, fresh: List<Species>) = notice().setAutoCancel(true).setContentTitle(title)
        .setContentText(if (fresh.isNotEmpty()) "New in the collection: ${freshText(fresh)}" else if (tags == 0) "No AirTag away from its owner" else "AirTags away from their owner: $tags").build()

    companion object {
        private const val TYPES = FOREGROUND_SERVICE_TYPE_LOCATION or FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        private val state = MutableStateFlow<Long?>(null)
        private val walking = MutableStateFlow<Walking?>(null)

        /** When the 10 minutes end, in ms since the phone started; null while they do not run. */
        val until: StateFlow<Long?> = state

        /** Null without a walk. */
        val walks: StateFlow<Walking?> = walking

        /** The last good position of a walk, its time in ms since the phone started. Only used on the main thread, as [sign]. */
        private var restsAt: Fix? = null
        private var sign: (() -> Unit)? = null

        /** Where a walk rests: the short scans need no GPS then (as Ping repeats its last position). Null if it does not rest, or that is not known. */
        fun restingPlace(): Fix? = restsAt?.takeIf { walking.value?.moving == false }

        /** A short scan saw the phone shaking while the walk rests. */
        fun mayMove() {
            sign?.invoke()
        }

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ListenService::class.java).setAction(LISTEN))
        }

        fun startWalk(context: Context) {
            context.startForegroundService(Intent(context, ListenService::class.java).setAction(WALK))
        }

        /** A walk that Android cut off. Never fails: without permission it goes on when the app is opened. */
        fun goOn(context: Context) {
            if (walking.value != null || state.value != null || Walks.current(context) == null) return
            val walk = Walks.current(context) ?: return
            if (walk.isForgotten(System.currentTimeMillis())) return Walks.put(context, walk.copy(end = walk.seen))
            runCatching { startWalk(context) }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ListenService::class.java).setAction(STOP))
        }
    }
}
