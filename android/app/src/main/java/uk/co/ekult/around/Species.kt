package uk.co.ekult.around

/** How rare the thing itself is in the world: judged by hand, never counted from scans (the user's wish). */
enum class Grade(val label: String) { COMMON("common"), UNCOMMON("uncommon"), RARE("rare"), VERY_RARE("very rare"), LEGENDARY("legendary") }

enum class Family(val label: String) {
    EVERYDAY("everyday"), TAG("tags and finders"), HOME("home and garden"), SOUND("sound and games"), SPORT("sport and wearables"),
    ROAD("on the road"), WORK("buildings and industry"), NET("networks"),
}

/**
 * A type of thing to find: never one person's device, and nothing medical.
 * What tells it: [companies] and [services] are numbers, [cards] how the maker of its address begins, [says] how its name begins,
 * [known] what the decoder is certain of, [point] the same for an access point.
 */
class Species(
    val id: String, val name: String, val grade: Grade, val family: Family, val about: String,
    private val companies: Set<Int> = emptySet(), private val services: Set<Int> = emptySet(), private val cards: List<String> = emptyList(),
    private val says: Regex? = null, private val known: (Sight) -> Boolean = { false }, private val point: (Point) -> Boolean = { false },
) {
    /**
     * 0 nothing, 1 a hint, 2 or more certain enough. The number of a company is often wrong, so it needs a second sign.
     * A service number that was given to one company is hardly ever used by another.
     */
    fun signs(sight: Sight, card: String?): Int {
        if (known(sight)) return 2
        val adverts = sight.adverts.orEmpty()
        val firm = (if (services.isNotEmpty() && adverts.any { a -> a.services.any { it in services } }) 2 else 0) +
            (if (companies.isNotEmpty() && adverts.any { a -> a.makers.any { it.first in companies } }) 1 else 0) +
            (if (isCard(card)) 1 else 0)
        // A name alone says nothing: people choose some of them.
        return if (firm > 0 && says != null && sight.name?.let(says::containsMatchIn) == true) firm + 1 else firm
    }

    /** For a search. Many names mean other things too, so it says what it is about. */
    val search get() = name.removeSuffix(" away from its owner") + if (family == Family.NET || id in ONLY_WIFI) "" else " bluetooth"

    /**
     * The model in the name of a device, for a search: only if the name begins as those of the product do, and without what looks like
     * the number of this one device. Null if nothing more than the type itself is left.
     */
    fun modelIn(said: String?): String? {
        if (said == null || id in ONLY_NUMBERS || says?.containsMatchIn(said) != true && !said.startsWith(name.substringBefore(' '), ignoreCase = true)) return null
        val words = said.split(' ', '_', '-').filter { it.isNotEmpty() && !isSerial(it) }
        return words.joinToString(" ").takeIf { words.size > 1 || words.any { word -> word.any(Char::isDigit) } }
    }

    fun signs(one: Point, card: String?) = if (point(one)) 2 else if (isCard(card)) 1 else 0

    private fun isCard(card: String?) = card != null && cards.any { card.startsWith(it, ignoreCase = true) }
}

/** Their names have the number of the one device, and no model. */
private val ONLY_NUMBERS = setOf("nokiabox", "nespresso", "lime", "smartcar", "trackunit", "sumup", "sunmi", "hager", "carel", "talento")
private val ONLY_WIFI = setOf("traffic", "carwifi")

/** Five digits or more, or a longer mix of digits and A to F. */
private fun isSerial(word: String) = word.count(Char::isDigit) >= 5 || Regex("(?=.*\\d)[0-9A-Fa-f:]{4,}").matches(word) && !Regex("\\d{1,4}").matches(word)

/** Changes with the list below, and with what is counted in a [Tally], so that the scans still there are read again. */
const val RULES = 3

private fun begins(vararg words: String) = Regex("^(${words.joinToString("|")})", RegexOption.IGNORE_CASE)
/** It gives the number of this [company], and its name begins so: for numbers that stand for other things too, which are no hint alone. */
private fun named(sight: Sight, company: Int, start: String) = sight.name?.let { Regex("^($start)").containsMatchIn(it) } == true &&
    sight.adverts.orEmpty().any { a -> a.makers.any { it.first == company } }

private fun titled(start: String): (Sight) -> Boolean = { it.meaning.title.startsWith(start) }

val SPECIES: List<Species> = listOf(
    Species("apple", "Apple device", Grade.COMMON, Family.EVERYDAY, "An iPhone, iPad, Mac or watch. They do not say which.", known = { it.meaning.kind == Kind.APPLE }),
    Species("windows", "Windows computer", Grade.COMMON, Family.EVERYDAY, "It looks for others to share with.", known = titled("Windows")),
    Species("samsung", "Samsung device", Grade.COMMON, Family.EVERYDAY, "Mostly TVs; phones hide their address.", setOf(0x0075), cards = listOf("Samsung"), says = begins("\\[TV]", "Samsung", "Galaxy")),
    Species("xiaomi", "Xiaomi device", Grade.COMMON, Family.EVERYDAY, "From scooters to lamps: the number is used by all of them.", setOf(0x038F), setOf(0xFE95, 0xFDAA, 0xFDAB, 0xFCC0)),
    Species("airplay", "TV or speaker with AirPlay", Grade.COMMON, Family.EVERYDAY, "It waits for somebody to play something on it.", known = titled("TV, speaker or Mac")),
    Species("logitech", "Logitech accessory", Grade.COMMON, Family.EVERYDAY, "Keyboards, mice and equipment of meeting rooms.", setOf(0x01DA), setOf(LOGITECH), listOf("Logitech")),
    Species("hp", "HP printer or computer", Grade.COMMON, Family.EVERYDAY, "Mostly printers that offer themselves.", setOf(0x0065), setOf(0xFE78, 0xFDF7), listOf("HP")),
    Species("surfacehub", "Surface Hub", Grade.VERY_RARE, Family.EVERYDAY, "Microsoft's giant touch screen for meeting rooms.", known = titled("Surface Hub")),
    Species("epson", "Epson printer", Grade.COMMON, Family.EVERYDAY, "Its name is the model: many wait in living rooms and offices.", setOf(0x0040), cards = listOf("Seiko Epson"), says = begins("ET-", "WF-", "XP-", "Epson")),
    Species("canon", "Canon camera or printer", Grade.UNCOMMON, Family.EVERYDAY, "Cameras wait for a phone that takes over their pictures.", setOf(0x01A9), cards = listOf("CANON"), says = begins("EOS", "TS\\d", "G\\d", "Canon", "PowerShot")),
    Species("photocamera", "Camera for photographers", Grade.RARE, Family.EVERYDAY, "By Nikon, Fujifilm, Ricoh or Sony, with its model in the name.", known = { named(it, 0x0399, "[DZ]\\d") || named(it, 0x04D8, ".*X(100|-)") || named(it, 0x065F, "GR") || named(it, 0x012D, "ILCE|ZV-|DSC") }),
    Species("galaxywear", "Samsung watch or earbuds", Grade.COMMON, Family.EVERYDAY, "The name says which model it is.", services = setOf(0xFD69), says = begins("Galaxy")),
    Species("nokiabox", "Nokia internet box", Grade.UNCOMMON, Family.EVERYDAY, "Nokia again, but no phone: a box that brings the internet into a home.", cards = listOf("Nokia Solutions"), says = begins("Nokia")),

    Species("findhub", "Tag in Google's Find Hub", Grade.UNCOMMON, Family.TAG, "Android phones around tell its owner where it is.", known = { "Google's Find Hub" in it.meaning.title }),
    Species("airtag", "AirTag away from its owner", Grade.UNCOMMON, Family.TAG, "Near its owner it does not say for certain that it is one, so only these count.", known = { it.meaning.airTag && it.meaning.kind == Kind.LOST }),
    Species("smarttag", "Samsung tag", Grade.UNCOMMON, Family.TAG, "Samsung phones around tell its owner where it is.", services = setOf(0xFD5A)),
    Species("tile", "Tile tag", Grade.UNCOMMON, Family.TAG, "The first well known finder, from before the AirTag.", setOf(0x067C), setOf(0xFEED, 0xFEEC, 0xFD84)),
    Species("chipolo", "Chipolo tag", Grade.RARE, Family.TAG, "A finder from Slovenia.", setOf(0x08C3), setOf(0xFE33, 0xFE65)),
    Species("pebblebee", "Pebblebee tag", Grade.RARE, Family.TAG, "A finder that can be charged.", services = setOf(0xFA25)),

    Species("hue", "Philips Hue lamp", Grade.UNCOMMON, Family.HOME, "A lamp that also speaks Bluetooth.", setOf(0x060F), setOf(0xFE0F)),
    Species("tuya", "Tuya smart home device", Grade.COMMON, Family.HOME, "One technology behind hundreds of cheap brands.", setOf(0x07D0), setOf(0xFD50), listOf("Tuya")),
    Species("shelly", "Shelly switch or sensor", Grade.UNCOMMON, Family.HOME, "Small switches that hide behind the ones in the wall.", setOf(0x0BA9), says = begins("Shelly", "SB[A-Z]{2}-")),
    Species("nanoleaf", "Nanoleaf lights", Grade.UNCOMMON, Family.HOME, "Light panels in shapes for the wall.", setOf(0x080B), says = begins("Nanoleaf")),
    Species("casambi", "Casambi lighting", Grade.RARE, Family.HOME, "Lamps of shops, offices and museums that form their own network.", setOf(0x03C3), setOf(0xFE4D), says = begins("Casambi")),
    Species("irobot", "iRobot vacuum", Grade.UNCOMMON, Family.HOME, "A robot that cleans the floor.", setOf(0x0600), cards = listOf("iRobot"), says = begins("iRobot", "Roomba", "Braava")),
    Species("shark", "SharkNinja appliance", Grade.UNCOMMON, Family.HOME, "Vacuums, robots and kitchen machines.", setOf(0x0C4F), setOf(0xFCBB), listOf("SharkNinja")),
    Species("dyson", "Dyson appliance", Grade.UNCOMMON, Family.HOME, "Vacuums, fans and hair dryers that talk to an app.", setOf(0x0A12), cards = listOf("Dyson"), says = begins("Dyson")),
    Species("miele", "Miele appliance", Grade.UNCOMMON, Family.HOME, "A kitchen or laundry machine.", setOf(0x0BC1), cards = listOf("Miele"), says = begins("Miele")),
    Species("vzug", "V-ZUG appliance", Grade.RARE, Family.HOME, "Swiss ovens and washing machines, hardly known elsewhere.", setOf(0x05CE), cards = listOf("V-ZUG"), says = begins("V-ZUG", "VZUG")),
    Species("jura", "JURA coffee machine", Grade.RARE, Family.HOME, "It can be told from the sofa to make a coffee.", setOf(0x0C25), says = begins("JURA", "TT\\d{3}")),
    Species("weber", "Weber grill", Grade.RARE, Family.HOME, "It tells the phone when the meat is ready.", setOf(0x0DF2), says = begins("Weber", "iGrill")),
    Species("nuki", "Nuki smart lock", Grade.RARE, Family.HOME, "It opens the door of a home with a phone.", cards = listOf("Nuki"), says = begins("Nuki")),
    Species("tedee", "Tedee smart lock", Grade.RARE, Family.HOME, "A small lock that turns the key from inside.", setOf(0x0725), says = begins("Tedee", "Lock-")),
    Species("mower", "Husqvarna garden machine", Grade.RARE, Family.HOME, "Mostly robots that mow the lawn.", setOf(0x0426), cards = listOf("Husqvarna"), says = begins("Husqvarna", "Automower")),
    Species("ruuvi", "Ruuvi weather sensor", Grade.VERY_RARE, Family.HOME, "An open sensor from Finland, made for people who like to measure.", setOf(0x0499), cards = listOf("Ruuvi"), says = begins("Ruuvi")),
    Species("govee", "Govee light or sensor", Grade.UNCOMMON, Family.HOME, "Colourful light strips, and thermometers that tell everybody the temperature.", cards = listOf("Shenzhen Intellirocks"), says = begins("Govee", "GVH", "GBK", "ihoment")),
    Species("switchbot", "SwitchBot", Grade.UNCOMMON, Family.HOME, "Small robots that press switches, draw curtains and open locks.", setOf(0x0969), setOf(0xFD3D), listOf("Woan")),
    Species("nespresso", "Nespresso machine", Grade.UNCOMMON, Family.HOME, "It counts its capsules and orders new ones.", setOf(0x037F), says = begins("n\\d_", "Nespresso", "Vertuo", "Venus")),
    Species("somfy", "Somfy", Grade.RARE, Family.HOME, "Motors for blinds and awnings, and cameras.", setOf(0x05C8), cards = listOf("Somfy"), says = begins("Somfy")),
    Species("velux", "VELUX window", Grade.RARE, Family.HOME, "A window in the roof that closes when it rains.", setOf(0x06E7), cards = listOf("VELUX"), says = begins("VELUX")),
    Species("geberit", "Geberit bathroom", Grade.RARE, Family.HOME, "A toilet with a shower, or a tap that needs no hand.", setOf(0x0602), setOf(0xFD48), listOf("Geberit"), begins("Geberit")),
    Species("nest", "Google Nest", Grade.UNCOMMON, Family.HOME, "Smoke alarms, thermostats and speakers.", services = setOf(0xFEAF, 0xFEB0), says = begins("Nest")),
    Species("echo", "Amazon Echo", Grade.UNCOMMON, Family.HOME, "A speaker that waits for its name.", setOf(0x0171), setOf(0xFE00), says = begins("Echo")),
    Species("dlinkcam", "D-Link camera", Grade.RARE, Family.HOME, "A camera that watches a room or a garden.", cards = listOf("D-Link"), says = begins("DCS-")),

    Species("airpods", "AirPods or Beats", Grade.COMMON, Family.SOUND, "Out of their case, or the case is open.", known = { it.meaning.kind == Kind.AUDIO && it.meaning.maker == "Apple" }),
    Species("fastpair", "Headphones for Android", Grade.COMMON, Family.SOUND, "They offer to connect to phones next to them (Fast Pair).", services = setOf(0xFE2C)),
    Species("sonos", "Sonos speaker", Grade.UNCOMMON, Family.SOUND, "Speakers that play in every room.", setOf(0x05A7), setOf(0xFE07), listOf("Sonos")),
    Species("bose", "Bose", Grade.UNCOMMON, Family.SOUND, "Headphones or a speaker.", setOf(0x009E), setOf(0xFEBE, 0xFDD2, 0xFC8F), listOf("Bose Corp", "Bose"), begins("Bose", "LE-Bose")),
    Species("harman", "JBL or Harman", Grade.COMMON, Family.SOUND, "Speakers, headphones and sound bars.", setOf(0x0057), setOf(0xFDDF), listOf("Harman International"), begins("JBL", "Harman")),
    Species("marshall", "Marshall", Grade.UNCOMMON, Family.SOUND, "Speakers and headphones that look like guitar amplifiers.", setOf(0x065A), setOf(0xFCCD), says = begins("Marshall")),
    Species("beo", "Bang & Olufsen", Grade.RARE, Family.SOUND, "Danish, famous for its design and its prices.", setOf(0x0103), cards = listOf("Bang & Olufsen"), says = begins("Beo", "B&O")),
    Species("bw", "Bowers & Wilkins", Grade.RARE, Family.SOUND, "English loudspeakers, also heard in studios.", setOf(0x014F), cards = listOf("B&W Group"), says = begins("B&W", "Bowers", "Formation", "Zeppelin", "Px\\d", "Pi\\d")),
    Species("klipsch", "Klipsch", Grade.RARE, Family.SOUND, "American speakers with horns.", setOf(0x07FA), cards = listOf("Klipsch"), says = begins("Klipsch")),
    Species("nintendo", "Nintendo", Grade.UNCOMMON, Family.SOUND, "A console or one of its controllers.", setOf(0x0553), cards = listOf("Nintendo")),
    Species("xbox", "Xbox", Grade.UNCOMMON, Family.SOUND, "Microsoft's console.", known = titled("Xbox")),
    Species("valve", "Valve", Grade.RARE, Family.SOUND, "A controller, or glasses for virtual worlds and their base stations.", setOf(0x055D), cards = listOf("Valve"), says = begins("LHB-", "Steam")),
    Species("lego", "LEGO with a motor", Grade.RARE, Family.SOUND, "A train, car or robot made of bricks, switched on.", setOf(0x0397), cards = listOf("LEGO", "The LEGO")),
    Species("sony", "Sony sound", Grade.COMMON, Family.SOUND, "Headphones, speakers and sound bars.", setOf(0x012D), setOf(0xFD82, 0xFD2A), listOf("Sony"), begins("LE_", "WH-", "WF-", "SRS-")),
    Species("sennheiser", "Sennheiser", Grade.UNCOMMON, Family.SOUND, "Headphones from Germany.", setOf(0x0BA3, 0x0494), setOf(0xFCFE, 0xFDCE), listOf("Sonova Consumer", "SENNHEISER"), begins("MOMENTUM", "ACCENTUM", "HDR?", "Sennheiser")),
    Species("nothing", "Nothing or CMF", Grade.UNCOMMON, Family.SOUND, "Earbuds that one can see through.", setOf(0x0CCB), says = begins("Nothing", "CMF")),
    Species("jabra", "Jabra", Grade.UNCOMMON, Family.SOUND, "Headsets for calls.", setOf(0x0067), says = begins("Jabra")),
    Species("pokemon", "Pokémon GO Plus", Grade.VERY_RARE, Family.SOUND, "Somebody else is hunting here too.", known = { it.name?.startsWith("Pokemon GO Plus") == true && it.adverts.orEmpty().any { a -> a.makers.any { m -> m.first == 0x0553 } } }),

    Species("garmin", "Garmin watch or device", Grade.UNCOMMON, Family.SPORT, "Watches for sport, and computers for bicycles.", setOf(0x0087), setOf(0xFE1F), listOf("Garmin"), begins("Garmin", "Forerunner", "Fenix", "Edge ")),
    Species("polar", "Polar", Grade.UNCOMMON, Family.SPORT, "Watches and chest straps from Finland.", setOf(0x006B, 0x00D1), setOf(0xFEEE), listOf("Polar Electro"), begins("Polar")),
    Species("suunto", "Suunto", Grade.RARE, Family.SPORT, "Watches for mountains and diving.", setOf(0x009F), cards = listOf("Suunto"), says = begins("Suunto")),
    Species("oura", "Oura ring", Grade.RARE, Family.SPORT, "A computer as small as a ring.", setOf(0x02B2, 0x0304), cards = listOf("Oura"), says = begins("Oura")),
    Species("meta", "Meta glasses or headset", Grade.RARE, Family.SPORT, "Glasses with a camera, or for virtual worlds.", setOf(0x01AB, 0x058E), setOf(0xFEB8, 0xFD5F), says = begins("Ray-Ban", "Meta ", "Quest")),
    Species("gopro", "GoPro camera", Grade.RARE, Family.SPORT, "It is switched on, or was lately.", setOf(0x02F2), setOf(0xFEA6), listOf("GoPro"), begins("GoPro")),
    Species("insta", "Insta360 camera", Grade.RARE, Family.SPORT, "It films in all directions at once.", setOf(0x10D7), cards = listOf("Arashi"), says = begins("Insta360", "X3 ", "X4 ", "X5 ")),
    Species("gimbal", "DJI camera equipment", Grade.VERY_RARE, Family.SPORT, "Mostly a camera or its stabiliser. A drone that flies says so in another way.", setOf(0x08AA), cards = listOf("Sz Dji"), says = begins("DJI", "Osmo", "RS\\d", "OM\\d?")),
    Species("gym", "Fitness machine", Grade.RARE, Family.SPORT, "A treadmill, bicycle or rower that tells how hard somebody works.", setOf(0x026D, 0x0768), setOf(0x1826), listOf("Peloton")),
    Species("powermeter", "Bicycle power meter", Grade.VERY_RARE, Family.SPORT, "In the pedals or cranks of somebody who takes it seriously.", setOf(0x0364), setOf(0x1818)),
    Species("fitbit", "Fitbit", Grade.UNCOMMON, Family.SPORT, "Bands and watches that count steps.", services = setOf(0xFD62), says = begins("Charge", "Inspire", "Google Fitbit", "Versa", "Sense")),
    Species("huaweiwear", "Huawei watch or band", Grade.UNCOMMON, Family.SPORT, "The name says which model it is.", setOf(0x027D), setOf(0xFDEE), listOf("Huawei Device"), begins("HUAWEI")),
    Species("amazfit", "Amazfit or Mi Band", Grade.UNCOMMON, Family.SPORT, "Watches and bands with a battery for weeks.", setOf(0x0157), setOf(0xFEE0), listOf("Anhui Huami"), begins("Amazfit", "Mi ")),

    Species("bikeparts", "Bicycle electronics", Grade.RARE, Family.ROAD, "Gears or motors by Shimano or SRAM.", setOf(0x044A, 0x0933), says = begins("SRAM", "SC-E", "EW-", "DURA")),
    Species("wahoo", "Wahoo", Grade.RARE, Family.ROAD, "A bicycle computer, sensor or trainer.", setOf(0x01FC), says = begins("Wahoo", "ELEMNT", "KICKR", "TICKR")),
    Species("scooter", "Ninebot scooter", Grade.UNCOMMON, Family.ROAD, "An electric scooter.", setOf(0x0F1F), says = begins("Ninebot", "Segway", "NBScooter")),
    Species("tesla", "Tesla", Grade.UNCOMMON, Family.ROAD, "The car waits for its owner's phone, which is its key.", setOf(0x022B), cards = listOf("Tesla"), says = Regex("^(S[0-9a-f]{16}[CDRP]$|Tesla )")),
    Species("vw", "Volkswagen group car", Grade.UNCOMMON, Family.ROAD, "A newer car with a digital key or app.", setOf(0x011F, 0x010E), setOf(0xFE4C)),
    Species("porsche", "Porsche", Grade.RARE, Family.ROAD, "The car, or its charger.", setOf(0x0120), says = begins("Porsche")),
    Species("harley", "Harley-Davidson", Grade.RARE, Family.ROAD, "A motorcycle.", setOf(0x10BC), says = begins("Harley")),
    Species("carwifi", "Car with its own Wi-Fi", Grade.UNCOMMON, Family.ROAD, "By the maker of its radio.", cards = listOf("Panasonic Automotive", "Harman/Becker")),
    Species("easee", "Easee car charger", Grade.RARE, Family.ROAD, "A charger for electric cars, from Norway.", setOf(0x0C2E), says = begins("Easee", "EH\\d{6}")),
    Species("truma", "Truma caravan system", Grade.VERY_RARE, Family.ROAD, "Heating or gas in a caravan or camper.", setOf(0x0C73), says = begins("Truma", "iNet")),
    Species("victron", "Victron energy system", Grade.VERY_RARE, Family.ROAD, "Batteries and solar power of boats, campers and cabins.", setOf(0x02E1), cards = listOf("Victron"), says = begins("SmartSolar", "SmartShunt", "BlueSolar", "Smart ?Lithium", "Phoenix", "Orion")),
    Species("drone", "Drone in flight", Grade.LEGENDARY, Family.ROAD, "While it flies, it must say who and where it is.", known = { it.meaning.kind == Kind.DRONE }),
    Species("aircraft", "Aircraft", Grade.LEGENDARY, Family.ROAD, "Something that says it flies.", known = titled("Aircraft")),
    Species("lime", "Lime scooter or bike", Grade.UNCOMMON, Family.ROAD, "It waits at the side of the road for the next rider.", known = { Regex("lime-\\d+").matches(it.name.orEmpty()) && it.addressKind == AddressKind.PUBLIC }),
    Species("smartcar", "smart or Zeekr car", Grade.RARE, Family.ROAD, "Electric cars of the same family, from China.", known = { Regex("(smartVehicle|Zeekr)\\d+").matches(it.name.orEmpty()) && it.adverts.orEmpty().any { a -> 0xFDFD in a.services } }),
    Species("ebike", "Bosch e-bike", Grade.UNCOMMON, Family.ROAD, "The display of an electric bicycle.", setOf(0x02A6), says = begins("Kiox", "Nyon", "Intuvia", "Purion", "smart system")),
    Species("trackunit", "Trackunit on a machine", Grade.VERY_RARE, Family.ROAD, "It tells a rental company where its digger or platform is.", setOf(0x086F), says = begins("TU\\d")),

    Species("salto", "Salto door lock", Grade.RARE, Family.WORK, "Doors of offices and hotels that open with a card or phone.", setOf(0x0199), cards = listOf("Salto")),
    Species("assa", "Assa Abloy door", Grade.RARE, Family.WORK, "Locks and doors of the largest maker.", setOf(0x012E), cards = listOf("Assa"), says = begins("Assa", "Seos")),
    Species("dormakaba", "dormakaba door", Grade.RARE, Family.WORK, "Locks and doors of large buildings.", setOf(0x0C64), cards = listOf("dormakaba"), says = begins("dormakaba")),
    Species("zebra", "Zebra scanner or printer", Grade.RARE, Family.WORK, "It reads or prints the labels of shops and warehouses.", setOf(0x01F1), setOf(0xFE79), listOf("Zebra")),
    Species("beaconnet", "Beacon for indoor maps", Grade.RARE, Family.WORK, "By Estimote or Kontakt: it tells an app where in a building it is.", setOf(0x015D, 0x01FD), says = begins("estimote", "Kontakt")),
    Species("hygiene", "Hagleitner washroom device", Grade.VERY_RARE, Family.WORK, "A dispenser that tells when the soap or paper runs out.", setOf(0x05F9), says = begins("Hagleitner", "HAG")),
    Species("wilo", "Wilo pump", Grade.VERY_RARE, Family.WORK, "It moves the water of a heating.", setOf(0x018C), cards = listOf("Wilo Se"), says = begins("Wilo", "Stratos")),
    Species("grundfos", "Grundfos pump", Grade.VERY_RARE, Family.WORK, "It moves the water of a heating or a building.", setOf(0x0328), setOf(0xFE5D), listOf("Grundfos")),
    Species("hilti", "Hilti tool", Grade.RARE, Family.WORK, "A tool of a building site.", setOf(0x030C), cards = listOf("Hilti"), says = begins("Hilti")),
    Species("milwaukee", "Milwaukee tool", Grade.RARE, Family.WORK, "A tool or battery that can be looked for.", setOf(0x0165), says = begins("Milwaukee")),
    Species("testo", "Testo measuring device", Grade.VERY_RARE, Family.WORK, "For heating engineers and cold rooms.", setOf(0x0D84), setOf(0xFC7B), listOf("Testo SE", "TESTO", "testo Instruments"), begins("testo")),
    Species("flir", "FLIR thermal camera", Grade.VERY_RARE, Family.WORK, "It sees warmth.", setOf(0x0AE9), cards = listOf("FLIR Systems"), says = begins("FLIR")),
    Species("mahr", "Mahr precision gauge", Grade.LEGENDARY, Family.WORK, "It measures thousandths of a millimetre in a workshop.", setOf(0x06FE), says = begins("Mahr", "Mar")),
    Species("vega", "VEGA level sensor", Grade.LEGENDARY, Family.WORK, "It measures how full a tank, silo or river is, often with radar.", setOf(0x044D), cards = listOf("Vega Grieshaber"), says = begins("VEGA")),
    Species("forklift", "Jungheinrich forklift", Grade.LEGENDARY, Family.WORK, "A machine of a warehouse.", setOf(0x058D), says = begins("Jungheinrich")),
    Species("tractor", "John Deere machine", Grade.LEGENDARY, Family.WORK, "A tractor or another machine of a field.", setOf(0x0606), cards = listOf("John Deere"), says = begins("John Deere")),
    Species("traffic", "Traficon traffic detector", Grade.VERY_RARE, Family.WORK, "A camera above a crossing or tunnel that counts cars, by the maker of its radio.", cards = listOf("Traficon")),
    Species("sumup", "SumUp card reader", Grade.UNCOMMON, Family.WORK, "Small shops and market stalls take cards with it.", known = { Regex("SumUp \\d+").matches(it.name.orEmpty()) && it.addressKind == AddressKind.PUBLIC }),
    Species("sunmi", "Sunmi till", Grade.RARE, Family.WORK, "The printer of a till, often for orders from the internet.", cards = listOf("Shanghai Sunmi"), says = begins("CloudPrint", "Sunmi")),
    Species("hager", "Hager building control", Grade.RARE, Family.WORK, "Switches and meters in the walls of a building.", setOf(0x0506), cards = listOf("Hager"), says = begins("HG\\d{3}", "Hager")),
    Species("niko", "Niko motion sensor", Grade.RARE, Family.WORK, "It lights a corridor when somebody comes.", setOf(0x05FE), cards = listOf("Niko")),
    Species("carel", "Carel cooling control", Grade.VERY_RARE, Family.WORK, "It keeps the fridges of a shop or the air of a building cold.", setOf(0x05B2), cards = listOf("Carel"), says = begins("Carel")),
    Species("daikin", "Daikin air conditioner", Grade.UNCOMMON, Family.WORK, "The controller on the wall of an office or hotel room.", known = { named(it, 0x0093, "BRC1H") }),
    Species("talento", "Talento time switch", Grade.VERY_RARE, Family.WORK, "It switches the lights of shop windows and signs, in a fuse box.", setOf(0x076D), says = begins("Talento")),
    Species("yealink", "Yealink room panel", Grade.RARE, Family.WORK, "The screen at the door of a meeting room that says whether it is free.", setOf(0x0850), cards = listOf("Yealink"), says = begins("RoomPanel", "Yealink")),

    Species("wifi7", "Wi-Fi 7", Grade.UNCOMMON, Family.NET, "The newest kind in the shops.", point = { (it.generation ?: 0) >= 7 }),
    Species("owe", "Open but encrypted", Grade.RARE, Family.NET, "No password, and still others cannot read along. It should be everywhere.", point = { guardOf(it.capabilities) == Guard.OPEN_ENCRYPTED }),
    Species("wep", "Network with WEP", Grade.VERY_RARE, Family.NET, "Protection of 1999, broken since 2001: a living fossil.", point = { "WEP" in it.capabilities && "WPA" !in it.capabilities && "RSN" !in it.capabilities }),
    Species("oldwifi", "Wi-Fi from before 2009", Grade.RARE, Family.NET, "An access point without even Wi-Fi 4.", point = { one -> one.generation == null && one.elements.isNotEmpty() && one.elements.none { it.first == 45 } && one.frequency < 5925 }),
)

private val BY_ID = SPECIES.associateBy { it.id }
fun speciesOf(id: String) = BY_ID[id]

/** What of the list was heard. [sights] and [points] are the ones it was told by: if it is [sure], only those that are certain. */
class Find(val species: Species, val sure: Boolean, val sights: List<String>, val points: List<String>, val place: Place?)

/** The sights must not be disguised. */
fun findsIn(sights: List<Sight>, points: List<Point>, fixes: List<Fix>, names: Names): List<Find> {
    class Hit(val signs: Int, val level: Int, val levels: List<Int>, val sight: String?, val point: String?)
    val hits = HashMap<Species, MutableList<Hit>>()
    for (sight in sights) {
        val card = sight.address?.takeIf { sight.addressKind == AddressKind.PUBLIC }?.let(names::card)
        for (one in SPECIES) one.signs(sight, card).let { if (it > 0) hits.getOrPut(one, ::ArrayList) += Hit(it, sight.level, sight.levels, sight.id, null) }
    }
    for (point in points) {
        val card = names.card(point.bssid)
        for (one in SPECIES) one.signs(point, card).let { if (it > 0) hits.getOrPut(one, ::ArrayList) += Hit(it, point.level, point.levels, null, point.bssid) }
    }
    return SPECIES.mapNotNull { species ->
        val all = hits[species] ?: return@mapNotNull null
        val sure = all.any { it.signs >= 2 }
        val best = if (sure) all.filter { it.signs >= 2 } else all
        // The strongest may have been heard before there was a position.
        val place = best.sortedByDescending { it.level }.firstNotNullOfOrNull { placeOf(it.levels, fixes) }
        Find(species, sure, best.mapNotNull { it.sight }, best.mapNotNull { it.point }, place)
    }
}
