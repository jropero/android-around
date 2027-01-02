package uk.co.ekult.around

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
private const val MOVE_MS = 240
/** From more than so many on, the dots of the street are smaller. */
private const val PACKED = 150

internal enum class Dot(val label: String, val kinds: Set<Kind>) {
    TAGS("tags", setOf(Kind.LOST, Kind.FINDABLE)),
    PEOPLE("carried", setOf(Kind.APPLE, Kind.PHONE, Kind.AUDIO, Kind.WEARABLE)),
    FIXED("things", setOf(Kind.DRONE, Kind.COMPUTER, Kind.SCREEN, Kind.HOME, Kind.BEACON, Kind.INPUT, Kind.MACHINE)),
    REST("unknown", setOf(Kind.MAKER, Kind.SILENT)),
    /** No Bluetooth: the boxes of the Wi-Fi network in use, as squares. */
    OWN("my network", emptySet());

    val color get() = when (this) {
        TAGS -> Metro.Amber
        PEOPLE -> Accent.CYAN.color
        FIXED -> Accent.GREEN.color
        REST -> Metro.Faint
        OWN -> Accent.MAGENTA.color
    }

    companion object {
        fun of(sight: Sight) = entries.first { sight.meaning.kind in it.kinds }
    }
}

fun colorOf(sight: Sight) = Dot.of(sight).color

/** Another of its points can be the nearest one at any time: the mark must not jump for that. */
private val Router.mark get() = "box " + points.minOf { it.bssid }

/** A change from what was there before to what is there now. */
private class Move(val before: Map<String, Sight>, val now: List<Sight>, val from: Map<String, BlipAt>, val to: Map<String, BlipAt>) {
    val progress = Animatable(0f)
}

/** [moment]: when it was, if not now. [place]: where, if that is to be shown. */
@Composable
fun RadarScreen(
    around: Around, moment: String? = null, place: Mark? = null, hidden: Boolean = false, onPlay: (() -> Unit)? = null,
    onRouter: (String) -> Unit, onOpen: (String) -> Unit,
) {
    // Only these, in the radar and in the list; without a choice, all.
    var only by rememberSaveable { mutableStateOf<Dot?>(null) }
    val shown = remember(around.sights, only) { around.sights.filter { only == null || Dot.of(it) == only } }
    val own = remember(around.points) { ownOf(around.points) }
    val boxes = if (only == null || only == Dot.OWN) own else emptyList()
    val sights = remember(shown) { byDistance(shown) }
    // Chosen once by how many there are, then only by a tap: it must not change while one looks at it.
    var street by rememberSaveable { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(around.sights.isEmpty()) { if (street == null && around.sights.isNotEmpty()) street = around.sights.size > CROWD }
    val rare = remember(shown, around.rare) {
        shown.mapNotNull { sight -> around.rare[sight.id]?.let { sight to it } }.sortedWith(compareBy({ -it.second.grade.ordinal }, { -it.first.level }, { it.first.id }))
    }
    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding(), contentPadding = PaddingValues(GUTTER, 16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Title("radar")
                moment?.let { Small("$it, ${around.sights.size} devices", Metro.Ink) }
                Radar(around, shown, own, boxes, street == true, { street = it }, only, { only = it }, onRouter, onOpen)
                if (onPlay != null) OpenRow("play this scan", listOf(Say("from this moment on", quiet = true)), onClick = onPlay)
            }
        }
        // Before the lists: with hundreds of devices nobody would find it at the end.
        if (place != null) {
            item(key = "map") {
                Column(Modifier.padding(top = 18.dp), Arrangement.spacedBy(12.dp)) {
                    Heading("where it was")
                    PlacesMap(listOf(place), place.key, hidden, "Where your phone was.")
                }
            }
        }
        // Also those that the radar does not show now, as they are not among the nearest.
        if (rare.isNotEmpty()) {
            item { Box(Modifier.padding(top = 18.dp)) { Heading("not so common") } }
            items(rare, { "rare " + it.first.id }) { (sight, type) -> RareLine(sight, type) { onOpen(sight.id) } }
        }
        if (boxes.isNotEmpty()) {
            item { Box(Modifier.padding(top = 18.dp)) { Heading("my network") } }
            items(boxes, { it.mark }) { box -> BoxLine(box) { onRouter(box.id) } }
        }
        if (only != Dot.OWN) item { Box(Modifier.padding(top = 18.dp)) { Heading(only?.let { "${it.label}, nearest first" } ?: "nearest first") } }
        if (sights.isEmpty() && only != null && only != Dot.OWN) item { Small(if (around.recorded) "None was heard." else "None is heard now.") }
        items(sights, { it.id }) { sight -> DeviceLine(sight) { onOpen(sight.id) } }
    }
}

/** By what the line says, so that the order never contradicts it; equal ones keep their places. */
internal fun byDistance(sights: List<Sight>) =
    sights.sortedWith(compareBy({ roughMetres(it.level).last }, { -((it.level + 200) / 5) }, { it.first }, { it.id }))

/** Without those that only say that their owner is near, often from a second address of a device that is there already. Not if [only] tags are wanted. */
internal fun onStreet(sights: List<Sight>, only: Dot?, rare: Set<String>) =
    if (only == Dot.TAGS) sights else sights.filter { !it.meaning.second || it.name != null || it.id in rare }

/** Name, type and distance on one line. Without a name, the type stands for it. */
@Composable
private fun DeviceLine(sight: Sight, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(onClick = onClick).heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Canvas(Modifier.size(12.dp)) { drawCircle(colorOf(sight)) }
    Text(sight.title, Modifier.weight(1f), fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (sight.name != null && sight.meaning.kind != Kind.SILENT) {
        Text(sight.meaning.title, Modifier.weight(0.8f), fontSize = 16.sp, color = Metro.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Text(distanceText(sight.level).removePrefix("about "), fontSize = 16.sp, color = Metro.Muted, maxLines = 1)
}

/** What it is, how rare that is in the world, and how far away. */
@Composable
private fun RareLine(sight: Sight, type: Species, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(onClick = onClick).heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Canvas(Modifier.size(12.dp)) { drawCircle(type.grade.color) }
    Text(type.name, Modifier.weight(1f), fontSize = 18.sp, color = if (type.grade >= Grade.RARE) Metro.Strong else Metro.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text("${type.grade.label}, ${distanceText(sight.level).removePrefix("about ")}", fontSize = 16.sp, color = Metro.Muted, maxLines = 1)
}

/** No metres: the signals of Wi-Fi do not give any that make sense. */
@Composable
private fun BoxLine(box: Router, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().tap(onClick = onClick).heightIn(min = 48.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Canvas(Modifier.size(12.dp)) { drawRect(Dot.OWN.color) }
    Text(nameOf(box), Modifier.weight(1f), fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    BandLights(box)
    Text(if (box.inUse) "this phone" else nearness(box.nearest.level), fontSize = 16.sp, color = Metro.Muted, maxLines = 1)
}

/** The dots, their legend, which also chooses what is [shown], and the one that was tapped. */
@Composable
private fun Radar(
    around: Around, shown: List<Sight>, own: List<Router>, boxes: List<Router>,
    street: Boolean, onStreet: (Boolean) -> Unit, only: Dot?, onOnly: (Dot?) -> Unit, onRouter: (String) -> Unit, onOpen: (String) -> Unit,
) {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val style = LocalTextStyle.current.copy(fontSize = 12.sp, color = Metro.Ink)
    val loud = style.copy(fontSize = 14.sp, color = Metro.Strong)
    val tiny = style.copy(fontSize = 11.sp, color = Metro.Muted)
    val spread = remember(street) { Spread() }
    val last = remember { arrayOf<Move?>(null) }
    val parts = remember(street) { arrayOf<List<Sector>?>(null) }
    val zoomed = remember(street, only) { arrayOf<Zoom?>(null) }
    val seen = remember(shown, street, only, around.rare) { if (street) onStreet(shown, only, around.rare.keys) else nearest(shown) }
    val zoom = remember(seen, boxes, street, only) {
        if (street) Zoom() else Zoom.on(if (only == Dot.OWN) boxes.map { it.nearest.level } else seen.map { it.level }, zoomed[0]).also { zoomed[0] = it }
    }
    val squares = remember(boxes, zoom) { boxes.filter { zoom.has(it.nearest.level) } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp)) {
        listOf(false to "near", true to "street").forEach { (one, word) ->
            Box(Modifier.tap(label = "show as $word") { picked = null; onStreet(one) }.semantics { selected = street == one }.heightIn(min = 48.dp), Alignment.CenterStart) {
                Text(word, fontSize = 26.sp, color = if (street == one) Metro.Ink else Metro.Muted)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val side = constraints.maxWidth.toFloat()
        val density = LocalDensity.current
        fun gradeOf(sight: Sight) = around.rare[sight.id]?.grade ?: Grade.COMMON
        fun styleOf(sight: Sight) = if (gradeOf(sight) >= Grade.RARE) loud else style
        /** On the street the near ones are large and the far ones small, for some depth. What is rare is large everywhere. */
        fun halfOf(sight: Sight) = with(density) {
            val usual = if (sight.recognisable) 7f else 5f
            val grade = gradeOf(sight)
            when {
                grade >= Grade.RARE -> 10f
                grade == Grade.UNCOMMON -> 8f
                street -> usual * (1.3f - 0.85f * farness(sight.level)) * (if (seen.size > 2 * PACKED) 0.65f else if (seen.size > PACKED) 0.8f else 1f)
                else -> usual
            }.dp.toPx()
        }
        /** With its ring. */
        fun spaceOf(sight: Sight) = halfOf(sight) + with(density) { (if (gradeOf(sight) >= Grade.RARE) 6 else if (gradeOf(sight) > Grade.COMMON) 3 else 0).dp.toPx() }
        fun lightOf(sight: Sight) = if (!street || gradeOf(sight) > Grade.COMMON) 1f else 1.15f - 0.65f * farness(sight.level)
        val boxHalf = with(density) { 8.dp.toPx() }
        // At the lower right of each circle, on its line.
        val scale = remember(zoom, side, density) {
            zoom.circles.mapNotNull { circle ->
                val words = measurer.measure("${circle.metres ?: return@mapNotNull null} m", tiny, maxLines = 1)
                val at = side / 2 + side / 2 * Spread.REACH * zoom.partOf(circle) * 0.7071f
                words to Area(at - words.size.width / 2f, at - words.size.height / 2f, at + words.size.width / 2f, at + words.size.height / 2f)
            }
        }
        val move = remember(seen, squares, zoom, street, around.rare, side, density) {
            val close = if (street) nearest(seen, NAMED).mapTo(HashSet()) { it.id } else null
            val groups = Dot.entries.filter { it != Dot.OWN }
            val sectors = if (street && only == null) {
                val counts = seen.groupingBy(Dot::of).eachCount()
                sectorsFor(groups.map { counts[it] ?: 0 }, parts[0]).also { parts[0] = it }
            } else {
                null
            }
            val marks = squares.map {
                val words = measurer.measure(cut(nameOf(it)), style, maxLines = 1).size
                Blip(it.mark, zoom.partOf(it.nearest.level), boxHalf, words.width.toFloat(), 3, height = words.height.toFloat())
            } + seen.map { sight ->
                val grade = gradeOf(sight)
                // Without anything to say, no name.
                val says = (sight.name != null || sight.meaning.kind != Kind.SILENT || grade > Grade.COMMON) &&
                    (close == null || sight.id in close || grade > Grade.COMMON || sight.meaning.airTag)
                val words = if (says) measurer.measure(radarNameOf(sight, around.rare[sight.id]), styleOf(sight), maxLines = 1).size else null
                Blip(
                    sight.id, zoom.partOf(sight.level), spaceOf(sight), words?.width?.toFloat() ?: 0f,
                    first = if (grade >= Grade.RARE) 4 else if (grade == Grade.UNCOMMON || sight.meaning.airTag) 2 else if (sight.name != null) 1 else 0,
                    sector = sectors?.get(groups.indexOf(Dot.of(sight))) ?: Sector(), height = words?.height?.toFloat() ?: 0f,
                )
            }
            Move(last[0]?.now.orEmpty().associateBy { it.id }, seen, last[0]?.to.orEmpty(), spread.place(marks, side, scale.map { it.second })).also { last[0] = it }
        }
        LaunchedEffect(move) { move.progress.animateTo(1f, tween(MOVE_MS)) }
        val places by rememberUpdatedState(move.to)
        Canvas(
            Modifier.fillMaxSize().semantics { contentDescription = "Radar with ${seen.size} devices" + if (squares.isEmpty()) "" else " and ${if (squares.size == 1) "1 box" else "${squares.size} boxes"} of your network" }
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        picked = places.map { (id, at) -> id to (Offset(at.x, at.y) - tap).getDistance() }.filter { it.second < 32.dp.toPx() }.minByOrNull { it.second }?.first
                    }
                },
        ) {
            val t = move.progress.value
            val edge = size.minDimension / 2 * Spread.REACH
            zoom.circles.forEach { circle ->
                drawCircle(Metro.Faint, edge * zoom.partOf(circle), center, 0.5f, Stroke(1.dp.toPx()))
            }
            scale.forEach { (words, area) ->
                drawRect(Metro.Paper, Offset(area.left, area.top), Size(area.right - area.left, area.bottom - area.top))
                drawText(words, topLeft = Offset(area.left, area.top))
            }
            drawCircle(Metro.Ink, 4.dp.toPx(), center)
            fun at(id: String): Offset? {
                val to = (move.to[id] ?: move.from[id])?.let { Offset(it.x, it.y) } ?: return null
                val from = move.from[id]?.let { Offset(it.x, it.y) } ?: to
                return from + (to - from) * t
            }
            /** Next to its mark, also on the way. The chosen one has its name always, on top of whatever is there. */
            fun name(id: String, text: String, look: TextStyle = style) {
                val place = move.to[id] ?: return
                val at = at(id) ?: return
                if (!place.named && id != picked) return
                val words = measurer.measure(text, look, maxLines = 1)
                val corner = Offset(
                    (at.x + place.left - place.x).coerceIn(0f, maxOf(0f, size.width - words.size.width)),
                    (at.y + place.top - place.y).coerceIn(0f, size.height - words.size.height),
                )
                if (!place.named) drawRect(Metro.Paper, corner, Size(words.size.width.toFloat(), words.size.height.toFloat()), 0.8f)
                drawText(words, topLeft = corner)
            }
            val ids = move.now.mapTo(HashSet()) { it.id }
            val gone = move.before.values.filter { it.id !in ids }
            // The unknown first, so that the others are on top.
            for (sight in (gone + move.now).sortedWith(compareBy({ gradeOf(it) }, { -Dot.of(it).ordinal }))) {
                val alpha = if (sight.id !in ids) 1 - t else if (sight.id !in move.before) t else 1f
                if (alpha <= 0f) continue
                val at = at(sight.id) ?: continue
                val half = halfOf(sight)
                val grade = gradeOf(sight)
                if (grade >= Grade.RARE) drawCircle(grade.color, half + 7.dp.toPx(), at, alpha * 0.35f)
                drawCircle(Dot.of(sight).color, half, at, alpha * lightOf(sight).coerceIn(0.4f, 1f))
                if (grade > Grade.COMMON) drawCircle(grade.color, half + (if (grade >= Grade.RARE) 4 else 2).dp.toPx(), at, alpha, Stroke(2.dp.toPx()))
                if (sight.id == picked) drawCircle(Metro.Ink, half + 9.dp.toPx(), at, alpha, Stroke(2.dp.toPx()))
            }
            for (box in squares) {
                val at = at(box.mark) ?: continue
                drawRect(Dot.OWN.color, at - Offset(boxHalf, boxHalf), Size(boxHalf * 2, boxHalf * 2))
                if (box.mark == picked) drawCircle(Metro.Ink, boxHalf + 8.dp.toPx(), at, style = Stroke(2.dp.toPx()))
                name(box.mark, cut(nameOf(box)))
            }
            move.now.sortedBy { it.id == picked }.forEach { name(it.id, radarNameOf(it, around.rare[it.id]), styleOf(it)) }
        }
    }
    val left = shown.size - seen.size
    val more = if (street) 0 else left
    if (more > 0) {
        Box(Modifier.tap(label = "show all, as on the street") { picked = null; onStreet(true) }.heightIn(min = 48.dp), Alignment.CenterStart) { Small("+ $more further away ›", Metro.Ink) }
    } else if (left > 0) {
        Box(Modifier.tap(label = "show the tags") { picked = null; onOnly(Dot.TAGS) }.heightIn(min = 48.dp), Alignment.CenterStart) { Small("+ $left in Find My, owner near ›", Metro.Ink) }
    }
    val counts = around.sights.groupingBy(Dot::of).eachCount()
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp)) {
        // A recording does not say which network was in use.
        Dot.entries.filter { it != Dot.OWN || !around.recorded }.forEach { dot ->
            val lit = only == null || only == dot
            Row(
                Modifier.tap(label = if (only == dot) "show all" else "show only ${dot.label}") {
                    picked = null
                    onOnly(if (only == dot) null else dot)
                }.semantics { selected = only == dot }.heightIn(min = 48.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                // An empty circle for those that are hidden.
                Canvas(Modifier.size(12.dp)) {
                    val line = 2.dp.toPx()
                    when {
                        dot == Dot.OWN && lit -> drawRect(dot.color)
                        dot == Dot.OWN -> drawRect(dot.color, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), style = Stroke(line))
                        lit -> drawCircle(dot.color)
                        else -> drawCircle(dot.color, (size.minDimension - line) / 2, style = Stroke(line))
                    }
                }
                Small("${if (dot == Dot.OWN) own.size else counts[dot] ?: 0} ${dot.label}", if (lit) Metro.Ink else Metro.Muted)
            }
        }
    }
    val chosen = shown.find { it.id == picked }
    val box = boxes.find { it.mark == picked }
    if (box != null) {
        RouterRow(box, around, remember(around.points) { routersOf(around.points) }) { onRouter(box.id) }
    } else if (chosen != null) {
        SightRow(chosen, around.at) { onOpen(chosen.id) }
    } else if (picked != null && around.moment) {
        Small("The one you tapped is not heard at this moment.")
    } else if (only == Dot.OWN) {
        Small((if (own.isEmpty()) "This phone uses no Wi-Fi network now." else "The boxes of the Wi-Fi network in use.") +
            " Who has joined it cannot be heard. Tap again to see all.")
    } else if (only != null) {
        Small("Only ${only.label}. Tap again to see all.")
    } else {
        Small((if (more > 0) "The $NEAR nearest. " else "") + "Metres are rough, the direction is not known. A ring: not so common.")
    }
}
