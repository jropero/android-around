package uk.co.ekult.around

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val DATE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private fun local(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
private fun clock(at: Long) = local(at).format(CLOCK)

private const val FEW_WATCHES = 6
private const val FEW_GUESTS = 12

@Composable
private fun Progress(part: Float) = Box(Modifier.fillMaxWidth().height(10.dp).background(Metro.Bar)) {
    Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(Metro.Strong))
}

/** The rank, and how far the next one is. */
@Composable
fun RankBlock(album: Album) {
    val points = remember(album) { pointsOf(album.caught) }
    val rank = Rank.of(points)
    val next = rank.next
    Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            Text(rank.label, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Light, color = Metro.Strong)
            Text("${countText(points)} points", fontSize = 20.sp, lineHeight = 30.sp)
        }
        if (next != null) {
            Progress((points - rank.from).toFloat() / (next.from - rank.from))
            Small("${countText(next.from - points)} more to ${next.label}. A new type gives " + Grade.entries.joinToString { "${it.points}" } + " points, by how rare it is.")
        }
    }
}

/** What the short scans found since the user last looked, or null. */
@Composable
fun newsText(album: Album): String? {
    val book by Guests.book.collectAsStateWithLifecycle()
    val looked by News.looked.collectAsStateWithLifecycle()
    val types = album.firstByHistory.count { it.first > looked }
    val guests = book.guests.count { it.at > looked }
    if (types + guests == 0) return null
    return listOfNotNull(
        if (types == 0) null else if (types == 1) "1 new type" else "$types new types",
        if (guests == 0) null else if (guests == 1) "1 newcomer" else "$guests newcomers",
    ).joinToString(" and ") + " since you last looked"
}

@Composable
fun DiaryRow(album: Album, onOpen: () -> Unit) {
    val on by History.on.collectAsStateWithLifecycle()
    val news = newsText(album)
    OpenRow(
        "while you slept, and by day",
        listOf(
            if (news != null) Say(news, strong = true)
            else Say(if (on) "nothing new since you last looked" else "the history is off: it finds things by itself", quiet = true),
        ),
        onClick = onOpen,
    )
}

@Composable
fun WantedBlock(album: Album, onType: (Species) -> Unit) {
    val wanted = remember(album) { wantedAt(System.currentTimeMillis(), album) }
    if (wanted.isEmpty()) return
    Heading("wanted this week")
    Small("Until Sunday. Public places only, and walking past is enough.")
    wanted.forEach { one ->
        Row(Modifier.fillMaxWidth().tap { onType(one.species) }.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Box(Modifier.size(72.dp).background(if (one.caught != null) one.species.grade.color else Metro.Bar), Alignment.Center) {
                Picture(one.species, if (one.caught != null) one.species.grade.ink else Metro.Ink, Modifier.size(48.dp))
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text(one.species.name, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Light)
                when {
                    one.caught != null -> Small("caught on ${local(one.caught).format(DATE)}", Metro.Strong)
                    album.isSeen(one.species) -> Small("seen already: one more sign is missing", Metro.Strong)
                }
                Small("${one.species.grade.label}, ${one.species.grade.points} points")
                if (one.caught == null) whereOf(one.species)?.let { Small("try $it") }
            }
        }
    }
}

/** Each medal has its own. */
private fun accentOf(medal: Medal) = when (medal.name) {
    "first rare" -> Accent.COBALT
    "first very rare" -> Accent.VIOLET
    "first legendary" -> Accent.AMBER
    "25 types" -> Accent.TEAL
    "50 types" -> Accent.EMERALD
    "75 types" -> Accent.ORANGE
    "100 types" -> Accent.YELLOW
    "a whole set" -> Accent.MAGENTA
    "rich walk" -> Accent.LIME
    "on the list" -> Accent.RED
    "by itself" -> Accent.CYAN
    "night shift" -> Accent.INDIGO
    "5 km" -> Accent.GREEN
    "25 km" -> Accent.BROWN
    "100 km" -> Accent.STEEL
    "in the crowd" -> Accent.PINK
    "far from everybody" -> Accent.OLIVE
    else -> Accent.TAUPE
}.color

private fun inkOn(color: Color) = if (contrast(Color.White, color) >= 3f) Color.White else Color.Black

private const val MEDALS_IN_ROW = 2
private const val SHINE_MS = 900
/** All around. */
private const val RING = 360f

/** What was won, and what is still to win. A tap turns a medal over: its other side says what it is for. */
@Composable
fun MedalsScreen(album: Album, walks: List<Walk>) = Page {
    val medals = remember(album, walks) { medalsOf(album, outingsOf(album, walks), System.currentTimeMillis()) }
    val (won, open) = medals.partition { it.at != null }
    Title("medals")
    Column(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(8.dp)) {
        Text("${won.size} of ${medals.size} won", fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Light, color = Metro.Strong)
        // One stripe for each, in its colour.
        Row(Modifier.fillMaxWidth().height(12.dp), Arrangement.spacedBy(3.dp)) {
            (won.sortedBy { it.at } + open).forEach { one -> Box(Modifier.weight(1f).fillMaxHeight().background(if (one.at != null) accentOf(one) else Metro.Bar)) }
        }
    }
    Small("Tap one to turn it over.")
    MedalGrid(won.sortedByDescending { it.at })
    if (open.isNotEmpty()) Heading("still to win")
    MedalGrid(open.sortedByDescending { it.have.toFloat() / it.goal })
}

@Composable
private fun MedalGrid(list: List<Medal>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    list.withIndex().chunked(MEDALS_IN_ROW).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            row.forEach { (i, one) -> key(one.name) { MedalTile(one, i, Modifier.weight(1f)) } }
            repeat(MEDALS_IN_ROW - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun MedalTile(one: Medal, index: Int, modifier: Modifier) {
    val color = accentOf(one)
    val won = one.at != null
    val ink = if (won) inkOn(color) else Metro.Ink
    var back by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (back) 1f else 0f, tween(420), label = "turn")
    // They come up one after the other, and light runs over the ones that were won.
    val come = remember { Animatable(0f) }
    val shine = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 70L)
        come.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 320f))
        if (won) shine.animateTo(1f, tween(SHINE_MS, easing = LinearEasing))
    }
    val done = when {
        won -> "won on ${local(one.at).format(DATE)}"
        one.goal > 1 -> "${countText(one.have)} of ${countText(one.goal)} ${one.unit}".trim()
        else -> "not yet"
    }
    Box(
        modifier.aspectRatio(1f).graphicsLayer {
            rotationY = if (turn < 0.5f) turn * 180 else (turn - 1) * 180
            cameraDistance = 14f * density
            scaleX = come.value
            scaleY = come.value
        }.tap { back = !back }.background(if (won) color else Metro.Bar).clearAndSetSemantics { contentDescription = "${one.name}: ${one.about} $done" },
    ) {
        if (turn >= 0.5f) {
            Column(Modifier.fillMaxSize().padding(14.dp), Arrangement.SpaceBetween) {
                // Of a set that was won, the sentence on the one that is open now would be wrong.
                Text(if (won) one.about.substringBefore(" The nearest") else one.about, fontSize = 18.sp, lineHeight = 23.sp, color = ink)
                Text(done, fontSize = 16.sp, lineHeight = 20.sp, color = ink)
            }
            return@Box
        }
        Column(Modifier.fillMaxSize().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
            MedalPicture(one, color, ink, Modifier.size(104.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(one.name, fontSize = 19.sp, lineHeight = 23.sp, color = ink, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (won) local(one.at).format(DATE) else done, fontSize = 14.sp, lineHeight = 18.sp, color = if (won) ink else Metro.Muted)
            }
        }
        if (shine.value > 0f && shine.value < 1f) {
            Canvas(Modifier.fillMaxSize().clipToBounds()) {
                val wide = size.width * 0.28f
                val x = -size.width + shine.value * 2.6f * size.width
                drawPath(
                    Path().apply { moveTo(x + size.height / 2, 0f); lineTo(x + size.height / 2 + wide, 0f); lineTo(x + wide, size.height); lineTo(x, size.height); close() },
                    Color.White.copy(alpha = 0.3f),
                )
            }
        }
    }
}

/** A disc on a ribbon if it was won; if not, a ring in its colour that fills as it comes nearer. */
@Composable
private fun MedalPicture(one: Medal, color: Color, ink: Color, modifier: Modifier) {
    val path = remember(one.name) { PathParser().parsePathString(pictureOf(one)).toPath() }
    val won = one.at != null
    Canvas(modifier) {
        val middle = Offset(size.width / 2, size.height * if (won) 0.6f else 0.5f)
        val radius = size.width * if (won) 0.38f else 0.42f
        if (won) {
            // Two ends of the ribbon, which cross behind the disc.
            val band = size.width * 0.2f
            for (side in listOf(-1, 1)) drawPath(
                Path().apply {
                    val top = middle.x + side * size.width * 0.3f
                    moveTo(top - band / 2, 0f); lineTo(top + band / 2, 0f); lineTo(middle.x + band / 2, middle.y); lineTo(middle.x - band / 2, middle.y); close()
                },
                ink.copy(alpha = if (side < 0) 0.45f else 0.7f),
            )
            drawCircle(ink, radius, middle)
            drawCircle(color, radius * 0.88f, middle, style = Stroke(2.dp.toPx()))
        } else {
            val line = Stroke(6.dp.toPx(), cap = StrokeCap.Butt)
            val corner = Offset(middle.x - radius, middle.y - radius)
            drawCircle(Metro.Faint.copy(alpha = 0.4f), radius, middle, style = line)
            drawArc(color, -90f, RING * (one.have.toFloat() / one.goal).coerceIn(0f, 1f), false, corner, Size(radius * 2, radius * 2), style = line)
        }
        val side = radius * 1.15f
        translate(middle.x - side / 2, middle.y - side / 2) {
            scale(side / 24, side / 24, Offset.Zero) { drawPath(path, color, style = Stroke(1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
    }
}

/** What the short scans found by themselves, night by night and day by day. */
@Composable
fun DiaryScreen(album: Album, snaps: List<Snap>, onSet: () -> Unit, onScan: (Long) -> Unit, onType: (Species) -> Unit) = Page {
    val context = LocalContext.current
    val book by Guests.book.collectAsStateWithLifecycle()
    val looked by News.looked.collectAsStateWithLifecycle()
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val on by History.on.collectAsStateWithLifecycle()
    // Marked as new as long as the page is open, and then not any more.
    LaunchedEffect(album, book) { News.look(context) }
    DisposableEffect(Unit) { onDispose { News.load(context) } }
    Title("by itself")
    if (!on) OpenRow("the history is off", listOf(Say("switch it on, and a short scan every $SNAP_MINUTES minutes looks for new things", strong = true)), onClick = onSet)
    Small("What the short scans found while you did nothing. A newcomer has never been heard before, at a place you have known for a day or longer. Most phones and tags change their address, so they cannot be told from others and are left out.")
    val watches = remember(album, book, snaps) { watchesOf(album, book.guests, snaps.map { it.at }) }
    if (watches.isEmpty()) Body("No short scan yet.")
    var all by rememberSaveable { mutableStateOf(false) }
    watches.take(if (all) watches.size else FEW_WATCHES).forEach { one -> key(one.night, one.date) { WatchBlock(one, album, book, looked, hidden, onScan, onType) } }
    if (!all && watches.size > FEW_WATCHES) SmallButton("Show all ${watches.size}") { all = true }
}

@Composable
private fun WatchBlock(one: Watch, album: Album, book: Guestbook, looked: Long, hidden: Boolean, onScan: (Long) -> Unit, onType: (Species) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Column {
        Heading(if (one.night) "night to ${one.date.format(DATE)}" else one.date.format(DATE))
        if (one.scans.isNotEmpty()) Small("${scans(one.scans.size)}, ${clock(one.scans.first())} to ${clock(one.scans.last())}")
        if (one.night && isPaused(one.date.atStartOfDay())) Small("None from 0:00 to 7:00 until 7 January, because Ping measures its battery use then.")
    }
    if (one.isQuiet) Small(if (one.night) "A quiet night: nothing new." else "Nothing new.")
    if (one.fresh.isNotEmpty()) {
        Small("new in the collection, +${pointsOf(one.fresh)} points", Metro.Strong)
        CaughtTiles(one.fresh, album, onType)
    }
    var all by rememberSaveable { mutableStateOf(false) }
    one.guests.take(if (all) one.guests.size else FEW_GUESTS).forEach { guest ->
        val met = book.known[guest.key]
        val stayed = if (met == null || met.times < 2) "heard only once" else "heard in ${scans(met.times)}, last on ${local(met.last).format(DATE)}, ${clock(met.last)}"
        OpenRow(
            guest.title(hidden),
            listOfNotNull(
                Say("new to you", strong = true).takeIf { guest.at > looked },
                Say(listOfNotNull(clock(guest.at), if (guest.name == null || hidden) guest.kind?.label else guest.what).joinToString()),
                Say(stayed, quiet = true),
            ),
        ) { onScan(guest.at) }
    }
    if (!all && one.guests.size > FEW_GUESTS) SmallButton("Show all ${one.guests.size}") { all = true }
}
