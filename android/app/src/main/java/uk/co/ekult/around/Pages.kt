package uk.co.ekult.around

/**
 * The pages, as text so that Android can keep the way to them. The way is a list: each page is about what the pages before it say,
 * so behind [SCAN] everything is about that scan. Those that end with a space are followed by what they are about.
 */
object Pages {
    const val HOME = "home"
    const val RADAR = "radar"
    const val WIFI = "wifi"
    /** The same page, with the most used first: from the report. */
    const val USE = "use"
    const val SETTINGS = "settings"
    /** Every sense that a raw log has, with what it told. */
    const val RECORDED = "what is recorded"
    const val ANTENNAS = "antennas until now"
    const val ANTENNA_NOW = "antennas now"
    /** The same senses as in [RECORDED], of this moment. */
    const val LIVE = "right now"
    const val SATELLITES = "satellites"
    /** With its system and number. */
    const val SATELLITE = "satellite "
    const val TALK = "Bluetooth now"
    const val RECORDS = "records"
    const val DEVICE = "device "
    const val ROUTER = "router "

    // Lists of devices
    const val AIRTAGS = "airtags"
    const val KNOWN = "known"
    const val ALONG = "along"
    const val ALWAYS = "always"
    /** With the name of a [Kind]. */
    const val KIND = "kind "
    /** With the name of a [Group]. */
    const val GROUP = "group "

    // Scans: with their start
    const val SCANS = "recordings"
    const val SCAN = "recorded "
    /** The same, but not a page itself: the way from the collection to something in a scan. */
    const val VIA = "via "
    /** Not a page: with the start of a scan and the step of it that the pages behind are about. */
    const val STEP = VIA + "step "
    const val WALK = "walk "
    const val HISTORY = "history"
    const val FILM = "time"
    /** Behind the film: all that was heard in the moment where it was stopped. */
    const val MOMENT = "moment"
    /** The film of several short scans: with all their starts. */
    const val LAST = "last "
    const val REPORT = "report"
    /** With the id of a type, as the next: what of it is in the scan. */
    const val FIND = "find "

    // The hunt: four pages with a bar of their own, and those behind them
    const val NEW = "hunt new"
    const val FINDINGS = "hunt findings"
    const val MAP = "hunt map"
    const val STATS = "hunt stats"
    const val SPECIES = "species "
    /** What the short scans found by themselves. */
    const val DIARY = "by itself"
    const val MEDALS = "medals"
    const val BUSY = "busiest"
    const val NAMES = "network names"
    const val OPEN_WIFI = "open Wi-Fi"
    /** With its name. */
    const val NETWORK = "network "
    const val WIFI_PAST = "networks until now"
    /** With its family: see [familyOf]. */
    const val NETWORK_PAST = "past of "
    const val ALL_TIME = "all time"
    const val WHAT = "what is around"
    const val MAKERS = "makers"
    const val WIFI_STATS = "Wi-Fi around"
    const val DAY = "through the day"

    /** What follows [start] in a page, or null if it is another page. */
    fun after(start: String, page: String): String? = if (page.startsWith(start)) page.removePrefix(start) else null

    /** The start of the scan that the pages behind this one are about. */
    fun scanOf(page: String): Long? = (after(SCAN, page) ?: after(VIA, page))?.toLongOrNull()

    /** The starts of the short scans of a film of the last minutes, or null. */
    fun lastOf(page: String): List<Long>? = after(LAST, page)?.split(',')?.mapNotNull { it.toLongOrNull() }?.ifEmpty { null }

    /** The scan and the step that [STEP] tells. */
    fun stepOf(page: String): Pair<Long, Int>? = after(STEP, page)?.split(' ')?.let { (it[0].toLongOrNull() ?: return null) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }

    fun isPage(page: String) = !page.startsWith(VIA)

    /** One page back, over what is not a page. */
    fun back(path: List<String>) = path.dropLast(1).dropLastWhile { !isPage(it) }

    /** The same pages about another scan. */
    fun about(path: List<String>, at: Long) = path.map { page -> if (scanOf(page) == null) page else (if (isPage(page)) SCAN else VIA) + at }

    /** What the way back to it is called. */
    fun titleOf(page: String): String = when {
        page.startsWith(KIND) -> Kind.valueOf(page.removePrefix(KIND)).label
        page.startsWith(GROUP) -> Group.valueOf(page.removePrefix(GROUP)).label
        page.startsWith(SCAN) -> "the scan"
        page.startsWith(SATELLITE) -> page.removePrefix(SATELLITE)
        page.startsWith(WALK) -> "the walk"
        page.startsWith(NETWORK) -> page.removePrefix(NETWORK)
        page.startsWith(NETWORK_PAST) -> page.removePrefix(NETWORK_PAST)
        page.startsWith(LAST) -> "last 10 minutes"
        page.startsWith(FIND) -> speciesOf(page.removePrefix(FIND))?.name.orEmpty()
        page.startsWith(SPECIES) -> speciesOf(page.removePrefix(SPECIES))?.name.orEmpty()
        else -> TITLES[page] ?: page
    }

    private val TITLES = mapOf(
        HOME to "now", WIFI to "networks", USE to "networks",
        AIRTAGS to "AirTags", KNOWN to "can be recognised", ALONG to "went along with you", ALWAYS to "all the time",
        FILM to "travel in time", MOMENT to "that moment",
        NEW to "new", FINDINGS to "findings", MAP to "map", STATS to "stats", BUSY to "busiest moments",
    )
}
