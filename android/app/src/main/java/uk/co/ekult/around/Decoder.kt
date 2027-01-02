package uk.co.ekult.around

/** What kind of thing it is. In the order of the first page. */
enum class Kind(val label: String, val about: String) {
    LOST("finders away from their owner", "Tags, or things with a finder inside, that have not been near their owner for a while. Usually forgotten or parked. Only if the same one goes along with you is it a reason to look closer."),
    DRONE("drones", "Drones must say who and where they are while they fly."),
    FINDABLE("finders near their owner", "Anything that its owner can look for on a map: tags, but also phones, computers and headphones. Their owner, or the owner's phone, is close."),
    APPLE("Apple devices", "iPhones, iPads, Macs and watches talk to each other all the time. They do not say which of them they are, or whose."),
    PHONE("phones", "Phones that say so."),
    COMPUTER("computers and printers", "Computers look for others to share with; printers offer themselves."),
    SCREEN("TVs, speakers and players", "They wait for somebody to play something on them."),
    AUDIO("headphones and hearing aids", "They call their phone, or wait for one."),
    WEARABLE("watches, health and sport", "They send to a phone what they measure."),
    HOME("home and lights", "Lamps, sensors and household devices."),
    BEACON("beacons", "Small senders that only repeat a number. An app that knows the number then knows exactly where its user is, for example in front of which shelf."),
    INPUT("keyboards, mice and remotes", "They wait for their computer or TV."),
    MACHINE("machines and tools", "Vehicles, meters and devices of buildings."),
    MAKER("only the maker is known", "The number of the company is public, but not what the rest means."),
    SILENT("nothing known", "Heard, but it says nothing that can be understood."),
}

/** Something it says. [private]: could tell which device or place this is, so it is left out when names are hidden. */
data class Fact(val text: String, val private: Boolean = false)

/** What is known about a device from its adverts alone. */
data class Meaning(
    val kind: Kind,
    val title: String,
    val facts: List<Fact> = emptyList(),
    /** What it does not prove. */
    val doubt: String? = null,
    val maker: String? = null,
    /** Finders change even the addresses that look fixed. */
    val changesAnyway: Boolean = false,
    val airTag: Boolean = false,
    /** Often only one more address of a device that is heard under another one too. */
    val second: Boolean = false,
)

const val APPLE = 0x004C
private const val MICROSOFT = 0x0006
private const val SONOS = 0x05A7
/** A service that only Logitech may use. Its devices fill in the number of IBM as their company. */
const val LOGITECH = 0xFE61
/** Where the number of a company should be, but often it is only the default value. */
private val NOBODY = setOf(0x0000, 0xFFFF)
/** They belong to Apple on paper, but are formats for everybody: finders, and the warnings of the pandemic. */
private val SHARED_SERVICES = setOf(0xFCB2, 0xFD6F)

const val CHANGING_BEACON = "Beacon with a changing number"
private const val NO_OWNER = "It does not say whose it is, nor why it is here."
private const val OWN_FORMAT = "Apple does not publish this format: researchers worked it out, and Apple may change it."

/**
 * Turns adverts into something a person understands. Only what is known for certain:
 * no label is better than a wrong one. Pure Kotlin.
 */
class Decoder(private val names: Names) {
    /** All that one device sent lately; the most telling part wins. */
    fun explain(adverts: List<Advert>): Meaning {
        val found = adverts.flatMap(::meaningsOf)
        val maker = found.firstNotNullOfOrNull { it.maker }
            ?: names.service(LOGITECH)?.takeIf { adverts.any { LOGITECH in it.services } }
            ?: adverts.firstNotNullOfOrNull(::makerOf)
        val best = found.minByOrNull { RANK.indexOf(it.kind) }
            ?: return if (maker != null) {
                Meaning(Kind.MAKER, maker, doubt = "The company may only have made a part of it, or its software.", maker = maker)
            } else {
                Meaning(Kind.SILENT, "Unknown device")
            }
        return best.copy(
            facts = found.sortedBy { it !== best }.flatMap { it.facts }.distinct(),
            maker = maker,
            changesAnyway = found.any { it.changesAnyway },
            airTag = found.any { it.airTag },
            second = found.all { it.second },
        )
    }

    /** Apple's number alone does not count: others use its formats (see [apple]), which say themselves when it is Apple. */
    private fun makerOf(advert: Advert) =
        advert.makers.firstNotNullOfOrNull { (id, _) -> id.takeIf { it !in NOBODY && it != APPLE }?.let(names::company) }
            ?: advert.services.firstNotNullOfOrNull { id -> id.takeIf { it !in SHARED_SERVICES }?.let(names::service) }

    private fun meaningsOf(advert: Advert): List<Meaning> = buildList {
        for ((id, data) in advert.makers) when (id) {
            APPLE -> addAll(apple(data))
            MICROSOFT -> microsoft(data)?.let(::add)
            SONOS -> add(Meaning(Kind.SCREEN, "Sonos speaker", maker = "Sonos"))
        }
        finder(advert)?.let(::add)
        // Its own block says more than the general ones.
        service(advert)?.let(::add)
        if (advert.blocks.any { it.type in 0x29..0x2B }) {
            add(Meaning(Kind.HOME, "Part of a Bluetooth Mesh", listOf(Fact("It passes messages on for others: lamps, switches and sensors that work together. What they say is encrypted.")), "It can be any of them, also in an office or a shop."))
        }
        advert.looks?.let(LOOKS::get)?.let { (kind, title) -> add(Meaning(kind, title, listOf(Fact("It says itself what it is: ${title.lowercase()}.")))) }
        if (advert.name?.startsWith("[TV]") == true) add(Meaning(Kind.SCREEN, "TV"))
    }

    private fun apple(data: ByteArray): List<Meaning> = buildList {
        if (data.at(0) == IN_BACKGROUND) {
            add(apple("Apple device", "An app in the background offers something over Bluetooth."))
            return@buildList
        }
        appleParts(data).forEach { applePart(it.type, it.data, it.whole)?.let(::add) }
        if (isEmpty()) add(Meaning(Kind.APPLE, "Apple device", doubt = OWN_FORMAT, maker = "Apple"))
    }

    /** [maker]: null for what others make too. */
    private fun apple(title: String, fact: String, kind: Kind = Kind.APPLE, maker: String? = "Apple") =
        Meaning(kind, title, listOf(Fact(fact)), "$NO_OWNER $OWN_FORMAT", maker)

    private fun applePart(type: Int, part: ByteArray, whole: Boolean): Meaning? = when (type) {
        0x02 -> if (part.size == 21) {
            Meaning(
                Kind.BEACON, "Beacon",
                listOf(
                    Fact("It repeats the number ${part.copyOf(16).hex()}, group ${part.big(16)}, place ${part.big(18)}.", private = true),
                    Fact("In Apple's format (iBeacon), which anybody can use."),
                ),
                "The number means nothing without the app it was made for. It only sends: it does not notice you, but such an app on your phone would.",
            )
        } else {
            null
        }
        0x03 -> apple("Printer", "It offers to print from Apple devices (AirPrint).", Kind.COMPUTER, maker = null)
        0x05 -> apple("Apple device sharing something", "Somebody has the share menu open (AirDrop).")
        0x06 -> apple("Device for Apple Home", "Part of a home controlled with Apple's app (HomeKit).", Kind.HOME, maker = null)
        0x07 -> headphones(part)
        0x08 -> apple("Apple device listening to its owner", "Somebody just called Siri.")
        AIRPLAY -> {
            val ip = insideAddressOf(part)
            Meaning(
                Kind.SCREEN, "TV, speaker or Mac with AirPlay",
                listOfNotNull(
                    Fact("It offers to play video or sound from Apple devices."),
                    ip?.let { Fact("It tells everybody its address inside its own network: $it.", private = true) },
                ),
                "TVs and speakers of other makers do this too. $OWN_FORMAT", "Apple",
            )
        }
        0x0A -> apple("Apple device looking for a screen", "It looks for something to play on (AirPlay).")
        0x0B -> apple("Apple Watch", "A watch that lost sight of its phone.", Kind.WEARABLE)
        0x0C -> apple("Apple device in use", "It offers to continue on another device what its owner is doing (Handoff). What that is, is encrypted.")
        0x0D -> apple("Apple device looking for internet", "Its owner has the Wi-Fi settings open.")
        0x0E -> apple("Phone sharing its internet", "It offers its mobile connection to its owner's other devices.")
        0x0F -> apple("Apple device setting something up", "It asks the devices next to it for something, such as a password or a setup.")
        0x10 -> apple("iPhone, iPad, Mac or watch", "It tells its owner's other devices that it is near.").let { near ->
            // Once "screen on", "driving"…: on 2026-12-31 all 16 values were about as frequent, so it seems scrambled now.
            val code = part.at(0)?.and(0x0F) ?: return near
            near.copy(facts = near.facts + Fact("Its activity code is $code. In older versions this told what its owner was doing; now it seems to be scrambled."))
        }
        0x12 -> findMy(part, whole)
        else -> null
    }

    private fun headphones(part: ByteArray): Meaning {
        val model = if (part.size >= 3) HEADPHONES[part.big(1)] else null
        return Meaning(
            Kind.AUDIO, model ?: "Headphones by Apple or Beats",
            listOf(Fact("Taken out of their case, or the case is open.")), "$NO_OWNER $OWN_FORMAT", "Apple",
        )
    }

    /** Short: heard its owner within the last minutes. Long: with a key, so that any iPhone around reports where it is. */
    private fun findMy(part: ByteArray, whole: Boolean): Meaning? {
        val state = part.at(0) ?: return null
        // Things of other makers that Apple lets in.
        val maker = if (state shr 4 and 3 == 2) null else "Apple"
        if (part.size < 25) {
            if (!whole) return null
            // The mark is the same as in the long form, where it is certain; here nobody has confirmed it.
            if (state shr 4 and 3 == 1) {
                return Meaning(
                    Kind.FINDABLE, "Probably an AirTag, its owner near",
                    listOf(Fact("Its owner's phone was near within the last minutes, so it asks nobody for help.")),
                    "Near its owner a tag hardly says anything, so this is less certain than for one that is away from its owner. $NO_OWNER $OWN_FORMAT",
                    "Apple", changesAnyway = true, airTag = true,
                )
            }
            return Meaning(
                Kind.FINDABLE, "Something in Apple's Find My",
                listOf(Fact("Its owner's phone or computer was near within the last minutes, so it asks nobody for help.")),
                "It can be a tag, but just as well a phone, a Mac or headphones. $NO_OWNER $OWN_FORMAT", maker, changesAnyway = true,
                second = state shr 4 and 3 == 0,
            )
        }
        val what = when (state shr 4 and 3) {
            1 -> "AirTag"
            2 -> "Tag or other thing with Apple's Find My"
            3 -> "AirPods"
            else -> "Apple device"
        }
        val battery = listOf(null, "Its battery is half full.", "Its battery is low.", "Its battery is almost empty.")[state shr 6 and 3]
        return Meaning(
            Kind.LOST, "$what away from its owner",
            listOfNotNull(
                Fact("Every iPhone that passes tells its owner where it is. The owner sees it on a map, Apple cannot."),
                battery?.let(::Fact),
            ),
            "Being near you now proves nothing: most are forgotten, parked or in luggage. $OWN_FORMAT", maker, changesAnyway = true, airTag = what == "AirTag",
        )
    }

    private fun microsoft(data: ByteArray): Meaning? {
        if (data.at(0) == 0x03) return Meaning(Kind.INPUT, "Accessory waiting to be paired", listOf(Fact("It offers itself to Windows computers (Swift Pair).")), maker = null)
        if (data.at(0) != 0x01) return null
        val (kind, title) = when (data.at(1)?.and(0x3F)) {
            1 -> Kind.SCREEN to "Xbox"
            9 -> Kind.COMPUTER to "Windows computer"
            14 -> Kind.SCREEN to "Surface Hub"
            15 -> Kind.COMPUTER to "Windows laptop"
            16 -> Kind.COMPUTER to "Windows tablet"
            else -> return null
        }
        return Meaning(kind, title, listOf(Fact("It looks for other devices to share with (Windows, nearby sharing).")), NO_OWNER, "Microsoft")
    }

    /** Tags of others than Apple, and the format that all of them agreed on. */
    private fun finder(advert: Advert): Meaning? {
        advert.dataOf(0xFCB2)?.let { data ->
            val net = when (data.at(0)) {
                1 -> "Apple's Find My"
                2 -> "Google's Find Hub"
                else -> "a finder network"
            }
            val near = (data.at(1) ?: return@let) and 1 == 1
            return finder("Thing in $net", near, "In the format that Apple and Google agreed on against secret tracking.")
        }
        advert.dataOf(0xFEAA)?.let { data ->
            when (data.at(0)) {
                0x40 -> return finder("Thing in Google's Find Hub", true, "Android phones around tell its owner where it is.")
                0x41 -> return finder("Thing in Google's Find Hub", false, "Android phones around tell its owner where it is.")
                else -> Unit
            }
        }
        val data = advert.dataOf(0xFD5A)
        if (data != null) return finder("Samsung tag", null, "Samsung phones around tell its owner where it is.")
        if (listOf(0xFEED, 0xFEEC, 0xFD84).any { it in advert.services }) return finder("Tile tag", null, "Phones with the Tile app tell its owner where it is.")
        if (0xFE33 in advert.services) return finder("Chipolo tag", null, "Phones with its app tell its owner where it is.")
        if (0xFA25 in advert.services) return finder("Pebblebee tag", null, "Phones with its app tell its owner where it is.")
        return null
    }

    /** [near]: null if it does not say, or not in a way known for certain. */
    private fun finder(what: String, near: Boolean?, fact: String) = Meaning(
        if (near == false) Kind.LOST else Kind.FINDABLE,
        if (near == false) "$what, away from its owner" else what,
        listOfNotNull(Fact(fact), Fact("Whether its owner is near is not known.").takeIf { near == null }),
        "Being near you now proves nothing: most are on keys, in bags or forgotten.", changesAnyway = true,
    )

    private fun service(advert: Advert): Meaning? {
        advert.dataOf(0xFFFA)?.let {
            if (it.at(0) == 0x0D) {
                return Meaning(Kind.DRONE, "Drone", listOf(Fact("It says its number, its position and often that of its pilot (Remote ID).")), "Around does not read the position yet.")
            }
        }
        advert.dataOf(0xFEAA)?.let {
            if (it.at(0) == 0x30) {
                return Meaning(
                    Kind.BEACON, CHANGING_BEACON,
                    listOf(Fact("In Google's format (Eddystone). Its number changes, and only its owner can tell which one it is.")),
                    "Its address can change with each message, so a few of them may look like hundreds. It only sends: it does not notice you.", changesAnyway = true,
                )
            }
            if (it.at(0) in setOf(0x00, 0x10, 0x20)) {
                return Meaning(Kind.BEACON, "Beacon", listOf(Fact("In Google's format (Eddystone), which anybody can use.")), "It only sends: it does not notice you, but an app made for it would.")
            }
        }
        advert.dataOf(0xFE2C)?.let {
            return Meaning(
                Kind.AUDIO, "Headphones or other accessory for Android",
                listOf(Fact(if (it.size == 3) "Waiting to be paired: phones next to it offer to connect (Fast Pair)." else "Known to somebody's Google account (Fast Pair).")),
                "Mostly headphones, but watches and others use it too.",
            )
        }
        return SERVICES.entries.firstOrNull { it.key in advert.services }?.value?.let { (kind, title) -> Meaning(kind, title) }
    }

    private companion object {
        /** Which part says most when a device sends several. */
        val RANK = listOf(
            Kind.LOST, Kind.DRONE, Kind.AUDIO, Kind.WEARABLE, Kind.INPUT, Kind.SCREEN, Kind.COMPUTER, Kind.HOME, Kind.MACHINE,
            Kind.PHONE, Kind.FINDABLE, Kind.BEACON, Kind.APPLE, Kind.MAKER, Kind.SILENT,
        )

        val HEADPHONES = mapOf(
            0x0220 to "AirPods", 0x0F20 to "AirPods (2nd generation)", 0x1320 to "AirPods (3rd generation)",
            0x0E20 to "AirPods Pro", 0x1420 to "AirPods Pro (2nd generation)", 0x2420 to "AirPods Pro (2nd generation)",
            0x0A20 to "AirPods Max",
        )

        /** Only services that make clear what the device is. */
        val SERVICES = mapOf(
            0x1812 to (Kind.INPUT to "Keyboard, mouse or remote"),
            0x180D to (Kind.WEARABLE to "Heart rate sensor"),
            0x1810 to (Kind.WEARABLE to "Blood pressure monitor"),
            0x1808 to (Kind.WEARABLE to "Glucose meter"),
            0x181F to (Kind.WEARABLE to "Glucose meter"),
            0x1814 to (Kind.WEARABLE to "Running sensor"),
            0x1816 to (Kind.WEARABLE to "Bicycle sensor"),
            0x1818 to (Kind.WEARABLE to "Bicycle power meter"),
            0x1826 to (Kind.WEARABLE to "Fitness machine"),
            0x181D to (Kind.WEARABLE to "Scale"),
            0x181A to (Kind.HOME to "Sensor for temperature or air"),
            0x1854 to (Kind.AUDIO to "Hearing aid"),
            0xFE0F to (Kind.HOME to "Hue lamp"),
            0xFE07 to (Kind.SCREEN to "Sonos speaker"),
            0xFFF6 to (Kind.HOME to "Home device waiting to be set up (Matter)"),
        )

        val LOOKS = mapOf(
            0x01 to (Kind.PHONE to "Phone"), 0x02 to (Kind.COMPUTER to "Computer"), 0x03 to (Kind.WEARABLE to "Watch"),
            0x04 to (Kind.HOME to "Clock"), 0x05 to (Kind.SCREEN to "Display"), 0x06 to (Kind.INPUT to "Remote control"),
            0x07 to (Kind.WEARABLE to "Glasses"), 0x08 to (Kind.FINDABLE to "Tag"), 0x09 to (Kind.FINDABLE to "Key ring"),
            0x0A to (Kind.SCREEN to "Media player"), 0x0B to (Kind.MACHINE to "Barcode scanner"), 0x0C to (Kind.WEARABLE to "Thermometer"),
            0x0D to (Kind.WEARABLE to "Heart rate sensor"), 0x0E to (Kind.WEARABLE to "Blood pressure monitor"),
            0x0F to (Kind.INPUT to "Keyboard, mouse or controller"), 0x10 to (Kind.WEARABLE to "Glucose meter"),
            0x11 to (Kind.WEARABLE to "Running sensor"), 0x12 to (Kind.WEARABLE to "Bicycle device"), 0x13 to (Kind.HOME to "Switch or control"),
            0x14 to (Kind.HOME to "Network device"), 0x15 to (Kind.HOME to "Sensor"), 0x16 to (Kind.HOME to "Lamp"), 0x17 to (Kind.HOME to "Fan"),
            0x18 to (Kind.HOME to "Heating or air conditioning"), 0x19 to (Kind.HOME to "Air conditioning"), 0x1A to (Kind.HOME to "Humidifier"),
            0x1B to (Kind.HOME to "Heating"), 0x1C to (Kind.HOME to "Lock or door"), 0x1D to (Kind.HOME to "Motor for doors or blinds"),
            0x1E to (Kind.HOME to "Power device"), 0x1F to (Kind.HOME to "Lamp"), 0x20 to (Kind.HOME to "Blind or curtain"),
            0x21 to (Kind.SCREEN to "Speaker"), 0x22 to (Kind.SCREEN to "Sound source"), 0x23 to (Kind.MACHINE to "Vehicle"),
            0x24 to (Kind.HOME to "Household appliance"), 0x25 to (Kind.AUDIO to "Headphones"), 0x26 to (Kind.MACHINE to "Aircraft"),
            0x27 to (Kind.SCREEN to "Audio or video equipment"), 0x28 to (Kind.SCREEN to "Screen"), 0x29 to (Kind.AUDIO to "Hearing aid"),
            0x2A to (Kind.SCREEN to "Games device"), 0x2B to (Kind.SCREEN to "Sign"), 0x31 to (Kind.WEARABLE to "Oximeter"),
            0x32 to (Kind.WEARABLE to "Scale"), 0x33 to (Kind.MACHINE to "Mobility aid"), 0x34 to (Kind.WEARABLE to "Glucose monitor"),
            0x35 to (Kind.WEARABLE to "Insulin pump"), 0x36 to (Kind.WEARABLE to "Medication device"), 0x37 to (Kind.WEARABLE to "Breath meter"),
            0x51 to (Kind.WEARABLE to "Sports device"), 0x52 to (Kind.MACHINE to "Measuring device"), 0x53 to (Kind.MACHINE to "Tool"),
            0x54 to (Kind.HOME to "Cooking device"),
        )
    }
}

/** How Apple's data begins when it has no parts but 128 yes-or-no answers. */
private const val IN_BACKGROUND = 0x01

/** [whole]: not cut off. */
private class ApplePart(val type: Int, val data: ByteArray, val whole: Boolean)

/** Parts of type, length and data, one after the other. */
private fun appleParts(data: ByteArray): List<ApplePart> = buildList {
    if (data.at(0) == IN_BACKGROUND) return@buildList
    var at = 0
    while (at + 1 < data.size) {
        val length = data.at(at + 1)!!
        val part = data.copyOfRange(at + 2, minOf(at + 2 + length, data.size))
        add(ApplePart(data.at(at)!!, part, whole = part.size == length))
        at += 2 + length
    }
}

private const val AIRPLAY = 0x09

private fun insideAddressOf(part: ByteArray): String? =
    part.takeIf { it.size >= 6 }?.let { p -> List(4) { p.at(2 + it)!! } }?.takeIf(::isAtHome)?.joinToString(".")

/** The address inside its own network that a device with AirPlay tells everybody. */
fun insideAddressOf(advert: Advert): String? = advert.makers.filter { it.first == APPLE }
    .firstNotNullOfOrNull { (_, data) -> appleParts(data).firstNotNullOfOrNull { if (it.type == AIRPLAY) insideAddressOf(it.data) else null } }

/** High byte first: Apple's own numbers. */
private fun ByteArray.big(at: Int) = (at(at)!! shl 8) or at(at + 1)!!

/** Addresses for use inside a home or company; any other here would mean that the format is not the one expected. */
private fun isAtHome(ip: List<Int>) = ip[0] == 10 || (ip[0] == 192 && ip[1] == 168) || (ip[0] == 172 && ip[1] in 16..31)
