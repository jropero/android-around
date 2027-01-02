package uk.co.ekult.around

import kotlinx.serialization.Serializable

/**
 * The fullest moment of a scan, as its radar shows it: who was heard in this [step] or the two before, so within 30 s.
 * [kinds]: how many of each colour of the radar, in the order of [Dot]. 0 [devices]: looked for, but not known.
 */
@Serializable
class Crowd(val step: Int, val devices: Int, val kinds: List<Int> = emptyList(), val place: Place? = null) {
    fun at(place: Place?) = Crowd(step, devices, kinds, place)
    /** When it was, for a scan that began at [start]. */
    fun momentOf(start: Long) = start + Film.restAt(step).toLong()

    companion object {
        /** Instead of the id of a type, where places are looked for. */
        const val ID = "the fullest moment"

        /** As if something had been heard in this step only: for what looks for the place of a thing. */
        fun levelsAt(step: Int) = List(STEPS) { if (it == step) -50 else 0 }
    }
}

fun crowdOf(around: Around, fixes: List<Fix>): Crowd {
    // Older scans only know the minutes.
    if (around.sights.none { it.levels.isNotEmpty() }) return Crowd(0, 0)
    val step = (0 until stepsIn(around.at)).maxBy { step -> around.sights.count { it.recentAt(step) != null } }
    val there = around.sights.filter { it.recentAt(step) != null }
    val kinds = there.groupingBy(Dot::of).eachCount()
    return Crowd(step, there.size, Dot.entries.filter { it != Dot.OWN }.map { kinds[it] ?: 0 }, placeOf(Crowd.levelsAt(step), fixes))
}
