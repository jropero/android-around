package uk.co.ekult.around

import java.io.Reader

/** Who is behind a number: from the public lists in the app's assets, made by tools/lists.py. */
class Names(private val companies: Map<String, String>, private val services: Map<String, String>, private val cards: Map<String, String>) {
    fun company(id: Int) = companies["%04X".format(id)]
    fun service(id: Int) = services["%04X".format(id)]

    /** Who made the radio with this address. Null if the address was made up: then it belongs to nobody. */
    fun card(address: String): String? = if (isMadeUp(address)) null else cards[address.replace(":", "").take(6).uppercase()]

    companion object {
        val NONE = Names(emptyMap(), emptyMap(), emptyMap())

        fun read(text: Reader): Map<String, String> = text.useLines { lines ->
            lines.mapNotNull { line -> line.indexOf('\t').takeIf { it > 0 }?.let { line.take(it) to line.substring(it + 1) } }.toMap()
        }
    }
}

/** The second bit of the first byte says that the address was not given by a maker. */
fun isMadeUp(address: String) = (address.take(2).toIntOrNull(16) ?: 0) and 2 != 0
