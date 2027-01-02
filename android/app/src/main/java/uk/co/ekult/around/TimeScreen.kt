package uk.co.ekult.around

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** So much faster than it was: 10 minutes in 2. */
private const val FASTER = 5
private const val SEEK_MS = 220
private val CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss")
private val START = DateTimeFormatter.ofPattern("HH:mm")
private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

private fun textAt(ms: Long, format: DateTimeFormatter) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(format)

/** A scan as a film, on the full screen. [step]: where it was stopped. */
@Composable
fun TimeScreen(
    whole: Around, scan: Kept?, all: List<Kept>, step: Int, onStep: (Int) -> Unit, onScan: (Kept) -> Unit,
    onDevice: (String) -> Unit, onGroup: (Group) -> Unit, onList: () -> Unit,
    clock: ((Float) -> Long)? = null, title: String? = null, pickable: Boolean = true, onEnd: () -> Unit = {},
) {
    val film by produceState<Film?>(null, whole) { value = if (whole.sights.isEmpty()) null else withContext(Dispatchers.Default) { Film(whole) } }
    val ready = film
    if ((scan == null && title == null) || ready == null) {
        Page {
            Title("travel in time")
            Body(
                when {
                    scan == null && title == null -> "The scan is not there any more."
                    whole.problems.isNotEmpty() -> whole.problems.first()
                    whole.at > 0 && whole.sights.isEmpty() -> "Nothing was heard in this scan."
                    else -> "Reading…"
                },
            )
        }
        return
    }
    FullScreen()
    val realAt: (Float) -> Long = clock ?: { t -> (scan?.at ?: 0L) + t.toLong() }
    key(ready) { Player(ready, scan, all, step.coerceIn(0, ready.steps - 1), onStep, onScan, onDevice, onGroup, onList, realAt, title, pickable, onEnd) }
}

/** Without Android's bars while the film is open; a swipe from the edge shows them for a moment. */
@Composable
private fun FullScreen() {
    val view = LocalView.current
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, view)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
private fun Player(
    film: Film, scan: Kept?, all: List<Kept>, step: Int, onStep: (Int) -> Unit, onScan: (Kept) -> Unit,
    onDevice: (String) -> Unit, onGroup: (Group) -> Unit, onList: () -> Unit,
    realAt: (Float) -> Long, title: String?, pickable: Boolean, onEnd: () -> Unit,
) {
    val last = film.steps - 1
    // Opened to be played; when one comes back to it, it stays where it was.
    var playing by rememberSaveable { mutableStateOf(true) }
    var goal by remember { mutableIntStateOf(step) }
    var time by remember { mutableFloatStateOf(if (playing && step == 0) 0f else Film.restAt(step)) }
    var choosing by remember { mutableStateOf(false) }
    val now by remember { derivedStateOf { Film.stepAt(time).coerceIn(0, last) } }
    val report by rememberUpdatedState(onStep)
    val ended by rememberUpdatedState(onEnd)

    fun rest(at: Int, done: Boolean = true) {
        playing = false
        goal = at.coerceIn(0, last)
        if (done) report(goal)
    }
    fun toggle() {
        if (playing) return rest(now)
        choosing = false
        if (now >= last) time = 0f
        playing = true
    }

    LaunchedEffect(playing, goal) {
        if (playing) {
            val end = Film.restAt(last)
            var before = withFrameNanos { it }
            while (time < end) {
                val frame = withFrameNanos { it }
                time = (time + (frame - before) / 1_000_000f * FASTER).coerceAtMost(end)
                before = frame
            }
            rest(last)
            ended()
        } else {
            animate(time, Film.restAt(goal), animationSpec = tween(SEEK_MS)) { value, _ -> time = value }
        }
    }
    val view = LocalView.current
    DisposableEffect(playing) {
        view.keepScreenOn = playing
        onDispose { view.keepScreenOn = false }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(vertical = 14.dp), Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = GUTTER), Arrangement.spacedBy(10.dp), Alignment.Top) {
            Column(Modifier.weight(1f)) {
                val clock by remember { derivedStateOf { textAt(realAt(time), CLOCK) } }
                Text(clock, color = Metro.Head, fontSize = 46.sp, lineHeight = 50.sp, fontWeight = FontWeight.Light)
                if (title != null) {
                    Box(Modifier.heightIn(min = 40.dp), Alignment.CenterStart) {
                        Text(title, color = Metro.Ink, fontSize = 16.sp, lineHeight = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else if (scan != null) {
                    Box(Modifier.tap(!playing && pickable, "choose another scan") { choosing = !choosing }.heightIn(min = 40.dp), Alignment.CenterStart) {
                        Small(textAt(scan.at, DAY) + if (playing) "" else if (choosing) ", close" else ", other scans ›", Metro.Ink)
                    }
                }
            }
            Column(Modifier.padding(top = 6.dp), horizontalAlignment = Alignment.End) {
                val devices by remember { derivedStateOf { film.presentAt(time).roundToInt() } }
                Text("$devices devices", fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Light, maxLines = 1, softWrap = false)
                film.paceText(now)?.let { Small(it, Metro.Ink) }
            }
        }
        if (choosing && pickable && scan != null) Box(Modifier.padding(horizontal = GUTTER)) { ScanPicker(scan, all, onScan) }
        Row(Modifier.fillMaxWidth().padding(horizontal = GUTTER), Arrangement.spacedBy(6.dp)) {
            CountBox("${film.newLately[now]} new in 30 s", Accent.CYAN.color, Modifier.weight(1f))
            CountBox("${film.goneLately[now]} gone in 30 s", Metro.Steel, Modifier.weight(1f))
        }
        Passings(film.passingsAt(now)) { if (playing) rest(now) else if (it != null) onDevice(it) }
        FilmTiles(film, { time }, now, Modifier.fillMaxWidth().weight(1f).padding(horizontal = GUTTER)) { if (playing) rest(now) else onGroup(it) }
        Column(Modifier.padding(horizontal = GUTTER), Arrangement.spacedBy(8.dp)) {
            Nearest(film, now) { if (playing) rest(now) else onDevice(it) }
            Box(Modifier.fillMaxWidth().heightIn(min = 60.dp), Alignment.CenterStart) {
                Crossfade(film.captionAt(now).let { it.text to it.strong }, animationSpec = tween(400), label = "caption") { (text, strong) ->
                    Text(text, color = if (strong) Metro.Strong else Metro.Ink, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Light, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Legend(Metro.Cobalt, "was there before")
                Legend(Accent.CYAN.color, "just came")
            }
            Timeline(film, { time }, now) { at, done -> rest(at, done) }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Small(textAt(realAt(0f), START))
                if (film.pace.any { it != null }) Legend(Accent.GREEN.color, "you move")
                if (film.tags.isNotEmpty()) Legend(Metro.Amber, "AirTag")
                Small(textAt(realAt(film.steps * STEP_MS.toFloat()), START))
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                PlayerButton("‹", "10 seconds back", Modifier.weight(1f)) { rest(now - 1) }
                PlayerButton(if (playing) "stop" else "play", null, Modifier.weight(2f)) { toggle() }
                PlayerButton("›", "10 seconds on", Modifier.weight(1f)) { rest(now + 1) }
                PlayerButton("list", "all that was heard at this moment", Modifier.weight(1.4f)) { rest(now); onList() }
            }
        }
    }
}

@Composable
private fun CountBox(text: String, color: Color, modifier: Modifier) = Box(modifier.background(color).heightIn(min = 40.dp).padding(horizontal = 10.dp), Alignment.CenterStart) {
    Text(text, color = Color.White, fontSize = 22.sp, lineHeight = 28.sp, maxLines = 1)
}

private val LINE = 34.dp

/** Who came and who went, the newest on top: it pushes the others down. Always as high, so that nothing below it jumps. */
@Composable
private fun Passings(lines: List<Passing>, onTap: (String?) -> Unit) {
    val list = rememberLazyListState()
    // Or the list would stay at the line that was on top, with the new ones out of sight.
    SideEffect { list.requestScrollToItem(0) }
    LazyColumn(Modifier.fillMaxWidth().height(LINE * LINES).padding(horizontal = GUTTER), list, userScrollEnabled = false) {
        items(lines, { "${it.step} ${it.came} ${it.text}" }) { one ->
            Row(Modifier.animateItem(tween(200), tween(200), null).fillMaxWidth().height(LINE).tap { onTap(one.id) }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Box(Modifier.width(54.dp).background(if (one.came) Accent.CYAN.color else Metro.Steel), Alignment.Center) {
                    Text(if (one.came) "new" else "gone", color = Color.White, fontSize = 17.sp, lineHeight = 26.sp)
                }
                Text(
                    if (one.count > 1) "${one.count}\u00A0×\u00A0${one.text}" else one.text, Modifier.weight(1f),
                    color = if (one.strong) Metro.Strong else Metro.Ink, fontSize = 22.sp, lineHeight = 28.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The strongest one, with a bar for its signal. */
@Composable
private fun Nearest(film: Film, step: Int, onOpen: (String) -> Unit) {
    val sight = film.nearest[step]
    val level = sight?.recentAt(step)
    val strength by animateFloatAsState(level?.let { ((it + 100) / 60f).coerceIn(0.03f, 1f) } ?: 0f, tween(800), label = "signal")
    Column(Modifier.fillMaxWidth().tap(sight != null) { sight?.let { onOpen(it.id) } }.heightIn(min = 48.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        Text(
            if (!film.moves) "which is nearest is not known in this scan" else if (sight == null || level == null) "nothing near" else "nearest, ${distanceText(level)}: ${sight.title}",
            fontSize = 18.sp, lineHeight = 23.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawRect(Metro.Bar)
            drawRect(Metro.Head, size = Size(size.width * strength, size.height))
        }
    }
}

@Composable
fun Legend(color: Color, text: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Canvas(Modifier.size(12.dp)) { drawRect(color) }
    Small(text, Metro.Ink)
}

/** Everything about the moment where the film was stopped. */
@Composable
fun MomentScreen(whole: Around, moment: Around, scan: Kept?, step: Int, at: Long? = null, rows: @Composable () -> Unit) = Page {
    val whenAt = at ?: scan?.let { it.at + Film.restAt(step).toLong() }
    Title(if (whenAt == null) "that moment" else "at ${textAt(whenAt, CLOCK)}")
    whole.route?.walkedAt(Route.middle(step))?.let { Small("$it m walked until then") }
    rows()
    whole.route?.let { RouteView(it, whole, moment, step) }
    Small("The nearest is the one with the strongest signal: its distance is only a rough guess. One that sends only now and then stays for up to 30 seconds after it was last heard, a network for 40: Android often gives only a part of them.")
    if (whole.sights.none { it.levels.isNotEmpty() }) {
        Small("This scan was made before Around kept the signal of each moment: it only knows the minutes, so what is nearest is not known for each moment.", Metro.Strong)
    }
}

/** The days that have scans, and the scans of the chosen day. Oldest first, as the time goes; it starts at the chosen one. */
@Composable
private fun ScanPicker(scan: Kept, all: List<Kept>, onScan: (Kept) -> Unit) {
    val days = remember(all) { all.map { it.day }.distinct().sorted() }
    val ofDay = remember(all, scan) { all.filter { it.day == scan.day }.sortedBy { it.at } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Chips(days, days.indexOf(scan.day), { it.format(DAY) }) { day -> all.nearestOn(day, scan)?.let(onScan) }
        Chips(ofDay, ofDay.indexOf(scan), { Instant.ofEpochMilli(it.at).atZone(ZoneId.systemDefault()).format(START) }, onScan)
    }
}

@Composable
fun <T> Chips(items: List<T>, chosen: Int, text: (T) -> String, onPick: (T) -> Unit) = LazyRow(
    Modifier.fillMaxWidth().selectableGroup(), rememberLazyListState(chosen.coerceAtLeast(0)), horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    itemsIndexed(items) { i, item ->
        val lit = i == chosen
        Box(
            Modifier.background(if (lit) Metro.Cobalt else Metro.Bar).selectable(lit, role = Role.Tab) { onPick(item) }.heightIn(min = 48.dp).padding(horizontal = 16.dp),
            Alignment.Center,
        ) { Text(text(item), color = if (lit) Color.White else Metro.Ink, fontSize = 18.sp) }
    }
}

@Composable
fun PlayerButton(text: String, spoken: String?, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.tap(label = spoken, onClick = onClick).background(Metro.Bar).heightIn(min = 52.dp).semantics { spoken?.let { contentDescription = it } },
    Alignment.Center,
) { Text(text, fontSize = 22.sp) }

/** Bars of who is there: taller is more. Above them the key moments, which a tap jumps to; below, when the phone moved. */
@Composable
private fun Timeline(film: Film, time: () -> Float, step: Int, onStep: (step: Int, done: Boolean) -> Unit) {
    val go by rememberUpdatedState(onStep)
    val steps = film.steps
    val most = film.present.max().coerceAtLeast(1)
    Canvas(
        Modifier.fillMaxWidth().height(88.dp)
            .semantics {
                contentDescription = "Moment of the scan"
                progressBarRangeInfo = ProgressBarRangeInfo(step.toFloat(), 0f..(steps - 1).toFloat())
                setProgress { go(it.toInt().coerceIn(0, steps - 1), true); true }
                customActions = film.moments.map { CustomAccessibilityAction(it.text) { go(it.step, true); true } }
            }
            .pointerInput(film) {
                fun at(x: Float) = (x / size.width * steps).toInt().coerceIn(0, steps - 1)
                awaitEachGesture {
                    val down = awaitFirstDown().also { it.consume() }
                    val x = down.position.x
                    var chosen = if (down.position.y < MARKS.toPx()) film.moments.minBy { abs((it.step + 0.5f) / steps * size.width - x) }.step else at(x)
                    go(chosen, false)
                    var dragging = false
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        dragging = dragging || abs(change.position.x - x) > viewConfiguration.touchSlop
                        if (dragging && at(change.position.x) != chosen) {
                            chosen = at(change.position.x)
                            go(chosen, false)
                        }
                    }
                    go(chosen, true)
                }
            },
    ) {
        val width = size.width / steps
        val bar = width * 0.86f
        val top = MARKS.toPx()
        val lane = 6.dp.toPx()
        val floor = size.height - lane - 3.dp.toPx()
        drawRect(Metro.Bar, Offset(0f, top), Size(size.width, floor - top))
        val head = time() / STEP_MS * width
        val high = floor - top - lane
        for (i in 0 until steps) {
            val x = i * width
            // What was already played is bright, the rest waits.
            val alpha = if (x <= head) 1f else 0.35f
            val all = high * film.present[i] / most
            val new = high * film.came[i] / most
            drawRect(Metro.Cobalt, Offset(x, floor - all + new), Size(bar, all - new), alpha)
            drawRect(Accent.CYAN.color, Offset(x, floor - all), Size(bar, new), alpha)
            if (i in film.tags) drawRect(Metro.Amber, Offset(x, top), Size(bar, lane * 0.7f), alpha)
            if (film.movedIn(i)) drawRect(Accent.GREEN.color, Offset(x, size.height - lane), Size(width, lane), alpha)
        }
        film.moments.forEach {
            val x = (it.step + 0.5f) * width
            val half = 5.dp.toPx()
            val shown = it.step <= step
            drawCircle(if (it.strong) Metro.Amber else Metro.Ink, half, Offset(x.coerceIn(half, size.width - half), top / 2), if (shown) 1f else 0.4f)
        }
        val line = 3.dp.toPx()
        drawRect(Metro.Ink, Offset((head - line / 2).coerceIn(0f, size.width - line), top * 0.8f), Size(line, size.height - top * 0.8f))
    }
}

private val MARKS = 28.dp
