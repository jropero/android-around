package uk.co.ekult.around

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TILES = 3
private const val TURN_MS = 260

private val Grade.color get() = when (this) {
    Grade.COMMON -> Metro.Steel
    Grade.UNCOMMON -> Accent.EMERALD.color
    Grade.RARE -> Metro.Cobalt
    Grade.VERY_RARE -> Accent.VIOLET.color
    Grade.LEGENDARY -> Metro.Amber
}
private val Grade.ink get() = if (this == Grade.LEGENDARY) Color.Black else Color.White

private enum class Look { CAUGHT, SEEN, MISSING }

private fun Album.lookOf(one: Species) = if (isCaught(one)) Look.CAUGHT else if (isSeen(one)) Look.SEEN else Look.MISSING

/** Its colour and the number of squares tell how rare it is. */
@Composable
private fun SpeciesTile(one: Species, look: Look, modifier: Modifier, onClick: () -> Unit) {
    val ink = when (look) {
        Look.CAUGHT -> one.grade.ink
        Look.SEEN -> Metro.Ink
        Look.MISSING -> Metro.Muted
    }
    val says = when (look) {
        Look.CAUGHT -> "${one.name}, ${one.grade.label}, caught"
        Look.SEEN -> "${one.name}, ${one.grade.label}, only seen"
        Look.MISSING -> "not found yet, ${one.grade.label}"
    }
    Column(
        modifier.aspectRatio(1f).tap(onClick = onClick)
            .then(if (look == Look.SEEN) Modifier.border(3.dp, one.grade.color) else Modifier.background(if (look == Look.CAUGHT) one.grade.color else Metro.Bar))
            .padding(10.dp).clearAndSetSemantics { contentDescription = says },
        Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(one.grade.ordinal + 1) { Box(Modifier.size(7.dp).background(if (look == Look.CAUGHT) ink else one.grade.color)) }
        }
        if (look == Look.MISSING) Text("?", color = ink, fontSize = 36.sp, lineHeight = 38.sp)
        else Text(one.name, color = ink, fontSize = 15.sp, lineHeight = 18.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TileGrid(list: List<Species>, tile: @Composable (Int, Species, Modifier) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    list.withIndex().chunked(TILES).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            row.forEach { (i, one) -> tile(i, one, Modifier.weight(1f)) }
            repeat(TILES - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** All there is to find. */
@Composable
fun AlbumScreen(album: Album, onAllTime: () -> Unit, onLast: (Haul) -> Unit, onOpen: (Species) -> Unit) = Page {
    var byGrade by rememberSaveable { mutableStateOf(false) }
    Title("collection")
    Body("${album.caught.size} of ${SPECIES.size} types caught" + if (album.onlySeen.isEmpty()) "." else ", ${album.onlySeen.size} only seen.")
    Small("Every 10-minute scan looks for them. A filled tile is certain. One with only a frame was seen: a single sign, and it may be wrong. More squares are rarer. Going closer changes nothing.")
    album.hauls.lastOrNull()?.let { last ->
        OpenRow("the last scan", listOf(Say("${last.whenText}, new: ${freshText(album.newIn(last.at))}"))) { onLast(last) }
        OpenRow("all time", listOf(Say("records, and what is still out there", quiet = true)), onClick = onAllTime)
    }
    Column {
        RadioRow("by set", !byGrade) { byGrade = false }
        RadioRow("by rarity", byGrade) { byGrade = true }
    }
    val groups = remember(byGrade) {
        if (byGrade) Grade.entries.reversed().map { grade -> grade.label to SPECIES.filter { it.grade == grade } }
        else Family.entries.map { family -> family.label to SPECIES.filter { it.family == family }.sortedBy { it.grade } }
    }
    groups.forEach { (label, list) ->
        Heading("$label: ${list.count(album::isCaught)} of ${list.size}")
        TileGrid(list) { _, one, modifier -> SpeciesTile(one, album.lookOf(one), modifier) { onOpen(one) } }
    }
}

@Composable
fun SpeciesScreen(one: Species, album: Album, from: String, onBack: () -> Unit) = Page {
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val look = album.lookOf(one)
    val found = remember(album, one) { album.of(one) }
    Crumbs(from to onBack)
    Title(if (look == Look.MISSING) "not found yet" else one.name)
    Text("${one.grade.label}, ${one.family.label}", color = Metro.Strong, fontSize = 22.sp)
    if (look == Look.MISSING) Small("A hint:")
    Body(one.about)
    when (look) {
        Look.CAUGHT -> album.firstOf(one)?.let { Body("Caught first on ${it.whenText}, and met in ${scans(found.size)}.") }
        Look.SEEN -> Body("Only seen, in ${scans(found.size)}: one sign speaks for it, such as the number of its maker. Others sometimes use such a number too, so it is not certain.")
        Look.MISSING -> Unit
    }
    if (found.isNotEmpty()) {
        Heading("where")
        if (hidden) Small("Hidden, because names are hidden.")
        else {
            Small("Where your phone heard it best. The thing itself can be tens of metres away, and may have moved on. A tap gives the place to your map app, which may use the internet.")
            found.forEach { (haul, catch) -> PlaceRow(one, haul, catch) }
        }
    }
}

private fun scans(count: Int) = if (count == 1) "1 scan" else "$count scans"

@Composable
private fun PlaceRow(one: Species, haul: Haul, catch: Catch) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val sure = if (catch.sure) "" else ", only seen"
    val place = catch.place
    if (place == null) {
        Column { Text(haul.whenText, fontSize = 20.sp); Small("no position$sure") }
        return
    }
    val at = "%.5f,%.5f".format(Locale.ROOT, place.lat, place.lon)
    OpenRow(haul.whenText, listOfNotNull(Say("$at, within ${place.accuracy} m$sure", quiet = true), Say("No map app took it.").takeIf { failed })) {
        failed = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at(${Uri.encode(one.name)})"))) }.isFailure
    }
}

@Composable
fun AllTimeScreen(album: Album) = Page {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sure by rememberSaveable { mutableStateOf(false) }
    val hauls = album.hauls
    Title("all time")
    if (hauls.isEmpty()) {
        Body("Nothing yet: the first 10-minute scan starts it.")
        return@Page
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile("scans", "${hauls.size}", Modifier.weight(1f), detail = "${hauls.sumOf { it.length } / 60_000} min")
        Tile("walked", metresText(hauls.sumOf { it.walked }), Modifier.weight(1f), Accent.EMERALD.color, detail = hauls.sumOf { it.rode }.takeIf { it > 0 }?.let { "rode ${metresText(it)}" } ?: "on foot")
    }

    Heading("new types, scan by scan")
    GrowthGraph(album.growth)
    Small("Each bar is a scan, as tall as what was caught until then: ${album.caught.size} now. When it stays flat, go somewhere else.")
    val all = album.outThere
    if (all == null) Small("From 5 scans on, it can be estimated how many types are still out there.")
    else {
        Body(if (all > album.caught.size) "Where you go there may be about $all types of this list, ${all - album.caught.size} of them not caught yet." else "You have probably caught all there is where you go.")
        Small("Biologists count species like this: if many were met only once, many more are hiding. It is a rough guess.")
    }

    Heading("records")
    hauls.filter { it.most != null }.maxByOrNull { it.most!! }?.let { Record("most at once: ${it.most} addresses", it) }
    hauls.maxByOrNull { it.points }?.let { Record("most access points: ${it.points}", it) }
    hauls.maxByOrNull { album.newIn(it.at).size }?.let { Record("most new types: ${album.newIn(it.at).size}", it) }
    hauls.maxByOrNull { it.walked }?.takeIf { it.walked > 0 }?.let { Record("longest walk: ${metresText(it.walked)}", it) }

    Heading("how rare they are")
    Grade.entries.reversed().forEach { grade ->
        val list = SPECIES.filter { it.grade == grade }
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(16.dp).background(grade.color))
            Text(grade.label, Modifier.weight(1f), fontSize = 20.sp)
            Text("${list.count(album::isCaught)} of ${list.size}", fontSize = 20.sp, color = Metro.Muted)
        }
    }

    Heading("kept for good")
    Small("Types, totals and the places where you heard them, only on this phone. Scans are deleted after $KEEP_WEEKS weeks, this is not. It goes if you remove the app.")
    SmallButton(if (sure) "Tap again to erase everything, for good" else "Erase the collection") {
        if (sure) scope.launch { withContext(Dispatchers.IO) { Collection.erase(context) } }
        sure = !sure
    }
    if (sure) SmallButton("Keep it") { sure = false }
}

@Composable
private fun Record(text: String, haul: Haul) = Column {
    Text(text, fontSize = 20.sp)
    Small(haul.whenText)
}

@Composable
private fun GrowthGraph(growth: List<Int>) = Canvas(Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = "Types caught after each scan: ${growth.joinToString()}" }) {
    drawRect(Metro.Bar)
    val step = size.width / growth.size.coerceAtLeast(10)
    val most = (growth.maxOrNull() ?: 0).coerceAtLeast(1)
    growth.forEachIndexed { i, count ->
        val height = size.height * count / most
        drawRect(Metro.Cobalt, Offset(i * step, size.height - height), Size((step * 0.86f).coerceAtLeast(1f), height))
    }
}

/** A scan told in a few lines. What is new turns over, one after the other, the rarest last. */
@Composable
fun ReportScreen(around: Around, recording: Kept?, album: Album, open: (String) -> Unit) = Page {
    Title("report")
    if (recording == null) {
        Body("This scan is not there any more.")
        return@Page
    }
    Small("${recording.whenText}, ${span(recording.length)}")
    if (around.at == 0L) {
        Body(around.problems.firstOrNull() ?: "Reading…")
        return@Page
    }
    val fresh = remember(album, recording.at) { album.newIn(recording.at) }
    if (fresh.isNotEmpty()) {
        Heading("new in your collection: ${fresh.size}")
        var turned by rememberSaveable(recording.at) { mutableIntStateOf(0) }
        LaunchedEffect(fresh) {
            while (turned < fresh.size) {
                delay(if (turned == fresh.lastIndex) 900 else 350)
                turned++
            }
        }
        TileGrid(fresh) { i, one, modifier -> TurningTile(one, i < turned, modifier) { open("find ${one.id}") } }
    }
    val finds = remember(around) { around.finds.sortedWith(compareBy({ !it.sure }, { -it.species.grade.ordinal })) }
    val rare = finds.filter { it.sure && it.species.grade >= Grade.RARE }
    val seen = finds.filter { !it.sure && it.species.grade >= Grade.RARE }
    Heading("the rarest")
    if (rare.isEmpty()) Body("Nothing rare this time that is certain.")
    rare.forEach { FindRow(it, open) }
    if (seen.isNotEmpty()) {
        Heading("perhaps")
        Small("Only one sign speaks for each of these.")
        seen.forEach { FindRow(it, open) }
    }
    Heading("the scan")
    factsOf(around).forEach { line ->
        val page = line.page
        if (page != null) OpenRow(line.text, listOfNotNull(line.detail?.let { Say(it, quiet = true) })) { open(page) }
        else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Body(line.text); line.detail?.let { Small(it) } }
    }
    val usual = finds.filter { it.sure && it.species.grade < Grade.RARE }
    if (usual.isNotEmpty()) {
        Heading("also there")
        usual.forEach { FindRow(it, open) }
    }
}

@Composable
private fun TurningTile(one: Species, turned: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val turn = remember { Animatable(if (turned) 1f else 0f) }
    LaunchedEffect(turned) { if (turned) turn.animateTo(1f, tween(TURN_MS)) }
    val open = turn.value >= 0.5f
    SpeciesTile(one, if (open) Look.CAUGHT else Look.MISSING, modifier.graphicsLayer {
        rotationY = if (turn.value < 0.5f) turn.value * 180 else (turn.value - 1) * 180
        cameraDistance = 14f * density
    }, onClick)
}

@Composable
private fun FindRow(find: Find, open: (String) -> Unit) {
    val count = find.sights.size + find.points.size
    OpenRow(find.species.name, listOf(Say("${find.species.grade.label}, ${if (count == 1) "1 address" else "$count addresses"}", quiet = true))) { open("find ${find.species.id}") }
}

/** What in a scan was taken for it. */
@Composable
fun FindScreen(id: String, around: Around, open: (String) -> Unit) = Page {
    val find = around.finds.find { it.species.id == id }
    Title(find?.species?.name ?: speciesOf(id)?.name ?: "gone")
    if (find == null) {
        Body(if (around.at == 0L) "Reading…" else "It is not in this scan.")
        return@Page
    }
    Body(find.species.about)
    if (!find.sure) Small("Only one sign speaks for it, so it may be something else.")
    OpenRow("in the collection", listOf(Say("when and where it was found", quiet = true))) { open("species $id") }
    val sights = remember(around, find) { find.sights.toHashSet().let { ids -> around.sights.filter { it.id in ids } }.sortedByDescending { it.level } }
    val routers = remember(around, find) { find.points.toHashSet().let { ids -> if (ids.isEmpty()) emptyList() else routersOf(around.points).filter { box -> box.points.any { it.bssid in ids } } } }
    Heading("heard in this scan")
    (sights.take(MOST_ROWS)).forEach { sight -> SightRow(sight, around.at) { open("device ${sight.id}") } }
    if (sights.size > MOST_ROWS) Small("and ${sights.size - MOST_ROWS} more, heard less well")
    routers.take(MOST_ROWS).forEach { box -> OpenRow(nameOf(box), listOf(Say(nearness(box.nearest.level), quiet = true))) { open("router ${box.id}") } }
    if (routers.size > MOST_ROWS) Small("and ${routers.size - MOST_ROWS} more, heard less well")
}

private const val MOST_ROWS = 40
