package uk.co.ekult.around

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
import android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
import android.os.PowerManager

// What the services and notifications share. Two with the same number would replace each other, so all numbers are here.

const val LISTENING_ID = 1
const val LISTENED_ID = 2
const val HISTORY_ID = 3
const val FINDS_ID = 4
const val QUIET_ID = 5

/** Of the intents that wait in notifications and alarms. */
private const val OPEN_REQUEST = 0
const val STOP_REQUEST = 1
const val WAKE_REQUEST = 2
private const val DIARY_REQUEST = 3

/** What a service must say to be allowed to scan. */
const val SCANNING = FOREGROUND_SERVICE_TYPE_LOCATION or FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE

/** A tap opens the app: the first page, or what the short scans found ([diary]). */
fun openApp(context: Context, diary: Boolean = false): PendingIntent {
    val intent = Intent(context, MainActivity::class.java)
    return if (diary) PendingIntent.getActivity(context, DIARY_REQUEST, intent.putExtra(MainActivity.DIARY, true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    else PendingIntent.getActivity(context, OPEN_REQUEST, intent, PendingIntent.FLAG_IMMUTABLE)
}

/** Keeps the phone awake with the screen off. Given back once, however often it was taken. */
fun Context.wakeLock(name: String): PowerManager.WakeLock =
    getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "around:$name").apply { setReferenceCounted(false) }
