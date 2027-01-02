package uk.co.ekult.around

/** The rarest type of the collection's list that this certainly is, if it is not a common one. The sight must not be disguised. */
fun rareTypeOf(sight: Sight, names: Names): Species? {
    val card = sight.address?.takeIf { sight.addressKind == AddressKind.PUBLIC }?.let(names::card)
    return SPECIES.filter { it.grade > Grade.COMMON && it.signs(sight, card) >= 2 }.maxByOrNull { it.grade }
}

/** For the live pages, which ask every second: looks again only when a device says something else. Used by one thread at a time. */
class RareTypes(private val names: Names) {
    private val known = HashMap<String, Pair<Any, Species?>>()

    fun of(sight: Sight): Species? {
        val adverts = sight.adverts.orEmpty()
        val says = listOf(sight.name, sight.meaning.title, adverts.flatMap { it.makers.map { maker -> maker.first } }, adverts.map { it.services })
        known[sight.id]?.let { (before, type) -> if (before == says) return type }
        if (known.size > 5000) known.clear()
        return rareTypeOf(sight, names).also { known[sight.id] = says to it }
    }
}
