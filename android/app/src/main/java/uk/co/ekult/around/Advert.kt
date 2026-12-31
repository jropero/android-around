package uk.co.ekult.around

/** One block of an advert: its type and its data. */
class Block(val type: Int, val data: ByteArray) {
    /** What this type of block is for, in the words of the standard made simple. */
    val meaning get() = when (type) {
        0x01 -> "how it can be reached"
        0x02, 0x03 -> "services it offers, by number"
        0x04, 0x05 -> "services it offers, by number"
        0x06, 0x07 -> "services it offers, its own ones"
        0x08, 0x09 -> "its name"
        0x0A -> "how strongly it sends"
        0x14, 0x15 -> "services it looks for"
        0x16, 0x20, 0x21 -> "data for a service"
        0x19 -> "what it looks like"
        0x24 -> "a web address"
        0x29, 0x2A, 0x2B -> "message of a Bluetooth Mesh"
        0x30 -> "name of its broadcast"
        0x31 -> "encrypted"
        0xFF -> "data of its maker"
        else -> "type %02X".format(type)
    }
}

/** What a device says without being asked: blocks of length, type and data. Pure Kotlin, never fails on bad data. */
class Advert(val bytes: ByteArray) {
    val blocks: List<Block> = buildList {
        var at = 0
        while (at + 1 < bytes.size) {
            val length = bytes[at].toInt() and 0xFF
            if (length == 0 || at + length >= bytes.size) break
            add(Block(bytes[at + 1].toInt() and 0xFF, bytes.copyOfRange(at + 2, at + 1 + length)))
            at += length + 1
        }
    }

    /** By company number: what follows it. */
    val makers: List<Pair<Int, ByteArray>> = blocks.filter { it.type == 0xFF && it.data.size >= 2 }
        .map { it.data.short(0) to it.data.copyOfRange(2, it.data.size) }

    /** Short service numbers, also those that only come with data. */
    val services: Set<Int> = buildSet {
        blocks.forEach { block ->
            when (block.type) {
                0x02, 0x03 -> for (i in 0 until block.data.size - 1 step 2) add(block.data.short(i))
                0x16 -> if (block.data.size >= 2) add(block.data.short(0))
            }
        }
    }

    fun dataOf(service: Int): ByteArray? = blocks.firstOrNull { it.type == 0x16 && it.data.size >= 2 && it.data.short(0) == service }
        ?.data?.let { it.copyOfRange(2, it.size) }

    val name: String? = blocks.filter { it.type == 0x09 || it.type == 0x08 }.maxByOrNull { it.type }
        ?.data?.decodeToString()?.trim('\u0000', ' ')?.ifEmpty { null }

    /** Its kind of thing, as a category of the standard. */
    val looks: Int? = blocks.firstOrNull { it.type == 0x19 && it.data.size >= 2 }?.data?.short(0)?.shr(6)?.takeIf { it != 0 }

    /** The same for adverts that only differ in what changes all the time, such as counters. */
    val shape: String = blocks.joinToString(" ") { block ->
        val head = when (block.type) {
            0xFF -> 3
            0x16 -> 2
            else -> 0
        }
        "%02x%s".format(block.type, block.data.take(head).toByteArray().hex())
    }
}

/** Low byte first, as everywhere in Bluetooth. */
fun ByteArray.short(at: Int) = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)

fun ByteArray.at(index: Int): Int? = getOrNull(index)?.let { it.toInt() and 0xFF }

fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

fun String.unhex(): ByteArray = filterNot(Char::isWhitespace).chunked(2).map { it.toInt(16).toByte() }.toByteArray()

/** Whether the address will be the same tomorrow. */
enum class AddressKind {
    PUBLIC, STATIC, CHANGING, THROWAWAY, UNKNOWN;

    companion object {
        /** [random]: what Android says of the address, null if it does not know. */
        fun of(address: String, random: Boolean?) = when (random) {
            null -> UNKNOWN
            false -> PUBLIC
            true -> when (address.take(2).toIntOrNull(16)?.shr(6)) {
                3 -> STATIC
                1 -> CHANGING
                else -> THROWAWAY
            }
        }
    }
}
