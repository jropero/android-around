package uk.co.ekult.around

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

const val SNAP_MINUTES = 5
const val SNAP_MS = 30_000L
const val SLOTS = 24 * 60 / SNAP_MINUTES
/** Ping compares its battery use from 0:00 to 7:00 on the same phone: no scans of our own in these nights. */
private val PAUSE_UNTIL: LocalDate = LocalDate.of(2027, 1, 8)
private const val PAUSE_ENDS = 7

fun isPaused(at: LocalDateTime) = at.toLocalDate() < PAUSE_UNTIL && at.hour < PAUSE_ENDS

/** Every 15 minutes a short scan also asks for a position and the sky, as the long ones do. */
fun gpsForShort(at: LocalDateTime) = at.minute % 15 == 0

/** The next one after [now]: at 12:00, 12:05… */
fun nextSnap(now: LocalDateTime): LocalDateTime {
    val next = now.truncatedTo(ChronoUnit.HOURS).plusMinutes((now.minute / SNAP_MINUTES + 1L) * SNAP_MINUTES)
    return if (isPaused(next)) next.toLocalDate().atTime(PAUSE_ENDS, 0) else next
}

/**
 * One short scan of the history. Its numbers are in the name of its file, so that a day can be shown without reading hundreds.
 * [counts]: of each [Group], in its order. [moved]: hardly any Wi-Fi of the scan before was still there.
 */
data class Snap(val at: Long, val length: Long, val counts: List<Int>, val connected: Int, val airTags: Int, val moved: Boolean) {
    val devices get() = counts.sum() - wifi
    val wifi get() = counts[Group.WIFI.ordinal]
    val kept get() = Kept(at, length, devices)
    val file get() = "$at-$length-${counts.joinToString(".")}-$connected-$airTags-${if (moved) 1 else 0}.json.gz"
    private val local get() = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    val day: LocalDate get() = local.toLocalDate()
    val slot get() = local.toLocalTime().toSecondOfDay() / (SNAP_MINUTES * 60)

    companion object {
        fun of(name: String): Snap? {
            val p = name.removeSuffix(".json.gz").split("-")
            if (p.size != 6 || !name.endsWith(".json.gz")) return null
            val counts = p[2].split(".").map { it.toIntOrNull() ?: return null }
            if (counts.size != Group.entries.size) return null
            return Snap(p[0].toLongOrNull() ?: return null, p[1].toLongOrNull() ?: return null, counts, p[3].toIntOrNull() ?: return null, p[4].toIntOrNull() ?: return null, p[5] == "1")
        }

        /** [before]: the addresses of the access points of the scan before. */
        fun of(recording: Recording, sights: List<Sight>, before: Set<String>): Snap {
            val now = recording.points.mapTo(HashSet()) { it.bssid }
            return Snap(
                recording.at, recording.length,
                Group.entries.map { group -> if (group == Group.WIFI) now.size else sights.count { it.meaning.kind in group.kinds } },
                recording.points.sumOf { loadOf(it)?.devices ?: 0 }, sights.count { it.meaning.airTag && it.meaning.kind == Kind.LOST },
                // With only a few networks it cannot be told.
                minOf(now.size, before.size) >= 3 && now.count { it in before } * 5 < minOf(now.size, before.size),
            )
        }
    }
}

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")

/** A day of the history: each step is one of its [SLOTS]. Without a scan (paused, phone off) nothing is said. */
class Day(snaps: List<Snap>) : Tiles {
    private val slots = arrayOfNulls<Snap>(SLOTS).also { all -> snaps.sortedBy { it.at }.forEach { all[it.slot] = it } }
    override val steps = SLOTS
    val first = slots.indexOfFirst { it != null }.coerceAtLeast(0)
    val last = slots.indexOfLast { it != null }.coerceAtLeast(0)
    val size = slots.count { it != null }
    val most = slots.maxOfOrNull { it?.devices ?: 0 } ?: 0

    fun at(slot: Int): Snap? = slots.getOrNull(slot)
    override fun isKnown(group: Group, step: Int) = slots[step] != null
    override fun count(group: Group, step: Int) = slots[step]?.counts?.get(group.ordinal) ?: 0
    override fun most(group: Group) = slots.maxOf { it?.counts?.get(group.ordinal) ?: 0 }
    override fun countAt(group: Group, time: Float): Float {
        val step = Film.stepAt(time).coerceIn(0, SLOTS - 1)
        val now = count(group, step)
        val before = if (step > 0 && isKnown(group, step - 1)) count(group, step - 1) else now
        return before + (now - before) * ((time - step * STEP_MS) / (STEP_MS - 1f)).coerceIn(0f, 1f)
    }

    override fun examples(group: Group, step: Int): String {
        val snap = slots[step] ?: return ""
        return when (group) {
            Group.WIFI -> if (snap.connected > 0) "${snap.connected} devices connected" else ""
            Group.AWAY -> if (snap.airTags == 1) "1 AirTag" else if (snap.airTags > 0) "${snap.airTags} AirTags" else ""
            else -> ""
        }
    }

    /** What is said in a slot. */
    fun captionAt(slot: Int): String {
        val snap = slots[slot] ?: return if (slot in first..last) "no scan at this time" else "no scans yet"
        return when {
            snap.devices == most && slots.indexOfFirst { it?.devices == most } == slot -> "the most of the day: $most devices"
            snap.moved -> "another place: the Wi-Fi around changed"
            snap.airTags > 0 && slots.indexOfFirst { (it?.airTags ?: 0) > 0 } == slot -> "the first AirTag of the day away from its owner"
            slot == first -> "the first scan of the day"
            slot == last -> "the last scan of the day"
            else -> "${snap.devices} devices and ${snap.wifi} Wi-Fi senders"
        }
    }

    companion object {
        fun clock(slot: Int): String = LocalTime.MIDNIGHT.plusMinutes(slot.toLong() * SNAP_MINUTES).format(CLOCK)
    }
}
