package uk.co.ekult.around

import android.Manifest.permission.POST_NOTIFICATIONS
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlinx.coroutines.delay

private const val TURN_MS = 6_000L
private val GAP = 8.dp
/** The side of a small tile; the others are two or more of them. */
private val UNIT = 90.dp
/** A tile less wide than this has room for its number and a name only. */
private val NARROW = 130.dp
private val FLAT = 104.dp

@Composable
private fun units(count: Int): Dp = (UNIT * count + GAP * (count - 1)) * LocalDensity.current.fontScale

private fun inkFor(color: Color) = if (contrast(color, Color.White) < 3f) Color.Black else Color.White

/** Which of [count] things a tile shows: the next one every few seconds. [order]: so that not all turn at once. */
@Composable
private fun turning(count: Int, order: Int): Int {
    var at by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        delay(order * 700L)
        while (true) {
            delay(TURN_MS)
            at++
        }
    }
    return if (count == 0) 0 else at % count
}

/** The next one pushes the last one out at the top, as on Windows Phone. */
@Composable
private fun <T> Sliding(items: List<T>, order: Int, modifier: Modifier = Modifier, item: @Composable (T) -> Unit) {
    val at = turning(items.size, order)
    AnimatedContent(
        at, modifier.clipToBounds(),
        transitionSpec = { slideInVertically(tween(500, easing = FastOutSlowInEasing)) { it } togetherWith slideOutVertically(tween(500, easing = FastOutSlowInEasing)) { -it } },
        label = "turn",
    ) { i -> items.getOrElse(i) { items.firstOrNull() }?.let { Box(Modifier.fillMaxSize()) { item(it) } } }
}

/** It fills its place, and shows as much as fits there: a number and a name in a small one, more in a large one. */
@Composable
private fun Live(label: String, faces: List<Face>, color: Color, order: Int, modifier: Modifier, number: Int? = null, word: String? = null, back: DrawScope.(Color) -> Unit = {}, role: Role = Role.Button, onClick: () -> Unit) {
    // Colour means that something is there.
    val lit = number != 0
    val ink = if (lit) inkFor(color) else Metro.Muted
    BoxWithConstraints(
        modifier.tap(role = role, onClick = onClick).background(if (lit) color else Metro.Bar).clipToBounds()
            .semantics { contentDescription = "$label ${number ?: word.orEmpty()}, ${faces.joinToString { it.text }}" },
    ) {
        val narrow = maxWidth < NARROW
        val flat = maxHeight < FLAT * LocalDensity.current.fontScale
        val large = maxWidth > 240.dp && !flat
        Canvas(Modifier.fillMaxSize()) { back(ink) }
        val shown by animateIntAsState(number ?: 0, tween(600), label = "count")
        val value = if (number != null) countText(shown) else word
        Column(Modifier.fillMaxSize().padding(horizontal = if (narrow) 8.dp else 12.dp, vertical = 6.dp)) {
            if (narrow) {
                value?.let { Text(it, color = ink, fontSize = if (it.length > 3) 24.sp else 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Light, maxLines = 1) }
                Text(label, color = ink, fontSize = 15.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (flat) return@Column
            } else if (flat) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                value?.let { Text(it, color = ink, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Light, maxLines = 1) }
                Text(label, color = ink, fontSize = 17.sp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(label, color = ink, fontSize = 18.sp, lineHeight = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                value?.let { Text(it, color = ink, fontSize = if (large) 72.sp else 44.sp, lineHeight = if (large) 78.sp else 50.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Sliding(faces, order, Modifier.fillMaxWidth().weight(1f)) {
                Text(it.text, Modifier.padding(top = 2.dp), color = ink, fontSize = if (narrow) 15.sp else 17.sp, lineHeight = if (narrow) 18.sp else 21.sp, maxLines = if (narrow) 3 else 2, overflow = TextOverflow.Ellipsis, fontWeight = if (it.strong) FontWeight.Normal else FontWeight.Light)
            }
        }
    }
}

private const val WIDE = 3.27f

/** A row of the mosaic, [high] small tiles high. */
@Composable
private fun Band(high: Int, content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().height(units(high)), Arrangement.spacedBy(GAP), content = content)

/** Tiles on top of each other. */
@Composable
private fun RowScope.Stack(wide: Float, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.weight(wide).fillMaxHeight(), Arrangement.spacedBy(GAP), content = content)

/** How many devices there were while the first page was open: one number every 2 s, for 3 minutes. */
private object Pulse {
    const val MOST = 90
    val counts = mutableStateListOf<Int>()
    var last = 0L
}

@Composable
private fun pulseOf(count: Int): List<Int> {
    val now by rememberUpdatedState(count)
    LaunchedEffect(Unit) {
        while (true) {
            val time = SystemClock.elapsedRealtime()
            // After a while without the page it would look as if nothing had been between.
            if (time - Pulse.last > 20_000) Pulse.counts.clear()
            if (now > 0 && time - Pulse.last >= 1_900) {
                Pulse.counts += now
                Pulse.last = time
                if (Pulse.counts.size > Pulse.MOST) Pulse.counts.removeAt(0)
            }
            delay(2_000)
        }
    }
    return Pulse.counts
}

/** A filled curve that grows from the right. */
private fun DrawScope.curve(values: List<Int>, slots: Int, ink: Color) {
    if (values.size < 2) return
    val most = values.max().coerceAtLeast(1)
    val step = size.width / (slots - 1)
    val from = size.width - step * (values.size - 1)
    val path = Path().apply {
        moveTo(from, size.height)
        values.forEachIndexed { i, value -> lineTo(from + i * step, size.height - size.height * 0.75f * value / most) }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(path, ink, 0.2f)
}

private fun DrawScope.bars(values: List<Int?>, ink: Color) {
    val most = values.maxOfOrNull { it ?: 0 }?.coerceAtLeast(1) ?: return
    val step = size.width / values.size
    values.forEachIndexed { i, value ->
        if (value != null) (size.height * 0.75f * value / most).let { drawRect(ink, Offset(i * step, size.height - it), Size((step - 1.dp.toPx()).coerceAtLeast(1f), it), 0.15f) }
    }
}

/** The first page: large, wide and small tiles, always at the same place. */
@Composable
fun HomeTiles(around: Around, kept: List<Kept>, walks: List<Walk>, album: Album, days: List<Snap>, recent: List<Snap>, /** Not while a single scan runs. */ walk: Boolean, onPlay: (Kept) -> Unit, onPlayLast: () -> Unit, open: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
    val pulse = pulseOf(around.sights.size)
    val routers = remember(around.points) { routersOf(around.points) }
    val tags = around.sights.count { it.meaning.airTag }
    val away = around.sights.any { it.meaning.airTag && it.meaning.kind == Kind.LOST }
    val known = around.sights.filter { it.recognisable }
    val fill = Modifier.fillMaxWidth()
    Band(2) {
        Live("devices around you", aroundFaces(around), Metro.Cobalt, 0, Modifier.weight(WIDE).fillMaxHeight(), around.sights.size, back = { curve(pulse, Pulse.MOST, it) }) { open(Pages.RADAR) }
        Stack(1f) {
            // Always there, also with none: the user asked for it.
            Live(if (tags == 1) "AirTag" else "AirTags", tagFaces(around), if (away) Metro.Amber else Accent.TAUPE.color, 2, fill.weight(1f), tags) { open(Pages.AIRTAGS) }
            Live("traceable", groupFaces(known), Accent.OLIVE.color, 3, fill.weight(1f), known.size) { open(Pages.KNOWN) }
        }
    }
    Band(2) {
        Live("Wi-Fi boxes", wifiFaces(around, routers), Accent.MAGENTA.color, 1, Modifier.weight(1f).fillMaxHeight(), routers.size) { open(Pages.WIFI) }
        Stack(1f) {
            if (walk) WalkTile(fill.weight(1f))
            LastWalkTile(kept, walks, album, fill.weight(1f), onPlay, open)
        }
    }
    CollectionTiles(album, open)
    KindTiles(around, open)
    PastTiles(kept, days, recent, onPlayLast, open)
}

/** The switch of the walk, as a tile: green while it listens. */
@Composable
private fun WalkTile(modifier: Modifier) {
    val context = LocalContext.current
    val walking by ListenService.walks.collectAsStateWithLifecycle()
    // It works without notifications too, so the answer does not matter.
    val ask = rememberLauncherForActivityResult(RequestPermission()) { ListenService.startWalk(context) }
    val now = walking
    val time by produceState(System.currentTimeMillis(), now?.since) {
        while (true) {
            value = System.currentTimeMillis()
            delay(5_000)
        }
    }
    val faces = when {
        now == null -> listOf(Face("tap: listen while you move"), Face("rests when you sit down"))
        now.moving -> listOf(Face("${longSpan(time - now.since)}, ${metresText(now.metres)}"), Face("you can turn the screen off"), Face("tap to stop"))
        else -> listOf(Face("resting since ${clockText(now.changed)}"), Face("it goes on when you move"), Face("tap to stop"))
    }
    Live("walk", faces, if (now != null) Accent.EMERALD.color else Accent.STEEL.color, 4, modifier.semantics { stateDescription = if (now != null) "on" else "off" }, word = if (now == null) "off" else "on", role = Role.Switch) {
        if (now == null) ask.launch(POST_NOTIFICATIONS) else ListenService.stop(context)
    }
}

@Composable
private fun LastWalkTile(kept: List<Kept>, walks: List<Walk>, album: Album, modifier: Modifier, onPlay: (Kept) -> Unit, open: (String) -> Unit) {
    val color = Accent.TEAL.color
    val last = kept.firstOrNull() ?: return Live("last walk", listOf(Face("a walk fills this")), color, 5, modifier) { open(Pages.SCANS) }
    val walk = walks.find { last.at in it.parts } ?: return Live("last scan", listOf(Face(last.whenText), Face("${countText(last.devices)} addresses")), color, 5, modifier, word = span(last.length)) { onPlay(last) }
    val scans = walk.scans(kept)
    Live(
        if (walk.end == null) "this walk" else "last walk",
        listOf(Face(scans.first().whenText), Face("${countOf(walk.parts.flatMap(album::newIn).size, "new type")}"), Face("${countOf(scans.size, "scan")} to play")),
        color, 5, modifier, word = metresText(walk.metres), back = { ink -> bars(scans.map { it.devices }, ink) },
    ) { open(Pages.WALK + walk.at) }
}

/** The drawings of what was caught last, one after the other, in the colour of how rare it is. */
@Composable
private fun CollectionTiles(album: Album, open: (String) -> Unit) = Band(2) {
    val news = newsText(album)
    val latest = remember(album) { album.latest() }
    val at = turning(latest.size, 6)
    Live("of ${SPECIES.size} types", listOf(Face(news ?: "your collection", strong = news != null)), Accent.INDIGO.color, 7, Modifier.weight(1f).fillMaxHeight(), album.caught.size) { open(Pages.NEW) }
    Box(Modifier.weight(WIDE).fillMaxHeight().tap { open(latest.getOrNull(at)?.let { Pages.SPECIES + it.id } ?: Pages.NEW) }.clipToBounds().background(Metro.Bar)) {
        if (latest.isEmpty()) Text("a hunt for rare things: a walk starts it", Modifier.padding(12.dp), fontSize = 20.sp, lineHeight = 25.sp)
        else AnimatedContent(at, transitionSpec = { slideInVertically(tween(500, easing = FastOutSlowInEasing)) { it } togetherWith slideOutVertically(tween(500, easing = FastOutSlowInEasing)) { -it } }, label = "find") { i ->
            val one = latest.getOrElse(i) { latest.first() }
            Row(Modifier.fillMaxSize().background(one.grade.color).padding(12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Picture(one, one.grade.ink, Modifier.size(84.dp))
                Column(Modifier.weight(1f)) {
                    Text("newest in your collection", color = one.grade.ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(one.name, color = one.grade.ink, fontSize = 22.sp, lineHeight = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Light)
                    Text(one.about, color = one.grade.ink, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Light)
                    Text("${one.grade.label}, ${album.caughtAt(one)?.let(::whenText).orEmpty()}", color = one.grade.ink, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** In a block that is always as large: the more there are of a kind, the more room its tile takes. The sizes change only every 10 s, and slowly. */
@Composable
private fun KindTiles(around: Around, open: (String) -> Unit) {
    val groups = around.sights.let { all -> KIND_ROWS.flatten().associateWith { group -> all.filter { it.meaning.kind in group.kinds } } }
    val now by rememberUpdatedState(groups.mapValues { it.value.size })
    val settled by produceState(now) {
        while (true) {
            // Soon at first, as the page opens with nothing.
            delay(if (value.values.sum() < 5) 1_500L else 10_000L)
            value = now
        }
    }
    val sizes = kindSizes(settled)
    Column(Modifier.fillMaxWidth().height(units(4)), Arrangement.spacedBy(GAP)) {
        KIND_ROWS.forEachIndexed { r, row ->
            val high by animateFloatAsState(sizes[r].first, tween(1_200), label = "high")
            Row(Modifier.fillMaxWidth().weight(high), Arrangement.spacedBy(GAP)) {
                row.forEachIndexed { i, group ->
                    val wide by animateFloatAsState(sizes[r].second[i], tween(1_200), label = "wide")
                    val mine = groups.getValue(group)
                    Live(if (group == Group.FINDABLE) "owner near" else group.label, groupFaces(mine), group.color, 8 + r * 3 + i, Modifier.weight(wide).fillMaxHeight(), mine.size) { open(Pages.GROUP + group.name) }
                }
            }
        }
    }
}

/** What was saved: the day so far, all scans, the last 10 minutes, and the records. */
@Composable
private fun PastTiles(kept: List<Kept>, days: List<Snap>, recent: List<Snap>, onPlayLast: () -> Unit, open: (String) -> Unit) {
    val on by History.on.collectAsStateWithLifecycle()
    val book by Surveys.book.collectAsStateWithLifecycle()
    val today = remember(days) { LocalDate.now().let { day -> days.filter { it.day == day } } }
    // By the hour, or the bars would be too thin.
    val hours = remember(today) { today.groupBy { localAt(it.at).hour }.mapValues { (_, all) -> all.maxOf { it.devices } }.let { all -> List(24) { all[it] } } }
    val fill = Modifier.fillMaxWidth()
    Band(2) {
        Stack(1f) {
            Live(if (kept.size == 1) "long scan" else "long scans", emptyList(), Accent.BROWN.color, 17, fill.weight(1f), kept.size) { open(Pages.SCANS) }
            Live(if (recent.isEmpty()) "nothing to play" else "play the last", emptyList(), Accent.EMERALD.color, 18, fill.weight(1f), word = if (recent.isEmpty()) "–" else "10 min") { if (recent.isNotEmpty()) onPlayLast() }
        }
        val most = today.maxByOrNull { it.devices }
        Live(
            "short scans today", listOfNotNull(Face(if (on) "one every $SNAP_MINUTES minutes" else "switched off"), most?.let { one -> Face("the most at ${clockText(one.at)}: ${countOf(one.devices, "device")}") }),
            Accent.VIOLET.color, 19, Modifier.weight(WIDE).fillMaxHeight(), today.size, back = { ink -> bars(hours, ink) },
        ) { open(Pages.HISTORY) }
    }
    val records = remember(book) { book.records() }
    Band(1) { Live("records", records.map(::recordFace).ifEmpty { listOf(Face("none yet")) }, Accent.CRIMSON.color, 20, Modifier.weight(1f).fillMaxHeight()) { open(Pages.RECORDS) } }
}
