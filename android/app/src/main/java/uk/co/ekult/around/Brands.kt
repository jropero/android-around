package uk.co.ekult.around

/** Whom a brand of Wi-Fi boxes mostly sells to. It does not say who uses this box: a shop can have one for homes. */
enum class Market(val label: String) { BUSINESS("business"), HOME("home"), UNCLEAR("unclear") }

private class Brand(val name: String, val market: Market, signs: String = name) {
    val signs = Regex("\\b(?:$signs)", RegexOption.IGNORE_CASE)
}

/** The first that fits. Judged by hand; whoever sells much to both, or makes other things, is unclear. */
private val BRANDS = listOf(
    Brand("Fortinet", Market.BUSINESS),
    Brand("Cisco Meraki", Market.BUSINESS, "cisco meraki|meraki"),
    Brand("Cisco", Market.BUSINESS),
    Brand("Ruckus", Market.BUSINESS),
    Brand("HPE Aruba", Market.BUSINESS, "hewlett packard enterprise|aruba"),
    Brand("Extreme Networks", Market.BUSINESS, "extreme networks|aerohive"),
    Brand("Juniper", Market.BUSINESS, "juniper|mist systems"),
    Brand("Sophos", Market.BUSINESS),
    Brand("LANCOM", Market.BUSINESS),
    Brand("WatchGuard", Market.BUSINESS),
    Brand("Cambium", Market.BUSINESS),
    Brand("Teltonika", Market.BUSINESS),
    Brand("Westermo", Market.BUSINESS),
    Brand("Arcadyan", Market.HOME),
    Brand("Sagemcom", Market.HOME),
    Brand("Compal", Market.HOME),
    Brand("ADB", Market.HOME, "adb\\b|advanced digital broadcast"),
    Brand("AVM", Market.HOME, "avm\\b|fritz"),
    Brand("TP-Link", Market.HOME, "tp-?link"),
    Brand("Askey", Market.HOME),
    Brand("Zyxel", Market.HOME),
    // Ruckus was theirs, but what gives their name are cable modems.
    Brand("CommScope", Market.HOME, "commscope|arris"),
    Brand("ZOWEE", Market.HOME),
    Brand("devolo", Market.HOME),
    Brand("Netgear", Market.HOME, "netgear|ntgr|ntgear"),
    Brand("Siligence", Market.HOME),
    Brand("ASUS", Market.HOME),
    Brand("eero", Market.HOME),
    Brand("Tenda", Market.HOME),
    Brand("D-Link", Market.HOME),
    Brand("Hitron", Market.HOME),
    Brand("AirTies", Market.HOME),
    Brand("Apple", Market.HOME),
    Brand("Ubiquiti", Market.UNCLEAR),
    Brand("Huawei", Market.UNCLEAR),
    Brand("HP", Market.UNCLEAR, "hp\\b|hewlett"),
)

/** They make what is inside of the boxes of others, or stand for nobody. */
private val NO_BRAND = Regex("broadcom|quantenna|ralink|marvell|celeno|mediatek|realtek|qualcomm|atheros|intel\\b|openwrt|espressif|ieee registration", RegexOption.IGNORE_CASE)
private val LEGAL = Regex(",? *\\b(inc|ltd|co|corp|corporation|gmbh|ag|technology|technologies|computer)\\b.*$", RegexOption.IGNORE_CASE)

/** Blocks that makers add to the beacons of their own boxes. In our scans each went with the maker of the address. */
private val OWN_BLOCKS = mapOf(
    "00180a" to "Cisco Meraki", "00156d" to "Ubiquiti", "001392" to "Ruckus", "001f41" to "Ruckus", "00090f" to "Fortinet", "000b86" to "HPE Aruba",
    "001977" to "Extreme Networks", "00040e" to "AVM", "00e0fc" to "Huawei", "ac853d" to "Huawei", "001d0f" to "TP-Link", "003192" to "TP-Link",
    "f832e4" to "ASUS", "00146c" to "Netgear", "001ca8" to "AirTies",
)
/** Also Meraki sends it. */
private const val CISCO = "004096"

private fun makersIn(point: Point) = point.elements.filter { it.first == 221 && it.second.size >= 3 }
    .map { (_, bytes) -> bytes.copyOf(3).joinToString("") { "%02x".format(it) } }

/** What a box tells itself, or who made its network card, or whose block it sends. [card]: by the address. */
fun brandOf(points: List<Point>, card: (String) -> String?): String? {
    val blocks by lazy { points.flatMap(::makersIn) }
    return (points.asSequence().mapNotNull { boxOf(it)?.maker } + points.asSequence().mapNotNull { card(it.bssid) } +
        sequence { yieldAll(blocks.mapNotNull(OWN_BLOCKS::get)); if (CISCO in blocks) yield("Cisco") })
        .firstOrNull { !NO_BRAND.containsMatchIn(it) }
        ?.let { said -> BRANDS.firstOrNull { it.signs.containsMatchIn(said) }?.name ?: said.replace(LEGAL, "").ifEmpty { said } }
}

fun marketOf(brand: String?): Market = BRANDS.firstOrNull { it.name == brand }?.market ?: Market.UNCLEAR
