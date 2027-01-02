package uk.co.ekult.around

/** A film of several short scans one after another. Its clock jumps over the time between them. */
class Recent(val around: Around, val parts: List<Part>) {
    class Part(val real: Long, val virtual: Long, val length: Long)

    val virtualLength: Long get() = parts.lastOrNull()?.let { it.virtual + it.length } ?: 0L
    val scans: Int get() = parts.size

    /** Real time for a moment of the film. */
    fun clock(at: Float): Long {
        val t = at.toLong().coerceIn(0, virtualLength)
        val part = parts.lastOrNull { t >= it.virtual } ?: parts.firstOrNull() ?: return 0L
        return part.real + (t - part.virtual).coerceAtMost(part.length)
    }

    companion object {
        const val WINDOW_MS = 10 * 60_000L

        /** The short scans that began in the last ten minutes. [now]: Unix milliseconds. */
        fun lastTen(snaps: List<Snap>, now: Long): List<Snap> = snaps.filter { it.at in (now - WINDOW_MS)..now }.sortedBy { it.at }

        /** [scans]: start and length of each; [arounds]: what each heard, in the same order. Null if nothing. */
        fun of(scans: List<Pair<Long, Long>>, arounds: List<Around>): Recent? {
            if (scans.isEmpty() || scans.size != arounds.size) return null
            class MergedSight(var latest: Sight, val levels: IntArray, var first: Long, var last: Long, var level: Int, var times: Int)
            val sights = LinkedHashMap<String, MergedSight>()
            val pointMeta = LinkedHashMap<String, Point>()
            val pointLevels = LinkedHashMap<String, IntArray>()
            val parts = ArrayList<Part>()
            var virtual = 0L
            for (i in scans.indices) {
                val (realAt, length) = scans[i]
                val around = arounds[i]
                val steps = stepsIn(length)
                val chunk = steps * STEP_MS
                parts += Part(realAt, virtual, chunk)
                val offset = (virtual / STEP_MS).toInt()
                for (sight in around.sights) {
                    val levels = IntArray(STEPS)
                    if (sight.levels.isNotEmpty()) {
                        for (k in 0 until minOf(steps, sight.levels.size)) levels[offset + k] = sight.levels[k]
                    } else {
                        for (k in 0 until steps) levels[offset + k] = sight.level
                    }
                    val old = sights[sight.id]
                    if (old == null) {
                        sights[sight.id] = MergedSight(sight, levels, virtual + sight.first, virtual + sight.last, sight.level, sight.times)
                    } else {
                        for (k in levels.indices) if (levels[k] != 0 && (old.levels[k] == 0 || levels[k] > old.levels[k])) old.levels[k] = levels[k]
                        old.latest = sight
                        old.first = minOf(old.first, virtual + sight.first)
                        old.last = maxOf(old.last, virtual + sight.last)
                        old.level = maxOf(old.level, sight.level)
                        old.times += sight.times
                    }
                }
                for (point in around.points) {
                    val levels = pointLevels.getOrPut(point.bssid) { IntArray(STEPS) }
                    for (k in 0 until minOf(steps, point.levels.size)) {
                        val level = point.levels[k]
                        if (level != 0 && (levels[offset + k] == 0 || level > levels[offset + k])) levels[offset + k] = level
                    }
                    val old = pointMeta[point.bssid]
                    pointMeta[point.bssid] = if (old == null) point.copy(levels = emptyList()) else {
                        val newer = if (point.level >= old.level) point else old
                        newer.copy(level = maxOf(old.level, point.level), inUse = old.inUse || point.inUse, levels = emptyList())
                    }
                }
                virtual += chunk
            }
            val mergedSights = sights.values.map { m ->
                Sight(
                    m.latest.id, m.latest.meaning, m.latest.name, m.latest.address, m.latest.paired, m.latest.connectable,
                    m.level, m.first, m.last, m.times, m.latest.adverts, m.latest.history, m.latest.recognisable,
                    m.latest.addressKind, m.latest.minutes, m.levels.toList(),
                )
            }
            val mergedPoints = pointMeta.map { (id, point) -> point.copy(levels = pointLevels.getValue(id).toList()) }
            val around = Around(
                at = virtual, since = 0, sights = mergedSights, points = mergedPoints,
                wifiAt = virtual.takeIf { mergedPoints.isNotEmpty() }, recorded = true, rare = arounds.fold(emptyMap()) { all, one -> all + one.rare }, moment = false,
            )
            return Recent(around, parts)
        }
    }
}
