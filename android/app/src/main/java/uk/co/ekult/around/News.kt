package uk.co.ekult.around

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private const val FINDS = "finds"
private const val QUIET = "newcomers"
private const val FINDS_ID = 4
private const val QUIET_ID = 5
private const val AWAKE_MS = 60_000L

/** What a notification says. [loud]: a type that was never caught before, by day. */
class Tell(val title: String, val text: String, val loud: Boolean)

private fun list(names: List<String>) = names.distinct().let { it.take(3).joinToString() + if (it.size > 3) " and ${it.size - 3} more" else "" }

/** Null if there is nothing to tell. [told]: until when it was. [hidden]: no names of devices. */
fun tellOf(fresh: List<Pair<Long, Species>>, guests: List<Guest>, told: Long, now: Long, hidden: Boolean): Tell? {
    val types = fresh.filter { it.first > told }
    val came = guests.filter { it.at > told }
    if (isNight(now) || types.isEmpty() && came.isEmpty()) return null
    val slept = (types.map { it.first } + came.map { it.at }).any { isNight(it) }
    val title = listOfNotNull(
        when (types.size) {
            0 -> null
            1 -> "a new type"
            else -> "${types.size} new types"
        },
        when (came.size) {
            0 -> null
            1 -> "a newcomer"
            else -> "${came.size} newcomers"
        },
    ).joinToString(" and ")
    val text = list(types.map { it.second }.sortedByDescending { it.grade }.map { it.name } + came.map { it.title(hidden) })
    return Tell(if (slept) "While you slept: $title" else title.replaceFirstChar(Char::uppercase), text, loud = types.isNotEmpty() && !slept)
}

fun Guest.title(hidden: Boolean) = if (hidden) what else name ?: what

/** Tells what the short scans found, also when the app is not open. At night it waits for the morning. */
object News {
    private val state = MutableStateFlow(Long.MAX_VALUE)
    /** When the user last looked; everything found since is new to them. */
    val looked: StateFlow<Long> = state

    private fun prefs(context: Context) = context.getSharedPreferences("news", Context.MODE_PRIVATE)

    /** What was there before the first time is no news. */
    private fun begun(context: Context) = prefs(context).also { prefs ->
        val now = System.currentTimeMillis()
        if (!prefs.contains("told")) prefs.edit { putLong("told", now).putLong("looked", now) }
    }

    fun load(context: Context) {
        state.value = begun(context).getLong("looked", 0)
    }

    /** The page is open. What is marked as new on it stays so until [load]. */
    fun look(context: Context) {
        val now = System.currentTimeMillis()
        prefs(context).edit { putLong("told", now).putLong("looked", now) }
        context.getSystemService(NotificationManager::class.java).run { cancel(FINDS_ID); cancel(QUIET_ID) }
    }

    /** After a short scan: into the collection, and told if it is worth it. */
    suspend fun after(context: Context) {
        val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "around:news").apply { acquire(AWAKE_MS) }
        try {
            val prefs = begun(context)
            History.load(context)
            Walks.load(context)
            val snaps = History.all.value
            // The 10-minute scans come in by themselves.
            TwinBook.fill(context)
            Collection.fill(context, emptyList(), snaps)
            Guests.fill(context, snaps)
            val now = System.currentTimeMillis()
            val tell = tellOf(Collection.album.value.firstByHistory, Guests.book.value.guests, prefs.getLong("told", now), now, Hide.isOn(context)) ?: return
            prefs.edit { putLong("told", now) }
            show(context, tell)
        } finally {
            if (lock.isHeld) lock.release()
        }
    }

    private fun show(context: Context, tell: Tell) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(FINDS, "New types", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(QUIET, "Newcomers, and what came at night", NotificationManager.IMPORTANCE_LOW),
            ),
        )
        val open = Intent(context, MainActivity::class.java).putExtra(MainActivity.DIARY, true)
        manager.notify(
            if (tell.loud) FINDS_ID else QUIET_ID,
            Notification.Builder(context, if (tell.loud) FINDS else QUIET).setSmallIcon(R.drawable.ic_radar).setAutoCancel(true)
                .setContentTitle(tell.title).setContentText(tell.text).setStyle(Notification.BigTextStyle().bigText(tell.text))
                .setContentIntent(PendingIntent.getActivity(context, 3, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build(),
        )
    }
}
