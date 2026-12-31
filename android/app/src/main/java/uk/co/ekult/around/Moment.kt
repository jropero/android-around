package uk.co.ekult.around

/** A recording is cut into steps of this length. */
const val STEP_MS = 10_000L
/** One more than fits, for what arrives while it ends. */
const val STEPS = (LISTEN_MS / STEP_MS).toInt() + 1
private const val STEPS_PER_MINUTE = (60_000 / STEP_MS).toInt()

/** How many steps a recording has: a last part of less than half a step does not count. */
fun stepsIn(length: Long) = ((length + STEP_MS / 2) / STEP_MS).toInt().coerceIn(1, STEPS - 1)

/** How strong it was in a step, null if not heard. Older scans only know the minutes: then the strongest of the whole scan. */
fun Sight.levelAt(step: Int): Int? =
    if (levels.isEmpty()) level.takeIf { minutes shr (step / STEPS_PER_MINUTE) and 1 == 1 } else levels.getOrNull(step)?.takeIf { it != 0 }

/** Some only send now and then: heard in this step or the two before. */
fun Sight.recentAt(step: Int) = (step downTo maxOf(0, step - 2)).firstNotNullOfOrNull(::levelAt)

/** Android asks for networks only every 35 s and often gets only a part of them: heard in this step or the three before. */
fun Point.recentAt(step: Int) = (step downTo maxOf(0, step - 3)).firstNotNullOfOrNull { levels.getOrNull(it)?.takeIf { level -> level != 0 } }

/** The recording as if [step] were now. */
fun Around.at(step: Int): Around {
    val now = (step + 1) * STEP_MS
    val points = points.mapNotNull { p -> p.recentAt(step)?.let { p.copy(level = it) } }
    return copy(
        at = now,
        sights = sights.mapNotNull { sight -> sight.recentAt(step)?.let { sight.asOf(step, it, now) } },
        points = points,
        wifiAt = now.takeIf { this.points.any { it.levels.isNotEmpty() } },
        moment = true,
    )
}

/** As on the live page: without [minutes], and with the minute before. */
private fun Sight.asOf(step: Int, level: Int, now: Long): Sight {
    val seconds = (STEP_MS / 1000).toInt()
    val before = (step - STEPS_PER_MINUTE + 1..step).flatMap { one -> List(seconds) { if (one < 0) null else levelAt(one) } }
    return Sight(id, meaning, name, address, paired, connectable, level, minOf(first, now), minOf(last, now), times, adverts, before, recognisable, addressKind)
}

/** In which steps an AirTag away from its owner was heard. */
fun Around.airTagSteps(steps: Int): Set<Int> {
    val tags = sights.filter { it.meaning.airTag && it.meaning.kind == Kind.LOST }
    return (0 until steps).filterTo(HashSet()) { step -> tags.any { it.levelAt(step) != null } }
}
