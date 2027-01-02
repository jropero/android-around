package uk.co.ekult.around

import kotlin.math.abs

/** In a film the raw log is read in parts of this length: fine enough to see movement. */
const val FRAME_MS = 2_000L
const val FRAMES_PER_STEP = (STEP_MS / FRAME_MS).toInt()
/** Signals tremble: each is the mean of this many frames before and after, nearer ones counting more. */
private const val SMOOTH = 4
/** Between two captions, so that there is time to read them. */
private const val APART = 4
/** Who came or went is counted over so many steps: 30 s. */
private const val COUNTED = 3
/** The list of them: with so many new lines in a step (2 s in the film), each stays 5 s at least. */
private const val PER_STEP = 2
const val LINES = 5
private const val WALKING = 0.6f
private const val STANDING = 0.4f
/** A tile has little room; the lists say it in full. */
private val SHORT = mapOf(
    "iPhone, iPad, Mac or watch" to "iPhone or like it",
    "Something in Apple's Find My" to "Apple Find My",
    "Thing in Apple's Find My" to "Apple Find My",
    "Tag or other thing with Apple's Find My" to "tag or like it",
    "Probably an AirTag, its owner near" to "maybe AirTag",
    "Thing in Google's Find Hub" to "Google Find Hub",
    "Headphones by Apple or Beats" to "Apple or Beats",
    "Headphones or other accessory for Android" to "for Android",
    "TV, speaker or Mac with AirPlay" to "with AirPlay",
)
/** Their tile says it already. */
private val AWAY_FROM = Regex(",? away from its owner$")

/** What a film takes from a [RawLog]. [levels]: per address the mean of each frame, NaN where it was not heard. */
class Raw(val levels: Map<String, FloatArray>, /** Metres per second in each step; null without a good position. */ val pace: List<Float?>)

/** As [joined] for devices. */
fun Raw.joined(twins: Map<String, String>): Raw = if (twins.isEmpty()) this else Raw(
    levels.entries.groupBy({ twins[it.key] ?: it.key }, { it.value }).mapValues { (_, all) ->
        all.reduce { a, b -> FloatArray(a.size) { i -> if (a[i].isNaN()) b[i] else if (b[i].isNaN()) a[i] else maxOf(a[i], b[i]) } }
    },
    pace,
)

fun rawOf(lines: Sequence<String>): Raw {
    class Sum { val total = FloatArray(STEPS * FRAMES_PER_STEP); val count = IntArray(STEPS * FRAMES_PER_STEP) }
    val addresses = HashMap<String, String>()
    val sums = HashMap<String, Sum>()
    val speeds = List(STEPS) { ArrayList<Float>() }
    for (line in lines) {
        val p = line.split('\t')
        when (p[0]) {
            "A" -> if (p.size > 2) addresses[p[1]] = p[2]
            "b" -> if (p.size > 4) {
                val frame = ((p[1].toLongOrNull() ?: continue) / FRAME_MS).toInt()
                val level = p[4].toFloatOrNull() ?: continue
                val sum = sums.getOrPut(addresses[p[2]] ?: continue) { Sum() }
                if (frame in sum.count.indices) { sum.total[frame] += level; sum.count[frame]++ }
            }
            "g" -> if (p.size > 6 && (p[4].toFloatOrNull() ?: 999f) <= 40f) {
                val step = ((p[1].toLongOrNull() ?: continue) / STEP_MS).toInt()
                p[6].toFloatOrNull()?.let { speeds.getOrNull(step)?.add(it) }
            }
        }
    }
    return Raw(
        sums.mapValues { (_, sum) -> FloatArray(sum.count.size) { if (sum.count[it] == 0) Float.NaN else sum.total[it] / sum.count[it] } },
        speeds.map { all -> all.sorted().getOrNull(all.size / 2) },
    )
}

/** What a tile or a box has room for. */
private fun shortOf(sight: Sight) = sight.meaning.title.replace(AWAY_FROM, "").let { SHORT[it] ?: it }

/** One line of who came or went: a device, or several that say the same. [id]: only of a single one. */
data class Passing(val step: Int, val came: Boolean, val text: String, val count: Int, val id: String?, val strong: Boolean)

/** Something worth a caption. */
data class KeyMoment(val step: Int, val text: String, val strong: Boolean = false)

/** The tiles of the film, two in a row. Every [Kind] is in one, so that together they are all devices. */
enum class Group(val label: String, val about: String, val kinds: Set<Kind>) {
    APPLE("Apple devices", Kind.APPLE.about, setOf(Kind.APPLE)),
    CARRIED("headphones", "Headphones, and also hearing aids, watches and phones that say what they are.", setOf(Kind.AUDIO, Kind.WEARABLE, Kind.PHONE)),
    FINDABLE("findable, owner near", Kind.FINDABLE.about, setOf(Kind.FINDABLE)),
    AWAY("owner away", Kind.LOST.about, setOf(Kind.LOST)),
    SCREENS("TVs, speakers", Kind.SCREEN.about, setOf(Kind.SCREEN)),
    THINGS("other things", "Computers, lamps, beacons, machines: what says what it is, and is not usually carried.", setOf(Kind.COMPUTER, Kind.HOME, Kind.BEACON, Kind.INPUT, Kind.MACHINE, Kind.DRONE)),
    WIFI("Wi-Fi senders", "", emptySet()),
    QUIET("little known", "They say who made them at most, and not what they are.", setOf(Kind.MAKER, Kind.SILENT)),
}

/** What [FilmTiles] shows: a scan ([Film]) or a day of the history ([Day]). Times as in a film: [STEP_MS] for each step. */
interface Tiles {
    val steps: Int
    fun isKnown(group: Group, step: Int): Boolean
    fun count(group: Group, step: Int): Int
    fun countAt(group: Group, time: Float): Float
    fun most(group: Group): Int
    fun examples(group: Group, step: Int): String
}

/** One device in the film. */
class Actor(val sight: Sight, private val there: BooleanArray, levels: FloatArray) {
    private val smooth = smoothed(levels)

    fun isThere(step: Int) = there.getOrElse(step) { false }

    fun levelAt(step: Int): Float = smooth[minOf(step * FRAMES_PER_STEP + FRAMES_PER_STEP / 2, smooth.size - 1)]

    /** How long it was there without a break until [step], in steps. */
    fun stayed(step: Int): Int {
        var from = step
        while (from >= 0 && there[from]) from--
        return step - from
    }
}

/** Without gaps and trembling. */
private fun smoothed(levels: FloatArray): FloatArray {
    val full = levels.copyOf()
    var last = -1
    for (i in full.indices) {
        if (full[i].isNaN()) continue
        for (j in last + 1 until i) full[j] = if (last < 0) full[i] else full[last] + (full[i] - full[last]) * (j - last) / (i - last)
        last = i
    }
    for (j in last + 1 until full.size) full[j] = if (last < 0) -100f else full[last]
    return FloatArray(full.size) { i ->
        var sum = 0f
        var weight = 0f
        for (d in -SMOOTH..SMOOTH) {
            val value = full.getOrNull(i + d) ?: continue
            val w = SMOOTH + 1f - abs(d)
            sum += value * w
            weight += w
        }
        sum / weight
    }
}

/** A whole scan, ready to be played. Who is there in a step is the same as in [Around.at]; the raw log only adds the movement. */
class Film(private val whole: Around) : Tiles {
    override val steps = stepsIn(whole.at)
    private val fine = whole.raw != null
    /** The first scan has no levels per moment: nothing comes closer or goes away. */
    val moves = whole.sights.any { it.levels.isNotEmpty() }
    val actors: List<Actor> = whole.sights.map { sight ->
        val raw = whole.raw?.levels?.get(sight.id)
        Actor(
            sight, BooleanArray(steps) { sight.recentAt(it) != null },
            FloatArray(steps * FRAMES_PER_STEP) { frame ->
                val step = frame / FRAMES_PER_STEP
                raw?.get(frame) ?: if (frame % FRAMES_PER_STEP == FRAMES_PER_STEP / 2) sight.levelAt(step)?.toFloat() ?: Float.NaN else Float.NaN
            },
        )
    }
    val present = List(steps) { step -> actors.count { it.isThere(step) } }
    /** Not there in the step before. At the start nobody is new. */
    val came = List(steps) { step -> if (step == 0) 0 else actors.count { it.isThere(step) && !it.isThere(step - 1) } }
    /** Heard for the first time, and for the last: who is only silent for a while neither comes nor goes. */
    private val arrivals: Map<Int, List<Sight>> = actors.groupBy({ a -> (0 until steps).firstOrNull(a::isThere) ?: -1 }, { it.sight }) - setOf(-1, 0)
    private val departures: Map<Int, List<Sight>> = actors.groupBy({ a -> (0 until steps).lastOrNull(a::isThere)?.plus(1) ?: -1 }, { it.sight }) - setOf(-1, steps)
    private fun lately(by: Map<Int, List<Sight>>) = List(steps) { step -> (step - COUNTED + 1..step).sumOf { by[it].orEmpty().size } }
    /** How many in the last [COUNTED] steps. */
    val newLately = lately(arrivals)
    val goneLately = lately(departures)

    /** Who came and went, in the order of the film. Only so many of each step that there is time to read them: one of each if possible. */
    private val passings: List<Passing> = (0 until steps).flatMap { step ->
        val came = passers(arrivals[step].orEmpty(), step, true)
        val went = passers(departures[step].orEmpty(), step, false)
        val first = listOfNotNull(came.firstOrNull(), went.firstOrNull())
        first + (came.drop(1) + went.drop(1)).take(PER_STEP - first.size)
    }
    /** The last ones until [step], the newest first. */
    fun passingsAt(step: Int): List<Passing> = passings.subList(0, passings.count { it.step <= step }).takeLast(LINES).reversed()

    /** Drones first, then those with a name, then finders away from their owner (outdoors so many that no name would be seen), then the kinds that say what they are; the nearest first among equals. */
    private fun passers(all: List<Sight>, step: Int, came: Boolean): List<Passing> {
        fun alarming(sight: Sight) = sight.meaning.kind == Kind.LOST || sight.meaning.kind == Kind.DRONE
        fun rank(sight: Sight) = when {
            sight.meaning.kind == Kind.DRONE -> 0
            sight.name != null -> 1
            sight.meaning.kind == Kind.LOST -> 2
            sight.meaning.kind !in Group.QUIET.kinds -> 3
            sight.meaning.kind == Kind.MAKER -> 4
            else -> 5
        }
        return all.groupBy { if (it.name != null && it.meaning.kind != Kind.SILENT) "${it.name}, ${shortOf(it)}" else if (it.meaning.kind == Kind.LOST) "${shortOf(it)} away" else it.title }.entries
            .sortedWith(compareBy({ (_, same) -> same.minOf(::rank) }, { (_, same) -> -same.maxOf { it.level } }, { it.key }))
            .map { (text, same) -> Passing(step, came, text, same.size, same.singleOrNull()?.id, same.any(::alarming)) }
    }
    val tags = whole.airTagSteps(steps)
    val pace: List<Float?> = List(steps) { whole.raw?.pace?.getOrNull(it) }
    private val senders: List<List<Point>> = List(steps) { step -> whole.points.filter { it.recentAt(step) != null } }
    /** Access points. Null while there was no list yet. */
    val networks: List<Int?> = senders.map { it.size.takeIf { size -> size > 0 } }
    /** Added up over the access points that tell it. */
    private val connected = senders.map { all -> all.sumOf { loadOf(it)?.devices ?: 0 } }
    private val unprotected = senders.map { all -> all.count { guardOf(it.capabilities) == Guard.OPEN } }

    private val counts: Map<Group, List<Int>> = Group.entries.associateWith { group ->
        val own = actors.filter { it.sight.meaning.kind in group.kinds }
        List(steps) { step -> if (group == Group.WIFI) networks[step] ?: 0 else own.count { it.isThere(step) } }
    }
    private val peaks = counts.mapValues { it.value.max() }
    override fun isKnown(group: Group, step: Int) = group != Group.WIFI || networks[step] != null
    override fun count(group: Group, step: Int) = counts.getValue(group)[step]
    override fun most(group: Group) = peaks.getValue(group)

    /** On the way from the step before; at the end of a step, where a film stops, exactly what the lists say. */
    override fun countAt(group: Group, time: Float) = between(counts.getValue(group), time)
    fun presentAt(time: Float) = between(present, time)
    private fun between(all: List<Int>, time: Float): Float {
        val step = stepAt(time).coerceIn(0, steps - 1)
        val before = all[maxOf(0, step - 1)]
        val part = (time - step * STEP_MS) / (STEP_MS - 1f)
        return before + (all[step] - before) * part.coerceIn(0f, 1f)
    }

    /** What is most frequent in a tile. */
    private val texts: Map<Group, List<String>> = Group.entries.associateWith { group ->
        val own = actors.filter { it.sight.meaning.kind in group.kinds }
        List(steps) { step ->
            if (group == Group.WIFI && networks[step] == null) {
                "not known at this moment"
            } else if (group == Group.WIFI) {
                listOfNotNull(
                    connected[step].takeIf { it > 0 }?.let { "$it devices connected" },
                    unprotected[step].takeIf { it > 0 }?.let { "$it without a password" },
                ).joinToString()
            } else {
                own.filter { it.isThere(step) }.groupingBy { shortOf(it.sight) }.eachCount().entries
                    .sortedWith(compareBy({ -it.value }, { it.key })).take(3).joinToString(" · ") { if (it.value > 1) "${it.value}\u00A0×\u00A0${it.key}" else it.key }
            }
        }
    }
    override fun examples(group: Group, step: Int) = texts.getValue(group)[step]

    /** The strongest. Another one takes its place only when it is clearly stronger, or it would change all the time. */
    val nearest: List<Sight?> = if (!moves) List(steps) { null } else buildList {
        var last: Actor? = null
        for (step in 0 until steps) {
            val best = actors.filter { it.isThere(step) }.maxByOrNull { it.levelAt(step) }
            val stays = last?.takeIf { it.isThere(step) && it.levelAt(step) + 6 >= (best?.levelAt(step) ?: 0f) }
            last = stays ?: best
            add(last?.sight)
        }
    }
    val moments: List<KeyMoment> = keyMoments(whole)

    /** The most important first: each only where no other is close. */
    private fun keyMoments(whole: Around): List<KeyMoment> {
        val last = steps - 1
        val found = ArrayList<KeyMoment>()
        fun add(step: Int?, text: String, strong: Boolean = false) {
            if (step != null && step in 0..last && found.none { abs(it.step - step) < APART }) found += KeyMoment(step, text, strong)
        }
        add(0, "it begins, with ${present[0]} around you")
        add(last, "the end: ${whole.sights.size} addresses heard in all")
        add(tags.minOrNull(), "an AirTag away from its owner", strong = true)
        val busiest = present.indices.maxBy { present[it] }
        add(busiest, "the most at once: ${present[busiest]} devices")
        if (moves) {
            // At first everybody is new: not a wave.
            (3..last).maxByOrNull { came[it] }?.takeIf { came[it] >= 10 }?.let { add(it, "the biggest wave: ${came[it]} new ones") }
            actors.filter { a -> (0..last).count(a::isThere) <= 12 }.map { it.sight }.filter { it.level >= -60 }.maxByOrNull { it.level }?.let { sight ->
                val step = sight.levels.indices.filter { sight.levels[it] != 0 }.maxByOrNull { sight.levels[it] }
                add(step, "very near for a moment: ${sight.title}")
            }
        }
        if (fine) {
            fun all(range: IntRange, test: (Float) -> Boolean) = range.all { i -> pace.getOrNull(i)?.let(test) == true }
            for (i in 2..last) {
                if (all(i - 2..i - 1) { it < STANDING } && all(i..i + 1) { it >= WALKING }) add(i, "you start walking")
                if (all(i - 2..i - 1) { it >= WALKING } && all(i..i + 2) { it < STANDING }) add(i, "you stand still")
            }
            // Without positions before, it was not known where the phone was.
            pace.indexOfFirst { it != null }.takeIf { it >= 3 }?.let { add(it, "GPS finds you: probably outdoors now") }
        }
        val quietest = present.indices.minBy { present[it] }
        if (present[quietest] * 2 < present[busiest]) add(quietest, "the quietest: ${present[quietest]} devices")
        return found.sortedBy { it.step }
    }

    /** Facts for the time between key moments; null where one says nothing. */
    private val facts: List<(Int) -> String?> = listOf(
        { step -> actors.count { it.isThere(step) && it.levelAt(step) >= -75 }.let { near -> "near you: only $near of ${present[step]}, the others are just heard".takeIf { present[step] >= 20 } } },
        { step -> connected[step].takeIf { it >= 10 }?.let { "$it devices use the Wi-Fi around you" } },
        { step -> actors.count { it.isThere(step) && it.sight.name != null }.takeIf { it >= 3 }?.let { "$it tell everybody their name" } },
        { step -> whole.route?.walkedAt(Route.middle(step))?.takeIf { it >= 50 }?.let { "$it m walked, ${heardUntil(step)} devices heard so far" } },
        { step -> actors.count { it.stayed(step) >= 18 }.takeIf { it > 0 && step >= 24 }?.let { "$it with you for 3 minutes or more" } },
        { step -> unprotected[step].takeIf { it > 0 }?.let { "$it Wi-Fi without a password" } },
        { step -> actors.filter { it.isThere(step) }.mapNotNull { it.sight.meaning.maker }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 5 }?.let { "the most frequent maker: ${it.key}, ${it.value} times" } },
        { step -> actors.count { it.isThere(step) && !it.sight.recognisable }.takeIf { it >= 10 }?.let { "$it hide who they are, with changing addresses" } },
    )
    private fun heardUntil(step: Int) = came.take(step + 1).sum() + present[0]

    /** What is said in each step: a key moment first, then facts, each long enough to be read. */
    private val captions: List<KeyMoment> = buildList {
        var turn = 0
        moments.forEachIndexed { i, moment ->
            val end = moments.getOrNull(i + 1)?.step ?: steps
            while (size < minOf(end, moment.step + APART)) add(moment)
            while (size < end) {
                val from = size
                // A rest too short for one more belongs to this one.
                val until = if (end - from < 2 * APART) end else from + APART
                val said = facts.indices.firstNotNullOfOrNull { k -> facts[(turn + k) % facts.size](from)?.let { (turn + k + 1) to it } }
                turn = said?.first ?: turn
                val caption = KeyMoment(from, said?.second ?: "${present[from]} devices around you")
                while (size < until) add(caption)
            }
        }
    }
    fun captionAt(step: Int) = captions[step]

    fun paceText(step: Int) = pace[step]?.let { if (it >= WALKING) "moving, %.1f km/h".format(java.util.Locale.ENGLISH, it * 3.6f) else "about still" }

    fun movedIn(step: Int) = (pace[step] ?: 0f) >= WALKING

    companion object {
        /** Where a stopped film stands: at the end of the step, when all that is in it was heard. */
        fun restAt(step: Int) = (step + 1) * STEP_MS - 1f
        fun stepAt(time: Float) = (time / STEP_MS).toInt()
    }
}
