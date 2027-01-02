package uk.co.ekult.around

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The pages, as text so that Android can keep them: "kind LOST", "device 12:34…". */
private const val HOME = "home"
private const val AIRTAGS = "airtags"
private const val KNOWN = "known"
private const val RADAR = "radar"
private const val WIFI = "wifi"
private const val USE = "use"
private const val SETTINGS = "settings"
private const val RECORDINGS = "recordings"
/** Followed by its start. */
private const val RECORDED = "recorded "
/** The same, but not a page itself: the way from the collection to something in a scan. */
private const val VIA = "via "
/** Followed by its start. */
private const val WALK = "walk "
private const val DAYS = "history"
private const val TIME = "time"
/** Behind the film: all that was heard in the moment where it was stopped. */
private const val MOMENT = "moment"
/** The film of several short scans: followed by their start times. */
private const val LAST = "last "
private const val ALONG = "along"
private const val ALWAYS = "always"
/** The hunt: four pages with a bar of their own. */
private const val NEW = "hunt new"
private const val FINDINGS = "hunt findings"
private const val MAP = "hunt map"
private const val STATS = "hunt stats"
/** What the short scans found by themselves. */
private const val DIARY = "by itself"
private const val MEDALS = "medals"
private const val BUSY = "busiest"
private const val NAMES = "network names"
private const val OPEN_WIFI = "open Wi-Fi"
/** With a name behind it. */
private const val NETWORK = "network "
/** Not a page: followed by the start of a scan and the step of it that the pages behind are about. */
private const val STEP = VIA + "step "
private const val ALL_TIME = "all time"
private const val WHAT = "what is around"
private const val MAKERS = "makers"
private const val WIFI_STATS = "Wi-Fi around"
private const val DAY = "through the day"
/** Behind a recording, as "find wilo". */
private const val REPORT = "report"
private const val FIND = "find "
private const val SPECIES_PAGE = "species "

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(canScan(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = canScan(context)
        onPauseOrDispose {}
    }
    if (!allowed) return AskScreen { allowed = canScan(context) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        withContext(Dispatchers.IO) {
            Recordings.load(context)
            History.load(context)
            Collection.load(context)
            Walks.load(context)
            News.load(context)
        }
        launch(Dispatchers.IO) { Recordings.packAll(context) }
        ListenService.goOn(context)
        if (History.isOn(context)) HistoryService.start(context)
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            Scanner.use(context, "screen", true)
            try {
                awaitCancellation()
            } finally {
                Scanner.use(context, "screen", false)
            }
        }
    }

    val now by Scanner.around.collectAsStateWithLifecycle()
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val kept by Recordings.all.collectAsStateWithLifecycle()
    val days by History.all.collectAsStateWithLifecycle()
    val album by Collection.album.collectAsStateWithLifecycle()
    val walks by Walks.all.collectAsStateWithLifecycle()
    // Also with each scan that arrives while the app is open: the pages keep themselves up to date. It can take a while after an update.
    LaunchedEffect(kept, days) { withContext(Dispatchers.IO) { TwinBook.fill(context); Collection.fill(context, kept, days); Guests.fill(context, days); Collection.readDaysAgain(context); Whereabouts.fill(context) } }
    // By itself, as the first time it reads all scans.
    LaunchedEffect(kept, days) { withContext(Dispatchers.IO) { NetNames.fill(context, kept, days) } }
    var path by rememberSaveable { mutableStateOf(listOf(HOME)) }
    val open = { page: String -> path = path + page }
    val asked by MainActivity.diary.collectAsStateWithLifecycle()
    LaunchedEffect(asked) {
        if (!asked) return@LaunchedEffect
        path = listOf(HOME, NEW, DIARY)
        MainActivity.diary.value = false
    }
    val back = { path = path.dropLast(1).dropLastWhile { it.startsWith(VIA) } }
    if (path.size > 1) BackHandler(onBack = back)
    val page = path.last()
    val lastToken = path.asReversed().firstNotNullOfOrNull(::lastOf)
    val lastKey = lastToken?.joinToString(",")
    // Behind the page of a recording, everything is about that recording.
    val chosen = path.asReversed().firstNotNullOfOrNull(::scanOf)?.let { at -> kept.find { it.at == at } ?: days.find { it.at == at }?.kept }
    val recorded by produceState<Around?>(null, chosen, hidden) {
        value = null
        if (chosen != null) {
            value = withContext(Dispatchers.IO) { Recordings.read(context, chosen.at) ?: History.read(context, chosen.at) }?.let { Scanner.explain(context, it, hidden) }
                ?: Around(recorded = true, problems = listOf("This scan cannot be read. Its file may be damaged."))
        }
    }
    // The last 10 minutes from the short scans of the history, one after another.
    val snapsReady = lastToken?.let { ids -> ids.all { id -> days.any { it.at == id } } } ?: false
    val recent by produceState<Recent?>(null, lastKey, hidden, snapsReady) {
        value = null
        if (lastToken != null) {
            value = withContext(Dispatchers.IO) {
                val loaded = lastToken.mapNotNull { at ->
                    val snap = days.find { it.at == at } ?: return@mapNotNull null
                    History.read(context, snap.at, log = false)?.let { recording ->
                        (snap.at to recording.length) to Scanner.explain(context, recording, hidden)
                    }
                }
                Recent.of(loaded.map { it.first }, loaded.map { it.second })
            }
        }
    }
    val whole = when {
        lastToken != null -> recent?.around ?: Around(recorded = true)
        path.any { scanOf(it) != null } -> recorded ?: Around(recorded = true)
        else -> now
    }
    val stepOf = path.lastOrNull { it.startsWith(STEP) }?.removePrefix(STEP)?.split(' ')
    var step by rememberSaveable(chosen?.at, lastKey) { mutableIntStateOf(stepOf?.takeIf { it[0].toLongOrNull() == chosen?.at }?.get(1)?.toIntOrNull() ?: 0) }
    // Behind the page of the time, only about the moment chosen there.
    val around = remember(whole, step, TIME in path || stepOf != null, lastKey) { if (TIME in path || stepOf != null || lastKey != null) whole.at(step) else whole }
    val done = finished(kept)
    val from = path.dropLast(1).lastOrNull { !it.startsWith(VIA) }?.let(::titleOf).orEmpty()
    // From one page of the hunt to another: they do not pile up, so the way back is always the first page.
    val huntBar = @Composable { HuntBar(page) { tab -> path = path.dropLast(1) + tab } }
    // Each page comes back where it was left.
    rememberSaveableStateHolder().SaveableStateProvider(path.joinToString("|")) {
        when {
            page == RECORDINGS -> RecordingsScreen(finished(kept), walks, { open(WALK + it.at) }) { open(RECORDED + it.at) }
            page.startsWith(WALK) -> WalkScreen(
                walks.find { it.at == page.removePrefix(WALK).toLongOrNull() }, finished(kept), album,
                { path = path + (RECORDED + it.at) + TIME }, { open(RECORDED + it.at) }, { open(SPECIES_PAGE + it.id) },
            )
            page == DAYS -> HistoryScreen { open(RECORDED + it.at) }
            page.startsWith(RECORDED) -> RecordedScreen(around, chosen, walks.any { chosen?.at in it.parts }, open)
            page == TIME -> TimeScreen(
                whole, chosen, finished(kept), step, { step = it },
                // The same page about another scan.
                { other -> path = path.about(other.at) }, { open("device $it") }, { open(if (it == Group.WIFI) WIFI else "group ${it.name}") }, { open(MOMENT) },
                // A walk goes on with its next scan.
                onEnd = { chosen?.let { walks.after(it.at, done) }?.let { next -> path = path.about(next.at) } },
            )
            page.startsWith(LAST) -> TimeScreen(
                whole, null, emptyList(), step, { step = it }, {},
                { open("device $it") }, { open(if (it == Group.WIFI) WIFI else "group ${it.name}") }, { open(MOMENT) },
                clock = { at -> recent?.clock(at) ?: 0L },
                title = recent?.let { "${it.scans} short scans of 30 s; gaps skipped" } ?: "last 10 minutes",
                pickable = false,
            )
            page == MOMENT -> MomentScreen(
                whole, around, chosen, step,
                at = if (lastKey != null) recent?.clock(Film.restAt(step)) else null,
            ) {
                if (around.sights.isNotEmpty()) OpenRow("radar", listOf(Say("${around.sights.size} devices at this moment"))) { open(RADAR) }
                Found(around, open)
            }
            page == RADAR -> {
                val at = chosen?.at?.takeIf { around.moment }
                val crowd = at?.let { album.hauls.find { it.at == at } }?.crowd?.takeIf { it.step == step }
                RadarScreen(
                    around, (at?.let { it + Film.restAt(step).toLong() } ?: recent?.clock(Film.restAt(step))?.takeIf { lastKey != null })?.let { Kept(it, 0, 0).whenText },
                    crowd?.place?.let { Mark(at, "${album.busiest.indexOfFirst { one -> one.at == at } + 1}", it) }, hidden, { open(TIME) }.takeIf { at != null && TIME !in path }, { open("router $it") },
                ) { open("device $it") }
            }
            page == BUSY -> BusyScreen(album, finished(kept)) { at, crowd -> path = path + (VIA + at) + "$STEP$at ${crowd.step}" + RADAR }
            page == NAMES -> NamesScreen(now, { open(OPEN_WIFI) }) { open(NETWORK + it) }
            page == OPEN_WIFI -> OpenWifiScreen(now) { open(NETWORK + it) }
            page.startsWith(NETWORK) -> NamePage(page.removePrefix(NETWORK), now, from, back)
            page == WIFI -> WifiScreen(around) { open("router $it") }
            // The same page, with the most used first: from the report.
            page == USE -> WifiScreen(around, usedFirst = true) { open("router $it") }
            page == SETTINGS -> SettingsScreen()
            page == NEW -> NewScreen(album, walks, huntBar, { open(DIARY) }, { open(MEDALS) }, { open(BUSY) }, { open(NAMES) }, { open(WALK + it) }, { path = path + (VIA + it) + REPORT }) { open(SPECIES_PAGE + it.id) }
            page == FINDINGS -> FindingsScreen(album, huntBar) { open(SPECIES_PAGE + it.id) }
            page == MAP -> RareMapScreen(album, huntBar, { open(OPEN_WIFI) }) { open(SPECIES_PAGE + it.id) }
            page == STATS -> HuntStatsScreen(album, huntBar, open)
            page == DIARY -> DiaryScreen(album, days, { open(DAYS) }, { open(RECORDED + it) }) { open(SPECIES_PAGE + it.id) }
            page == MEDALS -> MedalsScreen(album, walks)
            page == WHAT -> WhatScreen(album)
            page == MAKERS -> MakersScreen(album)
            page == WIFI_STATS -> WifiStatsScreen(album)
            page == DAY -> DayStatsScreen(album)
            page == ALL_TIME -> AllTimeScreen(album)
            page == REPORT -> ReportScreen(around, chosen, album, open)
            page.startsWith(FIND) -> FindScreen(page.removePrefix(FIND), around, album, chosen?.at, open)
            page.startsWith(SPECIES_PAGE) -> speciesOf(page.removePrefix(SPECIES_PAGE))?.let { SpeciesScreen(it, album, from, back) { at, page -> path = path + (VIA + at) + page } }
            page == AIRTAGS -> ListScreen(
                "AirTags", "An AirTag away from its owner says what it is. With its owner near it says almost nothing, so those are only probable. Its address changes, so the same one may come back as another.",
                around.sights.filter { it.meaning.airTag }, around,
                if (around.recorded) "None was heard." else "No AirTag is heard now. Wait a little: tags do not send all the time.",
            ) { open("device $it") }
            page == ALWAYS -> ListScreen(
                "all the time", "Heard in every minute. If you were on the move, they moved with you: your own things, those of somebody with you, or of others on the same way. If you stayed, they were just there.",
                around.sights.filter { it.minutes.countOneBits() >= minutesIn(around.at) }, around, "Nothing was heard in every minute.",
            ) { open("device $it") }
            page == ALONG -> ListScreen(
                "went along with you", "They were close to you at places more than $ALONG_METRES m apart: so they moved too. Your own things, those of somebody with you, or of others on the same way.",
                around.sights.filter { wentAlong(it, around.route) }, around, "Nothing. Only a device that keeps its address for the whole way can be noticed.",
            ) { open("device $it") }
            page == KNOWN -> ListScreen(
                "can be recognised", "They say a name, or send from an address that stays the same. Whoever listens in two places, such as a chain of shops, can tell that it is the same device. The others change their address every few minutes to avoid this.",
                around.sights.filter { it.recognisable }, around,
            ) { open("device $it") }
            page.startsWith("kind ") -> Kind.valueOf(page.removePrefix("kind ")).let { kind ->
                ListScreen(kind.label, kind.about, around.sights.filter { it.meaning.kind == kind }, around) { open("device $it") }
            }
            page.startsWith("group ") -> Group.valueOf(page.removePrefix("group ")).let { group ->
                ListScreen(group.label, group.about, around.sights.filter { it.meaning.kind in group.kinds }, around) { open("device $it") }
            }
            page.startsWith("device ") -> page.removePrefix("device ").let { id ->
                // One that is gone at the chosen moment: what the whole scan knows of it.
                DevicePage(id, if (around.sights.any { it.id == id }) around else whole, from, back)
            }
            page.startsWith("router ") -> RouterPage(page.removePrefix("router "), around, from, back)
            else -> Now(
                around, finished(kept), { path = path + (RECORDED + it.at) + TIME },
                { scans -> if (scans.isNotEmpty()) path = path + (LAST + scans.joinToString(",") { it.at.toString() }) },
                open,
            )
        }
    }
}

/** Without the one that is being made. */
@Composable
private fun finished(kept: List<Kept>): List<Kept> {
    val until by ListenService.until.collectAsStateWithLifecycle()
    val walking by ListenService.walks.collectAsStateWithLifecycle()
    return if (until == null && walking == null) kept else kept.filter { it.at != Scanner.tapeAt }
}

/** The same pages about another scan. */
private fun List<String>.about(at: Long) = map { page -> if (scanOf(page) == null) page else (if (page.startsWith(VIA)) VIA else RECORDED) + at }

/** The start of the scan that the pages behind this one are about. */
private fun scanOf(page: String) = listOf(RECORDED, VIA).firstNotNullOfOrNull { if (page.startsWith(it)) page.removePrefix(it).toLongOrNull() else null }

/** The starts of the short scans of a film of the last minutes, or null. */
private fun lastOf(page: String): List<Long>? =
    if (page.startsWith(LAST)) page.removePrefix(LAST).split(',').mapNotNull { it.toLongOrNull() }.takeIf { it.isNotEmpty() } else null

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
private fun clockAt(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(CLOCK)

private fun titleOf(page: String) = if (page.startsWith("kind ")) Kind.valueOf(page.removePrefix("kind ")).label else if (page.startsWith("group ")) Group.valueOf(page.removePrefix("group ")).label else if (page.startsWith(RECORDED)) "the scan" else if (page.startsWith(WALK)) "the walk" else if (page.startsWith(LAST)) "last 10 minutes" else if (page.startsWith(FIND)) speciesOf(page.removePrefix(FIND))?.name.orEmpty() else if (page.startsWith(SPECIES_PAGE)) speciesOf(page.removePrefix(SPECIES_PAGE))?.name.orEmpty() else when (page) {
    KNOWN -> "can be recognised"
    AIRTAGS -> "AirTags"
    WIFI -> "networks"
    USE -> "networks"
    HOME -> "now"
    ALWAYS -> "all the time"
    TIME -> "travel in time"
    NEW -> "new"
    FINDINGS -> "findings"
    MAP -> "map"
    STATS -> "stats"
    MOMENT -> "that moment"
    BUSY -> "busiest moments"
    ALONG -> "went along with you"
    else -> page
}

@Composable
private fun Now(around: Around, kept: List<Kept>, onPlay: (Kept) -> Unit, onPlayLast: (List<Snap>) -> Unit, open: (String) -> Unit) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val until by ListenService.until.collectAsStateWithLifecycle()
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val walks by Walks.all.collectAsStateWithLifecycle()
    val on by History.on.collectAsStateWithLifecycle()
    val days by History.all.collectAsStateWithLifecycle()
    val recent = remember(days) { Recent.lastTen(days, System.currentTimeMillis()) }
    Column(Modifier.safeDrawingPadding()) {
        LoadingDots(around.sights.isEmpty() || around.wifiAt == null)
        Column(
            Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()).padding(GUTTER, 12.dp),
            Arrangement.spacedBy(22.dp),
        ) {
            Title("around you now")
            around.problems.forEach { Body(it, warning = true) }
            if (until == null) WalkBlock()
            ListenBlock(kept, walks, recent, onPlay, { open(WALK + it.at) }, { onPlayLast(Recent.lastTen(days, System.currentTimeMillis())) }) { open(RECORDINGS) }
            val album by Collection.album.collectAsStateWithLifecycle()
            OpenRow(
                "collection: ${album.caught.size} of ${SPECIES.size}",
                listOfNotNull(newsText(album)?.let { Say("by itself: $it", strong = true) }, Say(album.hauls.lastOrNull()?.let { "new in the last ${if (walks.any { walk -> it.at in walk.parts }) "walk" else "scan"}: ${freshText((walks.find { walk -> it.at in walk.parts }?.parts ?: listOf(it.at)).flatMap(album::newIn))}" } ?: "a hunt for rare things: a walk starts it", quiet = album.hauls.isEmpty())),
            ) { open(NEW) }
            val today = remember(days) { days.count { it.day == LocalDate.now() } }
            OpenRow("history", listOf(Say(if (on) "a short scan every $SNAP_MINUTES minutes, $today today" else "off: it can scan every $SNAP_MINUTES minutes by itself", quiet = !on))) { open(DAYS) }
            Found(around, open)
            if (around.sights.isEmpty() && around.problems.isEmpty()) Body("Listening…")
        }
        BarMenu(
            menu,
            items = listOf(
                (if (hidden) "show names" else "hide names, to show it to others") to { menu = false; Hide.set(context, !hidden) },
                "settings" to { menu = false; open(SETTINGS) },
            ),
        )
        AppBar(
            listOf(
                BarAction(R.drawable.ic_radar, "radar") { open(RADAR) },
                BarAction(R.drawable.ic_wifi, "networks") { open(WIFI) },
                BarAction(R.drawable.ic_hunt, "hunting") { open(NEW) },
            ),
        ) { menu = !menu }
    }
}

/** What is there, in rows that open their list: the same for now and for a recording. */
@Composable
private fun Found(around: Around, open: (String) -> Unit) {
    val kinds = remember(around) { around.sights.groupBy { it.meaning.kind }.toSortedMap() }
    AirTagRow(around) { open(AIRTAGS) }
    val known = around.sights.filter { it.recognisable }
    if (around.sights.isNotEmpty()) {
        OpenRow(
            "${known.size} of ${around.sights.size} can be recognised",
            listOf(Say("${known.count { it.name != null }} say their name"), Say("the others hide who they are", quiet = true)),
        ) { open(KNOWN) }
    }
    // Scans until 31 Dec 2026 do not say when each network was heard.
    if (!around.moment || around.wifiAt != null) {
        WifiRow(around) { open(WIFI) }
    }
    if (kinds.isNotEmpty()) Small("bluetooth, by kind")
    kinds.forEach { (kind, sights) ->
        val examples = sights.sortedByDescending { it.level }.map { it.title }.distinct()
        OpenRow(
            "${kind.label}: ${sights.size}",
            listOf(Say(examples.take(3).joinToString() + if (examples.size > 3) "…" else ""), Say("the nearest: ${sights.maxBy { it.level }.nearness}", quiet = true)),
            strong = kind == Kind.LOST || kind == Kind.DRONE,
        ) { open("kind ${kind.name}") }
    }
}

/** How long the 10 minutes still take, or what they found. Nothing before the first time. */
@Composable
private fun ListenBlock(kept: List<Kept>, walks: List<Walk>, recent: List<Snap>, onPlay: (Kept) -> Unit, onWalk: (Walk) -> Unit, onPlayLast: () -> Unit, onOpen: () -> Unit) {
    val context = LocalContext.current
    val until by ListenService.until.collectAsStateWithLifecycle()
    val end = until
    if (end != null) {
        val left by produceState(end - SystemClock.elapsedRealtime(), end) {
            while (true) {
                value = end - SystemClock.elapsedRealtime()
                delay(1_000)
            }
        }
        Body("Listening, ${span(left)} left. You can turn the screen off and put the phone away.")
        SmallButton("Stop now, and see what it heard") {
            ListenService.stop(context)
            onOpen()
        }
        return
    }
    kept.firstOrNull()?.let { last ->
        val walk = walks.find { last.at in it.parts }
        if (walk == null) OpenRow("play the last ${span(last.length)}", listOf(Say("${last.whenText}, ${last.devices} addresses"))) { onPlay(last) }
        else OpenRow(if (walk.end == null) "this walk, until now" else "the last walk", listOf(Say("${walk.scans(kept).first().whenText}, ${metresText(walk.metres)}"))) { onWalk(walk) }
    }
    if (recent.isNotEmpty()) {
        val first = recent.first()
        val last = recent.last()
        OpenRow(
            "play the last 10 minutes from the 5-minute scans",
            listOf(Say("${recent.size} short scans, ${clockAt(first.at)} to ${clockAt(last.at + last.length)}")),
        ) { onPlayLast() }
    }
    if (kept.isNotEmpty()) OpenRow("all scans: ${kept.size}", listOf(Say("each with what it heard in total", quiet = true))) { onOpen() }
}

@Composable
private fun RecordingsScreen(kept: List<Kept>, walks: List<Walk>, onWalk: (Walk) -> Unit, onOpen: (Kept) -> Unit) = Page {
    Title("all scans")
    Small("They are kept until you remove the app, only on this phone.")
    if (kept.isEmpty()) Body("None yet.")
    // A walk is one line, at the place of its first scan.
    val parts = remember(walks) { walks.flatMapTo(HashSet()) { it.parts } }
    val rows = remember(kept, walks) {
        (walks.mapNotNull { walk -> walk.scans(kept).takeIf { it.isNotEmpty() }?.let { it.first().at to (walk to it) } } + kept.filter { it.at !in parts }.map { it.at to (null to listOf(it)) })
            .sortedByDescending { it.first }
    }
    rows.forEach { (_, row) ->
        val (walk, scans) = row
        if (walk != null) WalkRow(walk, scans) { onWalk(walk) }
        else scans.first().let { one -> OpenRow(one.whenText, listOf(Say("${one.devices} addresses in ${span(one.length)}"))) { onOpen(one) } }
    }
}

@Composable
private fun RecordedScreen(around: Around, recording: Kept?, ofWalk: Boolean, open: (String) -> Unit) = Page {
    val short = recording != null && recording.length < 60_000
    Title(if (ofWalk) "part of a walk" else if (short) "a short scan" else "10 minutes")
    if (recording == null) {
        Body("It is not there any more.")
        return@Page
    }
    Small("Heard on ${recording.whenText}, during ${span(recording.length)}. Phones change their address meanwhile, so one device may count twice.")
    if (around.at == 0L) {
        Body(around.problems.firstOrNull() ?: "Reading…")
        return@Page
    }
    if (!short) OpenRow("report", listOf(Say("the rarest things, and what happened"))) { open(REPORT) }
    if (!short) OpenRow("travel in time", listOf(Say("what was around at each moment", quiet = true))) { open(TIME) }
    around.route?.let { route ->
        Body(wayText(route.pace) + ".")
        val along = around.sights.count { wentAlong(it, route) }
        OpenRow("$along went along with you", listOf(Say("close to you at places more than $ALONG_METRES m apart", quiet = true)), strong = around.sights.any { it.meaning.kind == Kind.LOST && wentAlong(it, route) }) { open(ALONG) }
    }
    val always = around.sights.count { it.minutes.countOneBits() >= minutesIn(around.at) }
    if (minutesIn(around.at) > 1) {
        OpenRow("$always all the time", listOf(Say("if you were on the move, they moved with you", quiet = true))) { open(ALWAYS) }
    }
    Found(around, open)
}

/** Always there, also with none: the user asked for it. */
@Composable
private fun AirTagRow(around: Around, onClick: () -> Unit) {
    val tags = around.sights.filter { it.meaning.airTag }
    val away = tags.count { it.meaning.kind == Kind.LOST }
    val near = tags.size - away
    OpenRow(
        when (tags.size) {
            0 -> "no AirTags"
            1 -> "1 AirTag"
            else -> "${tags.size} AirTags"
        },
        listOfNotNull(
            Say("$away away from ${if (away == 1) "its owner" else "their owners"}").takeIf { away > 0 },
            Say("$near probable, with the owner near", quiet = true).takeIf { near > 0 },
            Say(if (around.recorded) "none was heard" else "none heard now", quiet = true).takeIf { tags.isEmpty() },
        ),
        strong = away > 0, onClick,
    )
}

@Composable
private fun WifiRow(around: Around, onClick: () -> Unit) {
    val routers = remember(around.points) { routersOf(around.points) }
    val open = routers.count { it.guard == Guard.OPEN }
    val devices = routers.mapNotNull { it.devices }.takeIf { it.isNotEmpty() }?.sum()
    OpenRow(
        if (around.wifiAt == null) "networks" else "${routers.size} Wi-Fi boxes",
        if (around.wifiAt == null) {
            listOf(Say("listening…", quiet = true))
        } else {
            listOfNotNull(
                devices?.let { Say("$it devices connected to them") },
                Say(if (open == 0) "all protected" else "$open without a password"),
                Say("how busy each one is, and all it tells", quiet = true),
            )
        },
        onClick = onClick,
    )
}

/** The bar of the hunt, with the open page filled. */
@Composable
private fun HuntBar(page: String, onTab: (String) -> Unit) = AppBar(
    listOf(NEW to R.drawable.ic_new, FINDINGS to R.drawable.ic_findings, MAP to R.drawable.ic_map, STATS to R.drawable.ic_stats)
        .map { (tab, icon) -> BarAction(icon, titleOf(tab), chosen = tab == page) { if (tab != page) onTab(tab) } },
)

/** A page that scrolls, above its [bar] if it has one. */
@Composable
fun Page(bar: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().safeDrawingPadding()) {
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(GUTTER, 16.dp),
        Arrangement.spacedBy(18.dp), content = content,
    )
    bar()
}

@Composable
private fun AskScreen(onAnswer: () -> Unit) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        refused = !canScan(context)
        onAnswer()
    }
    Page {
        Title("around")
        Body("What your phone can hear around it, and you cannot: the devices and networks near you, and what they say about themselves.")
        Body("Android asks for two permissions: nearby devices, and the precise location, because networks can tell where you are. Around reads your position only during a walk, and every 15 minutes with the history on, to show how far you walked and what went along.")
        Small("It only listens. The internet is used for one thing: the map in the collection, whose server sees which area you look at. Nothing that was heard is sent. Nothing is kept, except what it hears when you switch on a walk or the history: that stays on the phone until you remove the app. The collection of types, with the places where you found them, stays until you erase it.")
        BigButton("Allow") { ask.launch(PERMISSIONS) }
        if (refused) {
            Body("Not everything was allowed. The location must be \"precise\".", warning = true)
            SmallButton("Open Android's settings") {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
            }
        }
    }
}
