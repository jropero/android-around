package uk.co.ekult.around

/** A device as heard: [level] is smoothed, or it would jump all the time. Times in ms since the phone started. */
class Heard(
    val address: String,
    val addressKind: AddressKind,
    val name: String?,
    val paired: Boolean,
    val connectable: Boolean,
    val level: Int,
    val first: Long,
    val last: Long,
    val times: Int,
    /** The latest of each shape. */
    val adverts: List<Advert>,
    /** The last levels, one per second, oldest first; null where it was not heard. */
    val history: List<Int?>,
    /** Only in a recording: in which of its minutes it was heard, one bit each. */
    val minutes: Int = 0,
    /** Only in a recording: the strongest in each step of it (see [STEP_MS]), 0 where it was not heard. */
    val levels: List<Int> = emptyList(),
    /** Two addresses of one device, see [Twins]: this is the one that stays. */
    val alsoChanging: Boolean = false,
)

/** A device with what it means, ready to show. */
class Sight(
    val id: String,
    val meaning: Meaning,
    val name: String?,
    val address: String?,
    val paired: Boolean,
    val connectable: Boolean,
    val level: Int,
    val first: Long,
    val last: Long,
    val times: Int,
    val adverts: List<Advert>?,
    val history: List<Int?>,
    /** Somebody could know it again another day. */
    val recognisable: Boolean,
    val addressKind: AddressKind,
    val minutes: Int = 0,
    val levels: List<Int> = emptyList(),
) {
    val title get() = name ?: meaning.title
    val nearness get() = nearness(level)
}

/** Walls and pockets count as much as metres, so no metres. */
fun nearness(level: Int) = when {
    level >= -55 -> "very near"
    level >= -70 -> "near"
    level >= -85 -> "further away"
    else -> "hardly heard"
}

fun sightOf(heard: Heard, decoder: Decoder, names: Names): Sight {
    val found = decoder.explain(heard.adverts).let {
        if (heard.alsoChanging) it.copy(facts = it.facts + Fact("It also sends from a second address that changes. Both are shown as one device.")) else it
    }
    // The card's maker is only a hint about the device: used when nothing better is known.
    val card = if (heard.addressKind == AddressKind.PUBLIC) names.card(heard.address) else null
    val meaning = if (found.maker == null && card != null) {
        found.copy(
            maker = card,
            kind = if (found.kind == Kind.SILENT) Kind.MAKER else found.kind,
            title = if (found.kind == Kind.SILENT) card else found.title,
            doubt = found.doubt ?: "The company made its radio, perhaps not the device.",
        )
    } else {
        found
    }
    val fixed = heard.addressKind == AddressKind.PUBLIC || heard.addressKind == AddressKind.STATIC
    return Sight(
        heard.address, meaning, heard.name, heard.address, heard.paired, heard.connectable, heard.level, heard.first, heard.last,
        heard.times, heard.adverts, heard.history, recognisable = heard.name != null || (fixed && !meaning.changesAnyway), heard.addressKind, heard.minutes, heard.levels,
    )
}

/** Numbers instead of names, always the same for the same thing, so that the screen can be shown to others. */
class Disguise {
    private val numbers = HashMap<String, Int>()
    @Synchronized private fun number(text: String) = numbers.getOrPut(text) { numbers.size + 1 }

    fun of(sight: Sight) = Sight(
        "id-${number(sight.id)}",
        sight.meaning.copy(facts = sight.meaning.facts.map { if (it.private) Fact("(A detail that is hidden now.)") else it }),
        sight.name?.let { "Device ${number(sight.id)}" }, null, sight.paired, sight.connectable, sight.level, sight.first, sight.last,
        sight.times, null, sight.history, sight.recognisable, sight.addressKind, sight.minutes, sight.levels,
    )

    /** The box may be called after its owner; its maker and model stay. */
    fun of(point: Point) = point.copy(
        ssid = if (point.hidden) "" else "Network ${number("n" + point.ssid)}",
        elements = point.elements.filter { it.first !in NAMING },
    )
}
