package uk.co.ekult.around

import android.content.Context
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TILES = 3
private const val TURN_MS = 260

val Grade.color get() = when (this) {
    Grade.COMMON -> Metro.Steel
    Grade.UNCOMMON -> Accent.EMERALD.color
    Grade.RARE -> Metro.Cobalt
    Grade.VERY_RARE -> Accent.VIOLET.color
    Grade.LEGENDARY -> Metro.Amber
}
val Grade.ink get() = if (this == Grade.LEGENDARY) Color.Black else Color.White

private enum class Look { CAUGHT, SEEN, MISSING }

private fun Album.lookOf(one: Species) = if (isCaught(one)) Look.CAUGHT else if (isSeen(one)) Look.SEEN else Look.MISSING

/** The line drawing of a type, as large as its place. */
@Composable
fun Picture(one: Species, color: Color, modifier: Modifier) {
    val path = remember(one) { PathParser().parsePathString(pictureOf(one)).toPath() }
    Canvas(modifier) {
        scale(size.width / 24, size.height / 24, Offset.Zero) {
            drawPath(path, color, style = Stroke(1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Its colour and the number of squares tell how rare it is, its picture what kind of thing. One that is missing shows only its outline.
 * [times]: how often it was met; 0 is not shown. */
@Composable
private fun SpeciesTile(one: Species, look: Look, modifier: Modifier, times: Int = 0, onClick: () -> Unit) {
    val ink = when (look) {
        Look.CAUGHT -> one.grade.ink
        Look.SEEN -> Metro.Ink
        Look.MISSING -> Metro.Muted
    }
    val says = when (look) {
        Look.CAUGHT -> "${one.name}, ${one.grade.label}, caught"
        Look.SEEN -> "${one.name}, ${one.grade.label}, only seen"
        Look.MISSING -> "not found yet, ${one.grade.label}"
    } + if (times > 0) ", found ${if (times == 1) "once" else "$times times"}" else ""
    Column(
        modifier.aspectRatio(1f).tap(onClick = onClick)
            .then(if (look == Look.SEEN) Modifier.border(3.dp, one.grade.color) else Modifier.background(if (look == Look.CAUGHT) one.grade.color else Metro.Bar))
            .padding(10.dp).clearAndSetSemantics { contentDescription = says },
        Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(one.grade.ordinal + 1) { Box(Modifier.size(7.dp).background(if (look == Look.CAUGHT) ink else one.grade.color)) }
                }
                if (times > 0) Text("×$times", color = ink, fontSize = 18.sp, lineHeight = 22.sp)
            }
            Picture(one, if (look == Look.MISSING) Metro.Faint else ink, Modifier.size(44.dp))
        }
        if (look == Look.MISSING) Text("?", color = ink, fontSize = 36.sp, lineHeight = 38.sp)
        else Column {
            val label = labelOf(one)
            label.brand?.let { Text(it, color = ink, fontSize = 17.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Text(label.thing, color = ink, fontSize = 14.sp, lineHeight = 16.sp, maxLines = if (label.brand == null) 3 else 2, overflow = TextOverflow.Ellipsis)
        }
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

@Composable
fun CaughtTiles(list: List<Species>, album: Album, onType: (Species) -> Unit) =
    TileGrid(list) { _, one, modifier -> SpeciesTile(one, Look.CAUGHT, modifier, album.of(one).size) { onType(one) } }

/** Older scans are still being read. */
@Composable
fun ReadingNote() {
    val reading by Collection.reading.collectAsStateWithLifecycle()
    if (reading > 0) Small("Reading $reading older scans. The numbers still grow.", Metro.Strong)
}

/** The rank and what to look for, and what was found for the first time, walk by walk. */
@Composable
fun NewScreen(album: Album, walks: List<Walk>, bar: @Composable () -> Unit, onDiary: () -> Unit, onMedals: () -> Unit, onBusy: () -> Unit, onNames: () -> Unit, onWalk: (Long) -> Unit, onScan: (Long) -> Unit, onType: (Species) -> Unit) = Page(bar) {
    Title("new")
    ReadingNote()
    val outings = remember(album, walks) { outingsOf(album, walks) }
    RankBlock(album)
    DiaryRow(album, onDiary)
    val medals = remember(album, outings) { medalsOf(album, outings, System.currentTimeMillis()) }
    val last = medals.filter { it.at != null }.maxByOrNull { it.at!! }
    OpenRow("medals: ${medals.count { it.at != null }} of ${medals.size}", listOf(Say(last?.let { "the last one: ${it.name}" } ?: "the first one is waiting", quiet = true)), onClick = onMedals)
    BusyRow(album, onBusy)
    NamesRow(onNames)
    WantedBlock(album, onType)
    Heading("first finds")
    if (outings.isEmpty()) {
        Body("Nothing yet. Switch on the walk on the first page and go out: what you meet for the first time is shown here.")
        return@Page
    }
    Small("What you caught for the first time, and when. Types that were only seen are in the findings. ×3: found three times until now.")
    var all by rememberSaveable { mutableStateOf(false) }
    outings.take(if (all) outings.size else FEW_OUTINGS).forEachIndexed { i, one -> key(one.trip, one.at) { OutingBlock(one, album, i == 0, onWalk, onScan, onType) } }
    if (!all && outings.size > FEW_OUTINGS) SmallButton("Show all ${outings.size}") { all = true }
}

/** The tiles of the [newest] turn over, one after the other. */
@Composable
private fun OutingBlock(one: Outing, album: Album, newest: Boolean, onWalk: (Long) -> Unit, onScan: (Long) -> Unit, onType: (Species) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val fresh = one.fresh
    val amount = if (fresh.isEmpty()) "nothing new" else "${fresh.size} new, +${pointsOf(fresh)} points"
    val date = Kept(one.at, 0, 0).whenText
    val best = one.best?.let { Say("the rarest: ${it.name}, ${it.grade.label}", quiet = true) }
    when (one.trip) {
        Trip.WALK -> OpenRow("walk: $amount", listOfNotNull(Say("$date, ${metresText(one.metres)}" + if (one.goesOn) ", goes on" else ""), best)) { onWalk(one.at) }
        Trip.SCAN -> OpenRow("10 minutes: $amount", listOfNotNull(Say(date), best)) { onScan(one.at) }
        Trip.DAY -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("history: $amount", fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Light)
            Text("in the short scans of a day, from $date", fontSize = 18.sp, lineHeight = 24.sp)
            best?.let { Small(it.short) }
        }
    }
    if (fresh.isEmpty()) return@Column
    if (newest) TurningTiles(fresh, album, one.at, onType)
    else TileGrid(fresh) { _, each, modifier -> SpeciesTile(each, Look.CAUGHT, modifier, album.of(each).size) { onType(each) } }
}

/** All there is to find. */
@Composable
fun FindingsScreen(album: Album, bar: @Composable () -> Unit, onOpen: (Species) -> Unit) = Page(bar) {
    var byGrade by rememberSaveable { mutableStateOf(false) }
    Title("findings")
    ReadingNote()
    Body("${album.caught.size} of ${SPECIES.size} types caught" + if (album.onlySeen.isEmpty()) "." else ", ${album.onlySeen.size} only seen.")
    Small("Every scan looks for them. A filled tile is certain. One with only a frame was seen: a single sign, and it may be wrong. More squares are rarer. Going closer changes nothing.")
    Small("×3: found three times. Each 10-minute scan counts once, and each day of the history. How many things they were cannot be told, as many change their address.")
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
        TileGrid(list) { _, one, modifier -> SpeciesTile(one, album.lookOf(one), modifier, album.of(one).size) { onOpen(one) } }
    }
}

/** One type: where it was found, and everything that was recorded about it in the chosen scan. */
@Composable
fun SpeciesScreen(one: Species, album: Album, from: String, onBack: () -> Unit, onOpen: (Long, String) -> Unit) = Page {
    val context = LocalContext.current
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val look = album.lookOf(one)
    val found = remember(album, one) { album.of(one) }
    Crumbs(from to onBack)
    val wanted = remember(album, one) { wantedAt(System.currentTimeMillis(), album).any { it.species == one } }
    Title(if (look == Look.MISSING && !wanted) "not found yet" else one.name)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Picture(one, if (look == Look.MISSING) Metro.Faint else Metro.Ink, Modifier.size(64.dp))
        Text("${one.grade.label}, ${one.family.label}, ${one.grade.points} points", color = Metro.Strong, fontSize = 22.sp)
    }
    if (look == Look.MISSING) Small("A hint:")
    Body(one.about)
    when (look) {
        Look.CAUGHT -> album.firstOf(one)?.let { Body("Caught first on ${it.whenText}, and met ${times(found)}.") }
        Look.SEEN -> Body("Only seen, ${times(found)}: one sign speaks for it, such as the number of its maker. Others sometimes use such a number too, so it is not certain.")
        Look.MISSING -> Unit
    }
    // The name of one that is wanted is known already.
    if (look != Look.MISSING || wanted) SearchBlock(one.search)
    if (found.isEmpty()) return@Page
    var chosen by rememberSaveable { mutableStateOf(found.first().at) }
    var all by rememberSaveable { mutableStateOf(false) }
    val meeting = found.find { it.at == chosen } ?: found.first()
    Heading("where and when")
    // The same numbers on the map and in the list.
    val places = remember(found) { found.mapIndexedNotNull { i, one -> one.place?.let { Mark(one.at, "${i + 1}", it) } } }
    PlacesMap(places, meeting.at, hidden)
    Column {
        found.take(if (all) found.size else FEW_ROWS).forEachIndexed { i, each ->
            val place = if (hidden) "" else each.place?.let { ", ${if (it.about) "about " else ""}${it.text}, within ${it.accuracy} m" } ?: ", no position"
            Column {
                RadioRow("${i + 1}: ${each.whenText}", each.at == meeting.at) { chosen = each.at }
                Small("${addresses(each.count)}${if (each.short) ", in ${scans(each.scans)} of that day" else ""}${if (each.sure) "" else ", only seen"}$place")
            }
        }
    }
    if (!all && found.size > FEW_ROWS) SmallButton("Show all ${found.size}") { all = true }

    // Null while it is read, empty if the scan is gone.
    val around by produceState<Around?>(null, meeting.at, hidden) {
        value = null
        value = withContext(Dispatchers.IO) { Recordings.read(context, meeting.at, log = false) ?: History.read(context, meeting.at, log = false) }?.let { Scanner.explain(context, it, hidden) } ?: Around(recorded = true)
    }
    val whole = around
    val find = whole?.finds?.find { it.species.id == one.id }
    Heading("recorded on ${meeting.whenText}")
    when {
        whole == null -> Small("Reading…")
        whole.at == 0L -> Small("This scan is not there any more. Only what is above was kept.")
        find == null -> Small("It is not in this scan any more, since the rules were changed.")
        else -> FoundDetails(find, whole) { onOpen(meeting.at, it) }
    }
}

fun scans(count: Int) = if (count == 1) "1 scan" else "$count scans"
private fun times(found: List<Meeting>): String {
    val long = found.count { !it.short }
    val days = found.count { it.short }
    return listOfNotNull("in ${scans(long)}".takeIf { long > 0 }, "on $days ${if (days == 1) "day" else "days"} of the history".takeIf { days > 0 }).joinToString(" and ")
}

/** Only words of the app's own list, the name of a company, or a model, which is shown before: never all that a device says. */
fun google(context: Context, words: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.google.com/search?q=${Uri.encode(words)}".toUri())) }
}

@Composable
fun SearchBlock(words: String) {
    val context = LocalContext.current
    SmallButton("Search on Google") { google(context, words) }
    Small("It opens your browser, and Google sees only these words: $words")
}

/** What can be searched for a device without telling which one it is: its model, its type, or else its maker. Null if nothing is known. */
fun searchOf(sight: Sight, around: Around, hidden: Boolean): String? {
    val type = around.finds.filter { sight.id in it.sights }.maxByOrNull { it.sure }?.species
        ?: SPECIES.maxByOrNull { it.signs(sight, null) }?.takeIf { it.signs(sight, null) >= 2 }
    return type?.let { (if (hidden) null else it.modelIn(sight.name)) ?: it.search } ?: sight.meaning.maker?.let { "$it bluetooth" }
}

/** The same for a Wi-Fi box. Without the maker of its radio, which is looked up apart. */
fun searchOf(router: Router, around: Around, hidden: Boolean): String? =
    (if (hidden) null else router.box?.let { listOfNotNull(it.maker, it.model).distinct().joinToString(" ") }?.ifEmpty { null })
        ?: around.finds.filter { find -> router.points.any { it.bssid in find.points } }.maxByOrNull { it.species.grade }?.species?.search

@Composable
private fun ModelSearch(model: String) {
    val context = LocalContext.current
    SmallButton("Search for its model") { google(context, model) }
    Small("Google sees only these words: $model")
}

private fun addresses(count: Int) = if (count == 1) "1 address" else "$count addresses"

@Composable
fun AllTimeScreen(album: Album) = Page {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sure by rememberSaveable { mutableStateOf(false) }
    val hauls = album.hauls
    Title("all time")
    if (hauls.isEmpty() && album.shortScans == 0) {
        Body("Nothing yet: the first walk starts it.")
        return@Page
    }
    val minutes = hauls.sumOf { it.length } / 60_000 + album.shortScans * SNAP_MS / 60_000
    Body("Your phone has listened for ${timeText(minutes)} in ${hauls.size + album.shortScans} scans.")
    Pair2(
        { Tile("10-minute scans", "${hauls.size}", it, detail = "${hauls.sumOf { one -> one.length } / 60_000} min") },
        { Tile("short scans", "${album.shortScans}", it, detail = "on ${album.days.size} ${if (album.days.size == 1) "day" else "days"}") },
    )
    Pair2(
        { Tile("walked", metresText(hauls.sumOf { one -> one.walked }), it, Accent.EMERALD.color, detail = "while listening") },
        { Tile("rode", metresText(hauls.sumOf { one -> one.rode }), it, Accent.EMERALD.color, detail = "while listening") },
    )
    Pair2(
        { Tile("Bluetooth", countText(hauls.sumOf { one -> one.addresses }), it, Metro.Steel, detail = "addresses in the 10-minute scans") },
        { Tile("Wi-Fi", countText(hauls.sumOf { one -> one.points }), it, Metro.Steel, detail = "access points in the 10-minute scans") },
    )
    Small("Added up scan by scan: what was heard in two scans counts twice, and a phone that changes its address too.")

    Heading("new types, scan by scan")
    val growth = album.growth
    Columns(growth.map { it.toDouble() }, { i -> "${hauls[i].whenText}: ${growth[i]} types, ${album.newIn(hauls[i].at).size} of them new" }, "types caught after each scan", newest = true)
    Small("Each bar is a 10-minute scan, as tall as what was caught until then. When it stays flat, go somewhere else.")
    val all = album.outThere
    if (all == null) Small("From 5 scans on, it can be estimated how many types are still out there.")
    else {
        Body(if (all > album.caught.size) "Where you go there may be about $all types of this list, ${all - album.caught.size} of them not caught yet." else "You have probably caught all there is where you go.")
        Small("Biologists count species like this: if many were met only once, many more are hiding. It is a rough guess.")
    }

    Heading("records")
    album.busiest.firstOrNull()?.let { Record("most at once: ${it.crowd!!.devices} devices", it) }
    hauls.maxByOrNull { it.points }?.let { Record("most access points: ${it.points}", it) }
    hauls.maxByOrNull { album.newIn(it.at).size }?.let { Record("most new types: ${album.newIn(it.at).size}", it) }
    val walks by Walks.all.collectAsStateWithLifecycle()
    // All scans of a walk are one.
    val ways = remember(hauls, walks) {
        val walkOf = walks.flatMap { walk -> walk.parts.map { it to walk.at } }.toMap()
        hauls.groupBy { walkOf[it.at] ?: it.at }.values.toList()
    }
    ways.maxByOrNull { way -> way.sumOf { it.walked } }?.let { way ->
        val walked = way.sumOf { it.walked }
        if (walked > 0) Record("longest walk: ${metresText(walked)}", way.first())
    }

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
    Small("Types, totals and the places where you heard them, only on this phone. Erasing it does not erase the scans. All of it goes if you remove the app.")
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
        TurningTiles(fresh, album, recording.at) { open("find ${it.id}") }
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

/** They turn only once for each outing ([at]). */
@Composable
private fun TurningTiles(list: List<Species>, album: Album, at: Long, onOpen: (Species) -> Unit) {
    var turned by rememberSaveable(at) { mutableIntStateOf(0) }
    LaunchedEffect(list) {
        while (turned < list.size) {
            delay(if (turned == list.lastIndex) 900 else 350)
            turned++
        }
    }
    TileGrid(list) { i, one, modifier -> TurningTile(one, i < turned, modifier, album.of(one).size) { onOpen(one) } }
}

@Composable
private fun TurningTile(one: Species, turned: Boolean, modifier: Modifier, times: Int, onClick: () -> Unit) {
    val turn = remember { Animatable(if (turned) 1f else 0f) }
    LaunchedEffect(turned) { if (turned) turn.animateTo(1f, tween(TURN_MS)) }
    val open = turn.value >= 0.5f
    SpeciesTile(one, if (open) Look.CAUGHT else Look.MISSING, modifier.graphicsLayer {
        rotationY = if (turn.value < 0.5f) turn.value * 180 else (turn.value - 1) * 180
        cameraDistance = 14f * density
    }, if (open) times else 0, onClick)
}

@Composable
private fun FindRow(find: Find, open: (String) -> Unit) {
    val count = find.sights.size + find.points.size
    OpenRow(find.species.name, listOf(Say("${find.species.grade.label}, ${addresses(count)}", quiet = true))) { open("find ${find.species.id}") }
}

/** What in a scan was taken for it. */
@Composable
fun FindScreen(id: String, around: Around, album: Album, at: Long?, open: (String) -> Unit) = Page {
    val find = around.finds.find { it.species.id == id }
    Title(find?.species?.name ?: speciesOf(id)?.name ?: "gone")
    if (find == null) {
        Body(if (around.at == 0L) "Reading…" else "It is not in this scan.")
        return@Page
    }
    Body(find.species.about)
    if (!find.sure) Small("Only one sign speaks for it, so it may be something else.")
    SearchBlock(find.species.search)
    OpenRow("in the collection", listOf(Say("when and where it was found", quiet = true))) { open("species $id") }
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val place = find.place ?: remember(album, at) { album.of(find.species).find { it.at == at }?.place }
    place?.let { PlacesMap(listOf(Mark(0, "", it)), 0, hidden) }
    FoundDetails(find, around, open)
}

/** Everything about the one heard best, and the way to the others. */
@Composable
private fun FoundDetails(find: Find, around: Around, open: (String) -> Unit) {
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val sights = remember(around, find) { find.sights.toHashSet().let { ids -> around.sights.filter { it.id in ids } }.sortedByDescending { it.level } }
    val boxes = remember(around) { routersOf(around.points) }
    val routers = remember(boxes, find) { find.points.toHashSet().let { ids -> boxes.filter { box -> box.points.any { it.bssid in ids } } } }
    val count = sights.size + routers.size
    if (count > 1) Small("There are $count of them. This is the one heard best; the others are at the end.")
    val best = sights.firstOrNull()
    val box = routers.firstOrNull()
    if (best != null) {
        Body(best.title)
        if (best.name != null) Body(best.meaning.title)
        if (!hidden) find.species.modelIn(best.name)?.let { ModelSearch(it) }
        DeviceDetails(best, around)
    } else if (box != null) {
        Body(nameOf(box))
        if (!hidden) box.box?.let { listOfNotNull(it.maker, it.model).distinct().joinToString(" ") }?.ifEmpty { null }?.let { ModelSearch(it) }
        RouterDetails(box, around, boxes)
    }
    if (count < 2) return
    Heading("the others")
    val moreSights = sights.drop(1)
    val moreBoxes = if (best == null) routers.drop(1) else routers
    moreSights.take(MOST_ROWS).forEach { sight -> SightRow(sight, around.at) { open("device ${sight.id}") } }
    moreBoxes.take(MOST_ROWS).forEach { one -> RouterRow(one, around, boxes) { open("router ${one.id}") } }
    val left = (moreSights.size - MOST_ROWS).coerceAtLeast(0) + (moreBoxes.size - MOST_ROWS).coerceAtLeast(0)
    if (left > 0) Small("and $left more, heard less well")
}

private const val MOST_ROWS = 40
private const val FEW_ROWS = 6
private const val FEW_OUTINGS = 12
