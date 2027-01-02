package uk.co.ekult.around

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

@Composable
fun ScansScreen(kept: List<Kept>, walks: List<Walk>, onWalk: (Walk) -> Unit, onOpen: (Kept) -> Unit) = Page {
    Title("all scans")
    Small("They are kept until you remove the app, only on this phone.")
    if (kept.isEmpty()) Body("None yet.")
    // A walk is one line, at the place of its first scan.
    val parts = remember(walks) { walks.flatMapTo(HashSet()) { it.parts } }
    val rows = remember(kept, walks) {
        (walks.mapNotNull { walk -> walk.scans(kept).takeIf { it.isNotEmpty() }?.let { it.first().at to (walk to it) } } + kept.filter { it.at !in parts }.map { it.at to (null to listOf(it)) })
            .sortedByDescending { it.first }
    }
    rows.forEach { (_, row) ->
        val (walk, scans) = row
        if (walk != null) WalkRow(walk, scans) { onWalk(walk) }
        else scans.first().let { one -> OpenRow(one.whenText, listOf(Say("${one.devices} addresses in ${span(one.length)}"))) { onOpen(one) } }
    }
}

@Composable
fun ScanScreen(around: Around, recording: Kept?, ofWalk: Boolean, open: (String) -> Unit) = Page {
    val short = recording != null && recording.length < 60_000
    Title(if (ofWalk) "part of a walk" else if (short) "a short scan" else "10 minutes")
    if (recording == null) {
        Body("It is not there any more.")
        return@Page
    }
    Small("Heard on ${recording.whenText}, during ${span(recording.length)}. Phones change their address meanwhile, so one device may count twice.")
    if (around.at == 0L) {
        Body(around.problems.firstOrNull() ?: "Reading…")
        return@Page
    }
    if (!short) OpenRow("report", listOf(Say("the rarest things, and what happened"))) { open(Pages.REPORT) }
    if (!short) OpenRow("travel in time", listOf(Say("what was around at each moment", quiet = true))) { open(Pages.FILM) }
    around.route?.let { route ->
        Body(wayText(route.pace) + ".")
        val along = around.sights.count { wentAlong(it, route) }
        OpenRow("$along went along with you", listOf(Say("close to you at places more than $ALONG_METRES m apart", quiet = true)), strong = around.sights.any { it.meaning.kind == Kind.LOST && wentAlong(it, route) }) { open(Pages.ALONG) }
    }
    val always = around.sights.count { it.minutes.countOneBits() >= minutesIn(around.at) }
    if (minutesIn(around.at) > 1) {
        OpenRow("$always all the time", listOf(Say("if you were on the move, they moved with you", quiet = true))) { open(Pages.ALWAYS) }
    }
    Found(around, open)
}

/** What is there, in rows that open their list: the same for now and for a recording. */
@Composable
fun Found(around: Around, open: (String) -> Unit) {
    val kinds = remember(around) { around.sights.groupBy { it.meaning.kind }.toSortedMap() }
    AirTagRow(around) { open(Pages.AIRTAGS) }
    val known = around.sights.filter { it.recognisable }
    if (around.sights.isNotEmpty()) {
        OpenRow(
            "${known.size} of ${around.sights.size} can be recognised",
            listOf(Say("${known.count { it.name != null }} say their name"), Say("the others hide who they are", quiet = true)),
        ) { open(Pages.KNOWN) }
    }
    // Scans until 31 Dec 2026 do not say when each network was heard.
    if (!around.moment || around.wifiAt != null) {
        WifiRow(around) { open(Pages.WIFI) }
    }
    if (kinds.isNotEmpty()) Small("bluetooth, by kind")
    kinds.forEach { (kind, sights) ->
        val examples = sights.sortedByDescending { it.level }.map { it.title }.distinct()
        OpenRow(
            "${kind.label}: ${sights.size}",
            listOf(Say(examples.take(3).joinToString() + if (examples.size > 3) "…" else ""), Say("the nearest: ${sights.maxBy { it.level }.nearness}", quiet = true)),
            strong = kind == Kind.LOST || kind == Kind.DRONE,
        ) { open(Pages.KIND + kind.name) }
    }
}

/** Always there, also with none: the user asked for it. */
@Composable
private fun AirTagRow(around: Around, onClick: () -> Unit) {
    val tags = around.sights.filter { it.meaning.airTag }
    val away = tags.count { it.meaning.kind == Kind.LOST }
    val near = tags.size - away
    OpenRow(
        if (tags.isEmpty()) "no AirTags" else countOf(tags.size, "AirTag"),
        listOfNotNull(
            Say("$away away from ${if (away == 1) "its owner" else "their owners"}").takeIf { away > 0 },
            Say("$near probable, with the owner near", quiet = true).takeIf { near > 0 },
            Say(if (around.recorded) "none was heard" else "none heard now", quiet = true).takeIf { tags.isEmpty() },
        ),
        strong = away > 0, onClick,
    )
}

@Composable
private fun WifiRow(around: Around, onClick: () -> Unit) {
    val routers = remember(around.points) { routersOf(around.points) }
    val open = routers.count { it.guard == Guard.OPEN }
    val devices = routers.mapNotNull { it.devices }.takeIf { it.isNotEmpty() }?.sum()
    OpenRow(
        if (around.wifiAt == null) "networks" else "${routers.size} Wi-Fi boxes",
        if (around.wifiAt == null) {
            listOf(Say("listening…", quiet = true))
        } else {
            listOfNotNull(
                devices?.let { Say("$it devices connected to them") },
                Say(if (open == 0) "all protected" else "$open without a password"),
                Say("how busy each one is, and all it tells", quiet = true),
            )
        },
        onClick = onClick,
    )
}
