package uk.co.ekult.around

import java.util.Locale

// Bluetooth at this moment, made understandable: who calls, how often, and whether it is anything new.

/** As far back as the rhythm is drawn. */
const val TALK_MS = 15_000L
private const val RATE_MS = 5_000L

/** What a device of this kind wants, in our words: never what it sends literally. */
val Kind.call: String get() = when (this) {
    Kind.LOST -> "My owner is not here. Pass on where I am."
    Kind.DRONE -> "I am flying here."
    Kind.FINDABLE -> "I am here, in case my owner looks for me."
    Kind.APPLE -> "Other Apple devices: I am here."
    Kind.PHONE -> "I am a phone, and here."
    Kind.COMPUTER -> "You can share or print with me."
    Kind.SCREEN -> "You can play something on me."
    Kind.AUDIO -> "My phone, where are you?"
    Kind.WEARABLE -> "My phone, I have something for you."
    Kind.HOME -> "I am a thing of a home, and ready."
    Kind.BEACON -> "This spot has this number."
    Kind.INPUT -> "My computer, I am ready."
    Kind.MACHINE -> "I am a machine, and I am on."
    Kind.MAKER -> "Something that only my maker understands."
    Kind.SILENT -> "Something that nobody can read."
}

/** One device that calls. [times]: of its messages in the last [TALK_MS], oldest first. [total]: since the page was opened. [said]: how many different things it said. */
class Talker(val id: String, val times: List<Long>, val total: Int, val said: Int) {
    /** The usual time between two messages that arrive, in ms; null with too few. */
    val beat: Long? get() = times.zipWithNext { a, b -> b - a }.sorted().let { if (it.size < 3) null else it[it.size / 2] }
}

/** [perSecond]: in the last seconds. [repeated]: how many of all messages had been said before by the same device, in %. */
class Talk(val perSecond: Double, val talkers: List<Talker>, val total: Int, val repeated: Int)

/** Takes the b lines that [Scanner.live] gives: time, address, nothing, strength, and a number for what was said. Only on one thread. */
class Chatter : Lines {
    private class One { val times = ArrayDeque<Long>(); var total = 0; val said = HashSet<String>() }

    private val all = HashMap<String, One>()

    override fun line(vararg parts: Any?) {
        if (parts[0] != "b" || parts.size < 6) return
        val one = all.getOrPut(parts[2].toString()) { One() }
        one.times += (parts[1] as Number).toLong()
        one.total++
        one.said += parts[5].toString()
    }

    /** [idOf]: what the pages call an address; two addresses can be one device. Who called most is first. Null for one that is not known yet. */
    fun now(time: Long, idOf: (String) -> String?): Talk {
        all.values.forEach { one -> while (one.times.isNotEmpty() && one.times.first() < time - TALK_MS) one.times.removeFirst() }
        val total = all.values.sumOf { it.total }
        val recent = all.values.sumOf { one -> one.times.count { it >= time - RATE_MS } }
        val talkers = all.entries.filter { it.value.times.isNotEmpty() }.groupBy({ idOf(it.key) }, { it.value }).mapNotNull { (id, ones) ->
            id?.let { Talker(it, ones.flatMap { one -> one.times }.sorted(), ones.sumOf { one -> one.total }, ones.sumOf { one -> one.said.size }) }
        }.sortedWith(compareBy({ -it.total }, { it.id }))
        return Talk(recent * 1000.0 / RATE_MS, talkers, total, if (total == 0) 0 else (total - all.values.sumOf { it.said.size }) * 100 / total)
    }
}

/** "about 5 times a second", "about every 2 s" */
fun beatText(ms: Long): String = when {
    ms < 50 -> "many times a second"
    ms <= 700 -> "about ${(1000.0 / ms).let { if (it < 1.75) "%.1f".format(Locale.UK, it) else "%.0f".format(Locale.UK, it) }} times a second"
    ms <= 1_400 -> "about once a second"
    else -> "about every ${(ms + 500) / 1000} s"
}

/** One message of a recording: [what] is the number of what was said. */
class Said(val time: Long, val address: String, val what: String)

/** The messages between two times of a raw log, in order. */
fun saidIn(lines: Sequence<String>, from: Long, until: Long): List<Said> {
    val addresses = HashMap<String, String>()
    return lines.mapNotNull { line ->
        if (line.startsWith("A\t")) line.split('\t', limit = 4).let { if (it.size > 2) addresses[it[1]] = it[2] }
        if (!line.startsWith("b\t")) return@mapNotNull null
        val p = line.split('\t', limit = 5)
        val time = p[1].toLongOrNull()?.takeIf { it in from..until } ?: return@mapNotNull null
        Said(time, addresses[p.getOrNull(2)] ?: return@mapNotNull null, p.getOrNull(3) ?: return@mapNotNull null)
    }.sortedBy { it.time }.toList()
}
