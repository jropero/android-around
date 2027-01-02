package uk.co.ekult.around

/** For the radar, where there is no room: as short as it can be without saying more than is known. The list and the pages have the full title. */
private val RADAR_NAMES = mapOf(
    "iPhone, iPad, Mac or watch" to "Apple",
    "Apple device" to "Apple",
    "Apple device in use" to "Apple",
    "Apple device sharing something" to "AirDrop",
    "Apple device listening to its owner" to "Siri",
    "Apple device looking for a screen" to "Apple",
    "Apple device looking for internet" to "Apple",
    "Apple device setting something up" to "Apple setup",
    "Apple device away from its owner" to "lost Apple",
    "AirPods away from its owner" to "lost AirPods",
    "Tag or other thing with Apple's Find My away from its owner" to "lost tag?",
    "Something in Apple's Find My" to "Find My",
    "Thing in Apple's Find My" to "Find My",
    "Thing in Apple's Find My, away from its owner" to "lost, Find My",
    "Thing in Google's Find Hub" to "Find Hub",
    "Thing in Google's Find Hub, away from its owner" to "lost, Find Hub",
    "Thing in a finder network" to "finder",
    "Thing in a finder network, away from its owner" to "lost finder",
    "Phone sharing its internet" to "hotspot",
    "Device for Apple Home" to "Apple Home",
    "TV, speaker or Mac with AirPlay" to "AirPlay",
    "Headphones by Apple or Beats" to "AirPods/Beats",
    "Headphones or other accessory for Android" to "Fast Pair",
    "Accessory waiting to be paired" to "to pair",
    "Windows computer" to "Windows",
    "Part of a Bluetooth Mesh" to "Mesh",
    "Home device waiting to be set up (Matter)" to "Matter",
    "Sensor for temperature or air" to "air sensor",
    "Keyboard, mouse or remote" to "keys or mouse",
    "Keyboard, mouse or controller" to "keys or mouse",
    "Heating or air conditioning" to "heating or AC",
    "Motor for doors or blinds" to "motor",
    "Household appliance" to "appliance",
    "Audio or video equipment" to "audio/video",
)

private const val LONGEST = 14
private val TECHNICAL = Regex("^(\\[TV] ?|LE[_-])|([_ -]LE| ?\\[LE])$")
private val LEGAL = Regex(",? (Inc|Ltd|LLC|GmbH|AG|SA|S\\.A|B\\.V|BV|AB|Co|Corp|Corporation|Limited|Company|Electronics|Technology|Technologies|International)\\b.*$", RegexOption.IGNORE_CASE)

fun radarNameOf(sight: Sight, type: Species? = null): String {
    if (sight.meaning.airTag) return "AirTag"
    // What it is says more than how it calls itself; the brand is enough if it is not rare.
    if (type != null) return cut(if (type.grade >= Grade.RARE) type.name else labelOf(type).brand ?: type.name, 20)
    val title = sight.meaning.title
    return cut(
        sight.name?.trim()?.let { name -> name.replace(TECHNICAL, "").ifBlank { name } }
            ?: RADAR_NAMES[title] ?: title.replace(LEGAL, "").substringBefore(" (").ifBlank { title },
        LONGEST,
    )
}

internal fun cut(text: String, longest: Int = LONGEST) = if (text.length <= longest) text else text.take(longest - 1).trimEnd(' ', '.', ',', '-', '_', '(') + "…"
