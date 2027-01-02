package uk.co.ekult.around

import android.Manifest.permission.POST_NOTIFICATIONS
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

private const val TURN_MS = 7_500L
private val GAP = 8.dp
/** The side of a small tile; the others are two or more of them. */
private val UNIT = 90.dp
/** A tile less wide than this has room for its number and a name only. */
private val NARROW = 130.dp
private val FLAT = 104.dp

@Composable
private fun units(count: Int): Dp = (UNIT * count + GAP * (count - 1)) * LocalDensity.current.fontScale

fun inkFor(color: Color) = if (contrast(color, Color.White) < 3f) Color.Black else Color.White

/**
 * Which of [count] things a tile shows: the next one every few seconds. They turn in [WAVES], by one clock for all: when each had its own moment,
 * one of them was always moving, and the page took most of a processor all the time.
 */
@Composable
private fun turning(count: Int, order: Int): Int {
    var at by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(TURN_MS - (SystemClock.elapsedRealtime() - order % WAVES * TURN_MS / WAVES).mod(TURN_MS))
            at++
        }
    }
    return if (count == 0) 0 else at % count
}

private const val WAVES = 3
private const val SLIDE_MS = 400

/** The next one pushes the last one out at the top, as on Windows Phone. */
@Composable
private fun <T> Sliding(items: List<T>, order: Int, modifier: Modifier = Modifier, item: @Composable (T) -> Unit) {
    val at = turning(items.size, order)
    AnimatedContent(
        at, modifier.clipToBounds(),
        transitionSpec = { slideInVertically(tween(SLIDE_MS, easing = FastOutSlowInEasing)) { it } togetherWith slideOutVertically(tween(SLIDE_MS, easing = FastOutSlowInEasing)) { -it } },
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
        val value = number?.let(::countText) ?: word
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
fun HomeTiles(around: Around, kept: List<Kept>, walks: List<Walk>, album: Album, days: List<Snap>, recent: List<Snap>, /** Not while a single scan runs. */ walk: Boolean, onPlay: (Kept) -> Unit, onPlayLast: () -> Unit, open: (String) -> Unit) {
    val play by rememberUpdatedState(onPlay)
    val playLast by rememberUpdatedState(onPlayLast)
    val go by rememberUpdatedState(open)
    // The same ones as long as nothing changed, or all tiles would be made again every second.
    Mosaic(calm(around), remember(kept) { kept }, remember(walks) { walks }, album, remember(days) { days }, remember(recent) { recent }, walk, remember { { one: Kept -> play(one) } }, remember { { playLast() } }, remember { { page: String -> go(page) } })
}

private const val CALM_MS = 3_000L

/** What is around, but new only every few seconds: nobody reads faster, and each time costs battery. */
@Composable
private fun calm(around: Around): Around {
    val latest by rememberUpdatedState(around)
    var shown by remember { mutableStateOf(around) }
    LaunchedEffect(Unit) {
        while (true) {
            // Soon at first, as the page opens with nothing.
            delay(if (shown.sights.size < 3) 1_000L else CALM_MS)
            shown = latest
        }
    }
    return shown
}

@Composable
private fun Mosaic(around: Around, kept: List<Kept>, walks: List<Walk>, album: Album, days: List<Snap>, recent: List<Snap>, walk: Boolean, onPlay: (Kept) -> Unit, onPlayLast: () -> Unit, open: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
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
    if (walk) WalkBand()
    Band(2) {
        Live("Wi-Fi boxes", wifiFaces(around, routers), Accent.MAGENTA.color, 1, Modifier.weight(1f).fillMaxHeight(), routers.size) { open(Pages.WIFI) }
        LastWalkTile(kept, walks, album, Modifier.weight(1f).fillMaxHeight(), onPlay, open)
    }
    Band(2) {
        AntennaTile(Modifier.weight(1f).fillMaxHeight()) { open(Pages.ANTENNA_NOW) }
        SkyTile(Modifier.weight(1f).fillMaxHeight()) { open(Pages.SATELLITES) }
    }
    Band(2) { TalkTile(around, Modifier.weight(1f).fillMaxHeight()) { open(Pages.TALK) } }
    Band(1) { TodayTile(album, days, Modifier.weight(1f).fillMaxHeight()) { open(Pages.RECORDED) } }
    CollectionTiles(album, open)
    KindTiles(around, open)
    PastTiles(kept, days, recent, onPlayLast, open)
}

/** The antenna that serves the phone: its bars are as on a phone. */
@Composable
private fun AntennaTile(modifier: Modifier, onClick: () -> Unit) {
    val cells by Newest.now.cells.collectAsStateWithLifecycle()
    val mobile by Newest.now.mobile.collectAsStateWithLifecycle()
    val book by Surveys.book.collectAsStateWithLifecycle()
    val known = remember(book) { book.antennas() }
    val power = cells.find { it.serving }?.power
    Live("antenna", antennaFaces(cells, mobile, known), Accent.MAUVE.color, 21, modifier, word = power?.let { "$it dBm" } ?: "–", back = { ink ->
        val lit = power?.let(::powerBars) ?: 0
        val step = 16.dp.toPx()
        val tall = size.height * 0.4f
        repeat(5) { i ->
            val height = tall * (i + 1) / 5
            drawRect(ink, Offset(size.width - 12.dp.toPx() - (5 - i) * step, size.height - 10.dp.toPx() - height), Size(step * 0.7f, height), if (i < lit) 0.75f else 0.15f)
        }
    }, onClick = onClick)
}

/** In dB-Hz: outdoors the best reach about this. */
private const val SKY_BEST = 48.0

/** The sky from below, north up: full dots are heard, pale ones should be there. Below, how strong each one is, the best first; the brightest are used for the place. */
@Composable
private fun SkyTile(modifier: Modifier, onClick: () -> Unit) {
    val sky by Newest.now.sky.collectAsStateWithLifecycle()
    Live("satellites", skyFaces(sky), Metro.Cobalt, 22, modifier, sky.count { it.heard }, back = { ink ->
        val radius = size.height * 0.19f
        val middle = Offset(size.width - radius - 10.dp.toPx(), radius + 10.dp.toPx())
        listOf(1f, 0.5f).forEach { drawCircle(ink, radius * it, middle, 0.25f, Stroke(1.dp.toPx())) }
        sky.forEach { one ->
            val far = radius * (1 - one.height / 90).toFloat().coerceIn(0f, 1f)
            val angle = Math.toRadians(one.direction)
            drawCircle(ink, (if (one.heard) 3 else 2).dp.toPx(), middle + Offset((far * sin(angle)).toFloat(), (-far * cos(angle)).toFloat()), if (one.heard) 0.9f else 0.35f)
        }
        val edge = 12.dp.toPx()
        // Few of them would be too wide.
        val step = (size.width - 2 * edge) / sky.size.coerceAtLeast(24)
        sky.sortedByDescending { it.strength }.forEachIndexed { i, one ->
            val height = (size.height * 0.3f * (one.strength / SKY_BEST).toFloat().coerceAtMost(1f)).coerceAtLeast(3.dp.toPx())
            drawRect(ink, Offset(edge + i * step, size.height - edge - height), Size(step * 0.7f, height), if (one.used) 0.95f else if (one.heard) 0.6f else 0.3f)
        }
    }, onClick = onClick)
}

private const val BEAT_MS = 1_000L
private const val BEATS = 40

/** Messages a second, and a bar for each second: the pulse of everything around. Counted as on its page. */
@Composable
private fun TalkTile(around: Around, modifier: Modifier, onClick: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(around)
    var talk by remember { mutableStateOf<Talk?>(null) }
    val beats = remember { mutableStateListOf<Int>() }
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val chatter = Chatter()
            Scanner.live = chatter
            beats.clear()
            var before = 0
            try {
                while (true) {
                    delay(BEAT_MS)
                    val now = chatter.now(SystemClock.elapsedRealtime()) { latest.ids[it] }
                    talk = now
                    beats += now.total - before
                    before = now.total
                    if (beats.size > BEATS) beats.removeAt(0)
                }
            } finally {
                if (Scanner.live === chatter) Scanner.live = null
            }
        }
    }
    val kinds = remember(around) { around.sights.associate { it.id to it.meaning.kind } }
    Live("Bluetooth", talkFaces(talk, kinds), Accent.CYAN.color, 23, modifier, word = talk?.let { "${it.perSecond.roundToInt()} / s" } ?: "–", back = { ink ->
        // From the right, also while there are few.
        bars(List(BEATS - beats.size) { null } + beats, ink)
    }, onClick = onClick)
}

/** The day so far; its bars are the metres of each hour. */
@Composable
private fun TodayTile(album: Album, days: List<Snap>, modifier: Modifier, onClick: () -> Unit) {
    val today = remember(album, days) { LocalDate.now().let { day -> todayOf(day, album, days.filter { it.day == day }) } }
    Live("today, on your walks", todayFaces(today), Accent.OLIVE.color, 25, modifier, word = metresText(today.metres.sum()), back = { ink -> bars(today.metres, ink) }, onClick = onClick)
}

/** Starts and stops a walk. Not a tile, as those only open pages: only its button does something, and says what. */
@Composable
private fun WalkBand() {
    val context = LocalContext.current
    val walking by ListenService.walks.collectAsStateWithLifecycle()
    val leaving by Leaving.on.collectAsStateWithLifecycle()
    // It works without notifications too, so the answer does not matter.
    val ask = rememberLauncherForActivityResult(RequestPermission()) { ListenService.startWalk(context) }
    val now = walking
    val time by produceState(System.currentTimeMillis(), now?.since) {
        while (true) {
            value = System.currentTimeMillis()
            delay(5_000)
        }
    }
    val color = if (now != null) Accent.EMERALD.color else Metro.Paper
    val ink = if (now != null) inkFor(color) else Metro.Ink
    Row(
        Modifier.fillMaxWidth().height(units(1)).background(color).border(2.dp, if (now != null) color else Metro.Faint).padding(horizontal = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(WALK_PICTURE, color, 44.dp, ink)
        Column(Modifier.weight(1f)) {
            Text(if (now == null) "going for a walk?" else if (now.moving) "listening to your walk" else "resting", color = ink, fontSize = 18.sp, lineHeight = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    now == null -> if (leaving) "Starts by itself when you leave your Wi-Fi." else "It listens all the time while you move."
                    now.moving -> "${longSpan(time - now.since)}, ${metresText(now.metres)}"
                    else -> "since ${clockText(now.changed)}; goes on when you move"
                },
                color = ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Light, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.tap { if (now == null) ask.launch(POST_NOTIFICATIONS) else ListenService.stop(context) }
                .background(if (now == null) Metro.Cobalt else Color.White).heightIn(min = 48.dp).widthIn(min = 84.dp).padding(horizontal = 14.dp)
                .semantics { contentDescription = if (now == null) "start a walk" else "stop the walk" },
            Alignment.Center,
        ) { Text(if (now == null) "start" else "stop", color = if (now == null) Color.White else Color.Black, fontSize = 20.sp, maxLines = 1) }
    }
}

@Composable
private fun LastWalkTile(kept: List<Kept>, walks: List<Walk>, album: Album, modifier: Modifier, onPlay: (Kept) -> Unit, open: (String) -> Unit) {
    val color = Accent.TEAL.color
    // One that was started by mistake tells nothing; it stays in the list of all scans.
    val last = kept.firstOrNull { one -> (walks.find { one.at in it.parts }?.scans(kept)?.sumOf { it.length } ?: one.length) >= 60_000 } ?: return Live("last walk", listOf(Face("a walk fills this")), color, 5, modifier) { open(Pages.SCANS) }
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
        else AnimatedContent(at, transitionSpec = { slideInVertically(tween(SLIDE_MS, easing = FastOutSlowInEasing)) { it } togetherWith slideOutVertically(tween(SLIDE_MS, easing = FastOutSlowInEasing)) { -it } }, label = "find") { i ->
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
            Live(if (recent.isEmpty()) "nothing to play" else "last 10 min", emptyList(), Accent.EMERALD.color, 18, fill.weight(1f), word = if (recent.isEmpty()) "–" else "play") { if (recent.isNotEmpty()) onPlayLast() }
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
