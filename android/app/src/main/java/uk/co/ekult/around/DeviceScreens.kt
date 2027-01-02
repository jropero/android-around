package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val STAYED_METRES = 25

/** Nearest first, but in steps, so that the rows do not jump every second. */
fun steady(sights: List<Sight>) = sights.sortedWith(compareBy({ -((it.level + 200) / 10) }, { it.first }, { it.id }))

/** The list that a page is about, such as [Pages.AIRTAGS] or a [Pages.KIND]. */
@Composable
fun DeviceList(page: String, around: Around, onOpen: (String) -> Unit) = when (page) {
    Pages.AIRTAGS -> ListScreen(
        "AirTags", "An AirTag away from its owner says what it is. With its owner near it says almost nothing, so those are only probable. Its address changes, so the same one may come back as another.",
        around.sights.filter { it.meaning.airTag }, around,
        if (around.recorded) "None was heard." else "No AirTag is heard now. Wait a little: tags do not send all the time.", onOpen,
    )
    Pages.ALWAYS -> ListScreen(
        "all the time", "Heard in every minute. If you were on the move, they moved with you: your own things, those of somebody with you, or of others on the same way. If you stayed, they were just there.",
        around.sights.filter { it.minutes.countOneBits() >= minutesIn(around.at) }, around, "Nothing was heard in every minute.", onOpen,
    )
    Pages.ALONG -> ListScreen(
        "went along with you", "They were close to you at places more than $ALONG_METRES m apart: so they moved too. Your own things, those of somebody with you, or of others on the same way.",
        around.sights.filter { wentAlong(it, around.route) }, around, "Nothing. Only a device that keeps its address for the whole way can be noticed.", onOpen,
    )
    Pages.KNOWN -> ListScreen(
        "can be recognised", "They say a name, or send from an address that stays the same. Whoever listens in two places, such as a chain of shops, can tell that it is the same device. The others change their address every few minutes to avoid this.",
        around.sights.filter { it.recognisable }, around, onOpen = onOpen,
    )
    else -> {
        val kind = Pages.after(Pages.KIND, page)?.let(Kind::valueOf)
        if (kind != null) ListScreen(kind.label, kind.about, around.sights.filter { it.meaning.kind == kind }, around, onOpen = onOpen)
        else Group.valueOf(page.removePrefix(Pages.GROUP)).let { group ->
            ListScreen(group.label, group.about, around.sights.filter { it.meaning.kind in group.kinds }, around, onOpen = onOpen)
        }
    }
}

@Composable
private fun ListScreen(title: String, about: String, sights: List<Sight>, around: Around, none: String = "None of them is heard now.", onOpen: (String) -> Unit) = LazyColumn(
    Modifier.fillMaxSize().safeDrawingPadding(), contentPadding = PaddingValues(GUTTER, 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
) {
    item { Title(title) }
    item { Small(about) }
    if (sights.size > 1) item { NearStrip(sights) }
    if (sights.isEmpty()) item { Body(none) }
    items(steady(sights), { it.id }) { sight -> SightRow(sight, around.at) { onOpen(sight.id) } }
}

/** How many of them are how near. */
@Composable
private fun NearStrip(sights: List<Sight>) {
    val parts = remember(sights) { sights.groupingBy { nearness(it.level) }.eachCount().let { all -> listOf(-55, -70, -85, -100).map(::nearness).map { it to (all[it] ?: 0) } } }
    val most = parts.maxOf { it.second }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parts.forEach { (name, count) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(120.dp)) { Small(name) }
                Box(Modifier.weight(1f)) { if (count > 0) Box(Modifier.fillMaxWidth(count / most.toFloat()).height(16.dp).background(Accent.EMERALD.color)) }
                Box(Modifier.width(48.dp), Alignment.CenterEnd) { Small("$count") }
            }
        }
    }
}

@Composable
fun SightRow(sight: Sight, now: Long, onClick: () -> Unit) = DrawnRow(
    sight.title,
    listOfNotNull(
        Say(sight.meaning.title).takeIf { sight.name != null && sight.meaning.kind != Kind.SILENT },
        Say("paired with this phone").takeIf { sight.paired },
        Say(trendOf(sight.history)?.label.orEmpty()).takeIf { it.short.isNotEmpty() },
        Say("${if (sight.minutes != 0) "at its closest " else ""}${sight.nearness}, ${distanceText(sight.level)}", quiet = true),
        Say(if (sight.minutes != 0) "heard ${presence(sight.minutes)}" else "here for ${span(now - sight.first)}", quiet = true),
    ),
    start = { KindIcon(sight.meaning.kind) }, end = { SignalBars(sight.level) },
    onClick = onClick,
)

/** In how many minutes of a recording. */
private fun presence(minutes: Int) = "in ${countOf(minutes.countOneBits(), "minute")}"

@Composable
fun DevicePage(id: String, around: Around, from: String, onBack: () -> Unit) {
    // It stays readable after the device is gone.
    val kept = remember(id) { arrayOfNulls<Sight>(1) }
    val here = around.sights.find { it.id == id }
    if (here != null) kept[0] = here
    val sight = kept[0]
    Page {
        Crumbs(from to onBack)
        if (sight == null) {
            Title("gone")
            Body("It is not heard any more, or it changed its address.")
            return@Page
        }
        Title(sight.title)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            KindIcon(sight.meaning.kind, 72.dp)
            Column {
                if (sight.name != null) Body(sight.meaning.title)
                Small(sight.meaning.kind.label)
            }
        }
        if (sight.paired) Body("Paired with this phone.")
        if (here == null) Body("Not heard any more, or it changed its address.", warning = true)
        val hidden by Hide.on.collectAsStateWithLifecycle()
        remember(sight.id, sight.name, sight.adverts?.size, around.finds, hidden) { searchOf(sight, around, hidden) }?.let { SearchBlock(it) }

        DeviceDetails(sight, around)
    }
}

/** All that is known of it. Also in the collection. */
@Composable
fun DeviceDetails(sight: Sight, around: Around) {
    Heading("what it says")
    val facts = sight.meaning.facts
    if (facts.isEmpty()) Body("Nothing more that can be understood.")
    facts.forEach { Body(it.text) }
    sight.meaning.maker?.let { Small("Maker: $it") }

    Heading("can it be recognised?")
    Body(recognition(sight))

    Heading("signal")
    NearRuler(sight.level)
    if (sight.minutes != 0) {
        Body("At its closest ${sight.nearness}, ${distanceText(sight.level)} (${sight.level} dBm)")
        if (sight.levels.isEmpty()) {
            MinuteBar(sight.minutes, around.at)
            Small("One block for each minute, blue where it was heard.")
        } else {
            SignalGraph(sight.levels.take(stepsIn(around.at)).map { level -> level.takeIf { it != 0 } }, stepsIn(around.at))
            Small("The whole scan, a bar for every 10 seconds: taller is stronger.")
        }
        around.route?.span(sight.levels)?.let { metres ->
            Body(
                if (wentAlong(sight, around.route)) "It went along with you: it was close at places more than $ALONG_METRES m apart."
                else if (metres >= STAYED_METRES) "Heard at places up to $metres m apart. It was not close at both ends, so it may have stayed where it was."
                else "Heard only around one place.",
            )
        }
    } else {
        Body("${sight.nearness}, ${distanceText(sight.level)} (${sight.level} dBm)")
        trendOf(sight.history)?.let { Body("It is ${it.label}, or you are.") }
        SignalGraph(sight.history, HISTORY)
        Small("The last minute: taller is stronger. Walk around and it grows when you come closer. Walls and pockets weaken it too.")
    }
    Small("The metres are a rough guess: walls, bodies and the strength of the sender are not known.")
    Small("Heard ${sight.times} times in ${span(sight.last - sight.first)}. ${if (sight.connectable) "Others can connect to it." else "It only sends."}")

    sight.meaning.doubt?.let {
        Heading("what this does not prove")
        Body(it)
    }

    Heading("as received")
    val adverts = sight.adverts
    if (adverts == null) {
        Small("Hidden, because names are hidden.")
    } else {
        Mono("address ${sight.address}")
        adverts.flatMap { it.blocks }.distinctBy { it.type to it.data.hex() }.forEach { block ->
            Column {
                Small(block.meaning)
                Mono("%02x  %s".format(block.type, block.data.hex()))
            }
        }
    }
}

@Composable
private fun MinuteBar(minutes: Int, length: Long) = Canvas(Modifier.fillMaxWidth().height(32.dp).semantics { contentDescription = "Heard ${presence(minutes)}" }) {
    val count = minutesIn(length)
    val step = size.width / count
    repeat(count) { drawRect(if (minutes shr it and 1 == 1) Metro.Cobalt else Metro.Bar, Offset(it * step, 0f), Size(step * 0.94f, size.height)) }
}

private fun recognition(sight: Sight): String {
    val address = when {
        sight.meaning.changesAnyway -> "Its address changes from time to time, so that nobody can follow it."
        sight.addressKind == AddressKind.PUBLIC -> "Yes: its address was given by the maker and never changes. Whoever hears it here and elsewhere knows that it is the same."
        sight.addressKind == AddressKind.STATIC -> "Yes, for a while: its address stays the same, at least until it is switched off."
        sight.addressKind == AddressKind.CHANGING -> "Not by its address, which changes every few minutes."
        sight.addressKind == AddressKind.THROWAWAY -> "Not by its address, which is only used for a short time."
        else -> "Android does not say what kind of address it has."
    }
    return if (sight.name == null) address else "$address It also says its name, which may be enough to know it again."
}

@Composable
private fun SignalGraph(history: List<Int?>, slots: Int) = Canvas(Modifier.fillMaxWidth().height(72.dp).semantics { contentDescription = "Signal over time" }) {
    drawRect(Metro.Bar)
    val step = size.width / slots
    val start = slots - history.size
    history.forEachIndexed { i, level ->
        if (level == null) return@forEachIndexed
        val height = size.height * ((level + 105) / 70f).coerceIn(0.04f, 1f)
        drawRect(Metro.Cobalt, Offset((start + i) * step, size.height - height), Size(step * 0.8f, height))
    }
}
