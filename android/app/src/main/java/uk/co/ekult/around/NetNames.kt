package uk.co.ekult.around

import android.content.Context
import java.text.Normalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the name of a network looks like, by fixed rules: nothing is asked anywhere. */
enum class NameKind {
    /** As the box, car, printer or phone came, or nothing but "guest" and the like. */
    FACTORY,
    /** Somebody chose it: people, shops and firms. */
    OWN,
    /** And perhaps with a smile. */
    PLAYFUL,
}

/** What makers, providers and cars begin their names with. Not followed by a letter, so that longer words pass. */
private val MAKERS = Regex(
    "^(sunrise|upc[0-9a-f]*|salt|fritz!?( ?box)?|swisscom|direct-.*|vodafone|tp-?link|netgear|hpe?|internet-?box|zyxel|livebox|bbox|sfr|freebox|telekom|magenta(wlan)?|congstar.*|o2|easybox|" +
        "devolo|linksys|d-?link|asus|galaxy|androidap.*|androidshare|iphone|ipad|yallo.*|(bh_-)?fibrebox|box_w\\d|wn|visitor|huawei|zte|tenda|nokia|redmi|xiaomi|oppo|oneplus|pixel|samsung|armor|" +
        "audi_mmi|mbux|car[-_ ]?wifi|car|carplay|carlinkap\\d*|my (vw|skoda|bmw|cupra|seat|audi|porsche|mercedes).*|mini ?\\d.*|mazda|hyundai|toyota|kia|volvo|tesla|smartlife|tapo|arlo|ezviz|reolink|shelly.*|" +
        "clickshare|eshare|wirelessdongle|sonos|onkyo|lg|tineco|dyson|eero|deco|orbi\\d*|airties|airport ?extreme|cudy|gl|init7|quickline|wingo|freshnet.*|twifi.*|wifi\\d{4,}|yealink|rut\\d+|ruckus.*|unifi.*|uap|" +
        "mywifi|imboxoriginal\\d*|epson|canon|brother|minix|bluewin|synology|timecapsule.*|carlink|hotspot\\w{4,5}|smartphone_connect|device_ap|ap|flex_ap|e\\d{4}|h\\d{3}|m[fw]\\d{2}\\w*|ing[25][.\\d]*g|odp\\d+|dtubi|genesis)(?![a-zà-ÿ])",
    RegexOption.IGNORE_CASE,
)
/** What routers and people add for another band, an extender, or to be left out of maps. */
private val ENDING = Regex("([-_ .]*(optout|nomap|ext|mlo|iot|up|gw|extender|repeater|2[.,]?4? ?(ghz|g)|5([.,]\\d)? ?(ghz|g)|6 ?(ghz|g))|[-_ ]+(2[.,]?4|5[.,]0|[25]))+[._ ]*$", RegexOption.IGNORE_CASE)

private val REPEATER = Regex("[-_ .](ext|extender|repeater)[._ ]*$", RegexOption.IGNORE_CASE)
fun isRepeater(name: String) = REPEATER.containsMatchIn(name)

/** A name without what only tells the band or the repeater. */
fun stemOf(name: String): String = ENDING.replace(name, "").ifEmpty { name }
/** Three letters and five digits: how one provider calls all its boxes. */
private val LETTERS_AND_NUMBER = Regex("^[a-z]{3}[- ]\\d{4,6}$", RegexOption.IGNORE_CASE)
/** A phone that is called after its owner does so by itself. */
private val PHONE = Regex("iphone|ipad|\\b[sa]\\d{2}\\b( ultra)?", RegexOption.IGNORE_CASE)
private val YEAR = Regex("([A-Za-z]{2,})?(1[89]|20)\\d\\d")
/** They may have many words, but no smile. */
private val FIRM = Regex("guest|gast|hotel|office|galerie|gallery|\\b(ag|gmbh|co|inc|ltd)\\b", RegexOption.IGNORE_CASE)

/** Words that say nothing when there is nothing else. */
private val PLAIN = setOf(
    "wlan", "wifi", "wi", "fi", "wireless", "network", "netzwerk", "netz", "net", "internet", "lan", "guest", "guests", "gast", "gaeste", "gäste", "visitor", "home", "zuhause", "office", "buero", "büro",
    "intern", "internal", "extern", "private", "privat", "public", "corp", "corporate", "mobile", "work", "main", "test", "tv", "voip", "iot", "hotspot", "router", "access", "point", "ap", "unknown", "intranet",
    "service", "device", "devices", "staff", "music", "the", "my", "mein", "free", "link", "air", "box", "eg", "og", "technik", "g", "ghz", "a", "b", "m",
)
/** Known jokes, answers to those who look, and the worlds of films and games. */
private val SMILES = Regex(
    "skynet|terminator|matrix|gandalf|mordor|hobbit|sauron|rivendell|hogwarts|voldemort|dumbledore|muggle|vader|\\byoda|jedi|\\bsith\\b|skywalker|death ?star|millenn?ium ?falcon|high ground|\\bdroids|klingon|starfleet|tardis|dalek|" +
        "batman|bat ?cave|gotham|wakanda|winterfell|westeros|pikachu|pok[eé]mon|zelda|hyrule|yoshi|bowser|minecraft|azeroth|goldshire|stormwind|orgrimmar|teldrassil|walhalla|valhalla|inferno|narnia|area ?51|domain ?expansion|" +
        "unicorn|ninja|zombie|sloth|pirate|dragon|monkey|honey ?pot|trojan|virus|malware|hacke|\\bnsa\\b|\\bfbi\\b|\\bcia\\b|secret|geheim|surveillance|überwach|jesus|satan|\\bgod\\b|drop ?table|" +
        "hurts|failed|fehlgeschlagen|not found|nicht gefunden|unavailable|no (internet|wi-?fi|signal)|kein (internet|wlan|netz|empfang)|\\b404\\b|not (your|the|for)|nicht|nope|\\bnein\\b|get your own|go away|hau ab|geh raus|finger weg|hands off|" +
        "don'?t|you shall|looking for|password|passwort|pretty fly|wu[- ]?tang|lan (before|of|down|solo)|\\bip\\b (on|when|freely)|when i ?p\\b|\\bama\\b|hot s|wi-?fi.*\\b(love|believe|for a)|only ?wi-?fi|router (king|i)|abraham link|bill wi|" +
        "nacho|loading|searching|less wires|siktir|fuck|merde|sau ?stall|miep|watching|\\blol\\b|ducks?\\b|potato|banane|kartoffel|dont|princi-?fi|lord of|king of|house of|welcome to|universe",
    RegexOption.IGNORE_CASE,
)

/** In words: also those that only a capital letter begins. */
private fun wordsIn(name: String) = name.replace(Regex("(?<=[a-zà-ÿ])(?=[A-ZÀ-Þ])"), " ").split(Regex("[\\s_\\-./|:,]+")).filter { it.isNotEmpty() }

/** A number of a device, and not a year. */
private fun isSerial(word: String): Boolean {
    if (YEAR.matches(word)) return false
    val digits = word.count(Char::isDigit)
    return digits >= 5 || digits > 0 && word.length >= 4 && word.all { it.isDigit() || it in 'A'..'F' || it in 'a'..'f' } || word.length >= 6 && word.all { it in 'A'..'F' }
}

/** One word that nobody would say, such as a made-up password. */
private fun isScrambled(name: String): Boolean {
    if (name.length < 8 || name.trimEnd(Char::isDigit).none(Char::isDigit) || name.any { !it.isLetterOrDigit() }) return false
    fun sort(c: Char) = if (c.isDigit()) 0 else if (c.isUpperCase()) 1 else 2
    return name.zipWithNext().count { (a, b) -> sort(a) != sort(b) } >= 5
}

fun nameKindOf(name: String): NameKind {
    val said = name.trim()
    val core = said.replace(ENDING, "").trim(' ', '-', '_')
    val words = wordsIn(core)
    if (PHONE.containsMatchIn(said)) return NameKind.FACTORY
    if (SMILES.containsMatchIn(words.joinToString(" ")) || SMILES.containsMatchIn(said)) return NameKind.PLAYFUL
    val parts = core.split(Regex("[\\s_\\-:.@]+")).filter { it.isNotEmpty() }
    if (core.count(Char::isLetter) < 2 || MAKERS.containsMatchIn(said) || LETTERS_AND_NUMBER.matches(core) || LETTERS_AND_NUMBER.matches(said) || isScrambled(core) || parts.withIndex().any { (i, part) -> isSerial(part) && (i == parts.lastIndex || part.length != 4 || part.any(Char::isLetter)) }) return NameKind.FACTORY
    if (words.all { word -> word.all { !it.isLetter() } || word.lowercase().trim { !it.isLetter() }.trimEnd { it.isDigit() } in PLAIN }) return NameKind.FACTORY
    val spoken = core.split(' ', '_').count { word -> word.count(Char::isLetter) >= 2 }
    val symbols = said.codePoints().anyMatch { it > 0x2190 }
    return if (spoken >= 4 && !FIRM.containsMatchIn(core) || Regex("[a-zà-ÿ][!?]").containsMatchIn(said) || symbols) NameKind.PLAYFUL else NameKind.OWN
}

/** Where a name was heard best in the scan that began at [at]. [open]: there it had no password, as others may use the same name with one. */
@Serializable
class HeardAt(@SerialName("t") val at: Long, @SerialName("v") val level: Int, @SerialName("p") val place: Place, @SerialName("o") val open: Boolean = false)

/** Closer together they are one place. */
const val SAME_PLACE_METRES = 150
private const val MOST_SPOTS = 12

/** The strongest first, each at another place. */
private fun List<HeardAt>.apart(): List<HeardAt> = sortedByDescending { it.level }.fold(emptyList<HeardAt>()) { all, one ->
    if (all.any { it.open == one.open && metres(it.place.lat, it.place.lon, one.place.lat, one.place.lon) < SAME_PLACE_METRES }) all else all + one
}.take(MOST_SPOTS)

/**
 * [scans]: in how many it was heard. [countries]: the codes its boxes are set to, none if they do not say. [wave]: the newest Wi-Fi.
 * [best]: the scan that heard it best, with [level]. [open]: somewhere it has no password. [spots]: only where GPS knew the place.
 */
@Serializable
class Called(
    @SerialName("f") val first: Long, @SerialName("l") val last: Long, @SerialName("n") val scans: Int, @SerialName("c") val countries: Set<String> = emptySet(),
    @SerialName("w") val wave: Int? = null, @SerialName("m") val brand: String? = null,
    @SerialName("t") val best: Long = first, @SerialName("v") val level: Int = -200, @SerialName("p") val spots: List<HeardAt> = emptyList(),
    @SerialName("o") val open: Boolean = false,
) {
    fun and(o: Called) = Called(
        minOf(first, o.first), maxOf(last, o.last), if (last == o.last) maxOf(scans, o.scans) else scans + o.scans, countries + o.countries,
        listOfNotNull(wave, o.wave).maxOrNull(), brand ?: o.brand, if (o.level > level) o.best else best, maxOf(level, o.level),
        // A scan that still grew may know it better now.
        (spots.filter { it.at != o.best } + o.spots).apart(), open || o.open,
    )

    val market get() = marketOf(brand)

    /** In one line; empty if its boxes say neither. */
    val details get() = listOfNotNull(wave?.let { "Wi-Fi $it" }, brand).joinToString(" · ")
}

/** Raise it when something new is kept of a name: then all is read again. 2: countries, 5: Wi-Fi and brand, 7: places, and whether open. */
private const val BOOK = 7

class Named(val name: String, val kind: NameKind, val called: Called)

/** How it is found in the alphabet: without signs before it and without accents. */
private fun spelled(name: String) = Normalizer.normalize(name, Normalizer.Form.NFD).filter { it.category != CharCategory.NON_SPACING_MARK }
    .lowercase().let { all -> all.dropWhile { !it.isLetterOrDigit() }.ifEmpty { all } }

/** By letter, from A to Z; numbers and signs are in "#", at the end. */
fun byLetter(names: List<Named>): List<Pair<String, List<Named>>> = names.map { spelled(it.name) to it }
    .sortedWith(compareBy({ !it.first.first().isLetter() }, { it.first }, { it.second.name }))
    .groupBy({ (spelled, _) -> spelled.first().let { if (it.isLetter()) it.uppercase() else "#" } }, { it.second }).toList()

/** The country that most names have first, each from A to Z; those that do not say at the end. One name can be in several. */
fun byCountry(names: List<Named>): List<Pair<String, List<Named>>> =
    names.flatMap { one -> one.called.countries.map(::countryName).ifEmpty { listOf("") }.map { it to one } }.groupBy({ it.first }, { it.second }).toList()
        .sortedWith(compareBy({ it.first.isEmpty() }, { -it.second.size }, { it.first })).map { (country, all) -> country.ifEmpty { "does not say" } to byLetter(all).flatMap { it.second } }

/** The brand that most names have first, each from A to Z; those that do not say at the end. */
fun byBrand(names: List<Named>): List<Pair<String, List<Named>>> = names.groupBy { it.called.brand }.toList()
    .sortedWith(compareBy({ it.first == null }, { -it.second.size }, { it.first })).map { (brand, all) -> (brand ?: "does not say") to byLetter(all).flatMap { it.second } }

/** Every name of a network that a scan heard. [shortUpTo], [longUpTo]: the last scan of each sort that is in it.
 * [version]: not [BOOK] when it is missing, as what equals the usual value is not written. */
@Serializable
class NameBook(val shortUpTo: Long = 0, val longUpTo: Long = 0, val names: Map<String, Called> = emptyMap(), val version: Int = 1, /** The last file of [OpenTape] that is in it. */ val openUpTo: Long = 0) {
    val isOld get() = version < BOOK

    /** Scans of one sort must come in the order of their time. Not [over]: it still grows, and will be read again. */
    fun with(at: Long, points: List<Point>, short: Boolean, over: Boolean = true, fixes: List<Fix> = emptyList(), card: (String) -> String? = { null }): NameBook {
        if (at <= if (short) shortUpTo else longUpTo) return this
        return NameBook(if (short && over) at else shortUpTo, if (!short && over) at else longUpTo, adding(at, points, fixes, card), BOOK, openUpTo)
    }

    /** With what was heard while the app was open. */
    fun withOpen(at: Long, points: List<Point>, fixes: List<Fix> = emptyList(), card: (String) -> String? = { null }) =
        if (at <= openUpTo) this else NameBook(shortUpTo, longUpTo, adding(at, points, fixes, card), BOOK, at)

    private fun adding(at: Long, points: List<Point>, fixes: List<Fix>, card: (String) -> String?): Map<String, Called> {
        val new = HashMap(names)
        points.groupBy(::nameIn).forEach { (name, own) ->
            if (name.isNotEmpty()) {
                val spots = own.groupBy { it.isOpen }.mapNotNull { (open, same) ->
                    val strongest = same.maxBy { it.level }
                    placeOf(strongest.levels, fixes)?.let { HeardAt(at, strongest.level, it, open) }
                }
                val now = Called(at, at, 1, own.mapNotNullTo(LinkedHashSet(), ::countryOf), own.mapNotNull { it.generation }.maxOrNull(), brandOf(own, card), at, own.maxOf { it.level }, spots, own.any { it.isOpen })
                new[name] = new[name]?.and(now) ?: now
            }
        }
        return new
    }

    /** Without those of the factory, the last one that was heard for the first time on top. */
    val chosen: List<Named> by lazy {
        names.map { (name, called) -> Named(name, nameKindOf(name), called) }.filter { it.kind != NameKind.FACTORY }
            .sortedWith(compareBy({ -it.called.first }, { it.name.lowercase() }))
    }

    /** Of those, from A to Z, the ones that anybody can join: without printers, cameras and the like that wait to be set up. */
    val open: List<Named> by lazy { byLetter(chosen.filter { it.called.open }).flatMap { it.second } }
}

fun nameIn(point: Point) = point.ssid.trim('\u0000', ' ')

fun namesIn(points: List<Point>): Set<String> = points.mapNotNullTo(LinkedHashSet()) { point -> nameIn(point).ifEmpty { null } }

/** Only on the phone, and apart from the collection, which has no names: it can be made again from the scans. */
object NetNames {
    private val file = jsonFile<NameBook>("names")
    private val state = MutableStateFlow(NameBook())
    val book: StateFlow<NameBook> = state
    private val left = MutableStateFlow(0)
    val reading: StateFlow<Int> = left
    private var loaded = false
    private val filling = Mutex()

    /** The scans that are not in it yet. Saved in parts, as the first time takes a while. */
    suspend fun fill(context: Context, kept: List<Kept>, snaps: List<Snap>) = filling.withLock {
        if (!loaded) {
            file.read(context)?.takeIf { !it.isOld }?.let { state.value = it }
            loaded = true
        }
        val old = state.value
        // One of 10 minutes is saved every minute until it ends: until then it is read again each time, so that a walk shows its names at once.
        val over = System.currentTimeMillis() - LISTEN_MS - 2 * 60_000
        val new = snaps.filter { it.at > old.shortUpTo && it.at != Scanner.tapeAt }.map { it.at to true } +
            kept.filter { it.at > old.longUpTo }.map { it.at to false }
        val open = OpenTape.starts(context, old.openUpTo)
        if (new.isEmpty() && open.isEmpty()) return@withLock
        val card = Scanner.cards(context)
        open.chunked(40).forEach { some ->
            val book = some.fold(state.value) { book, at -> OpenTape.read(context, at)?.let { book.withOpen(at, it.points, it.fixes, card) } ?: book }
            file.write(context, book)
            state.value = book
        }
        left.value = new.size
        try {
            new.sortedBy { it.first }.chunked(40).forEach { some ->
                val book = some.fold(state.value) { book, (at, short) ->
                    val recording = if (short) History.read(context, at, log = false) else Recordings.read(context, at, log = false)
                    left.value--
                    recording?.let { book.with(at, it.points, short, short || at < over, it.fixes, card) } ?: book
                }
                file.write(context, book)
                state.value = book
            }
        } finally {
            left.value = 0
        }
    }
}
