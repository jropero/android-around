package uk.co.ekult.around

/** Something worth knowing of a scan. [page]: what a tap opens. */
data class Line(val text: String, val detail: String? = null, val page: String? = null)

/** "at least 2, at most 20": one device may have used several addresses, so the truth is in between. */
fun between(sights: List<Sight>): String {
    val most = sights.size
    val least = mostAtOnce(sights)?.second ?: return "at most $most"
    return if (least >= most) "$most" else "at least $least, at most $most"
}

/** The facts of a scan. What there is nothing to say about is left out. */
fun factsOf(around: Around): List<Line> = buildList {
    mostAtOnce(around.sights)?.let { (step, count) ->
        add(Line("Most at once: $count addresses", "in 10 seconds, ${minuteText(step)}. In the whole scan ${around.sights.size}, but one device may use several."))
    }
    around.route?.pace?.let { pace ->
        add(Line(wayText(pace), if (pace.still > 0) "and ${pace.still} min without moving" else null))
    }
    around.route?.let { route ->
        val along = around.sights.count { wentAlong(it, route) }
        if (along > 0) add(Line("$along went along with you", if (route.pace.rode > 0) "others on the same way too, as in a bus or train" else null, "along"))
    }
    val away = around.sights.filter { it.meaning.airTag && it.meaning.kind == Kind.LOST }
    if (away.isNotEmpty()) add(Line("AirTags away from their owner: ${between(away)}", page = "airtags"))
    val changing = around.sights.filter { it.meaning.title == CHANGING_BEACON }
    if (changing.size >= 20) add(Line("${changing.size} addresses are only beacons", "a few senders that change their address all the time", "kind ${Kind.BEACON.name}"))
    if (around.points.isNotEmpty()) {
        val boxes = routersOf(around.points)
        val open = boxes.count { it.guard == Guard.OPEN }
        val old = boxes.count { it.guard == Guard.OLD }
        add(Line("${boxes.size} Wi-Fi boxes", listOfNotNull(if (open > 0) "$open without a password" else "none without a password", "$old with broken protection".takeIf { old > 0 }).joinToString(), "wifi"))
        boxes.mapNotNull { it.use }.maxOrNull()?.takeIf { it > 60 }?.let { add(Line("The fullest channel was in use $it% of the time", "such a network feels slow", "use")) }
    }
    val dark = around.sights.count { it.meaning.kind == Kind.SILENT || it.meaning.kind == Kind.MAKER }
    if (dark > 0) add(Line("$dark say nothing that can be understood", "of some only the maker is known"))
}

private fun minuteText(step: Int) = "in minute ${(step * STEP_MS / 60_000) + 1}"

fun metresText(metres: Int) = if (metres < 1000) "$metres m" else "%.1f km".format(java.util.Locale.UK, metres / 1000.0)

fun wayText(pace: Pace) = when {
    pace.rode == 0 -> "You walked about ${metresText(pace.walked)}"
    pace.walked < 50 -> "You rode about ${metresText(pace.rode)}"
    else -> "You walked about ${metresText(pace.walked)} and rode ${metresText(pace.rode)}"
}
