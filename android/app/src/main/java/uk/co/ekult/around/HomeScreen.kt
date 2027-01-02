package uk.co.ekult.around

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(canScan(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = canScan(context)
        onPauseOrDispose {}
    }
    if (allowed) AllPages() else AskScreen { allowed = canScan(context) }
}

/** Reads what is saved, goes on with what Android cut off, and listens while the app is on screen. */
@Composable
private fun Begin() {
    val context = LocalContext.current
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
}

/** Also with each scan that arrives while the app is open: the pages keep themselves up to date. It can take a while after an update. */
@Composable
private fun KeepUp(kept: List<Kept>, days: List<Snap>) {
    val context = LocalContext.current
    val opened by OpenTape.complete.collectAsStateWithLifecycle()
    LaunchedEffect(kept, days, opened) {
        withContext(Dispatchers.IO) {
            // The order matters: twins are joined before anything is counted, and places are looked for among what was counted.
            TwinBook.fill(context)
            Collection.fill(context, kept, days)
            Guests.fill(context, days)
            Collection.readDaysAgain(context)
            Whereabouts.fill(context)
            Surveys.fill(context, kept, days)
        }
    }
    // By itself, as the first time it reads all scans.
    LaunchedEffect(kept, days, opened) { withContext(Dispatchers.IO) { NetNames.fill(context, kept, days) } }
    LaunchedEffect(kept, days, opened) { withContext(Dispatchers.IO) { WifiPast.fill(context, kept, days) } }
}

/** The way through the pages, and what the open one is about. */
@Composable
private fun AllPages() {
    val context = LocalContext.current
    Begin()
    val now by Scanner.around.collectAsStateWithLifecycle()
    val hidden by Hide.on.collectAsStateWithLifecycle()
    val kept by Recordings.all.collectAsStateWithLifecycle()
    val days by History.all.collectAsStateWithLifecycle()
    val album by Collection.album.collectAsStateWithLifecycle()
    val walks by Walks.all.collectAsStateWithLifecycle()
    KeepUp(kept, days)
    var path by rememberSaveable { mutableStateOf(listOf(Pages.HOME)) }
    val asked by MainActivity.diary.collectAsStateWithLifecycle()
    LaunchedEffect(asked) {
        if (!asked) return@LaunchedEffect
        path = listOf(Pages.HOME, Pages.NEW, Pages.DIARY)
        MainActivity.diary.value = false
    }
    val back = { path = Pages.back(path) }
    if (path.size > 1) BackHandler(onBack = back)
    val page = path.last()
    val lastStarts = path.asReversed().firstNotNullOfOrNull(Pages::lastOf)
    val lastKey = lastStarts?.joinToString(",")
    // Behind the page of a recording, everything is about that recording.
    val chosen = path.asReversed().firstNotNullOfOrNull(Pages::scanOf)?.let { at -> kept.find { it.at == at } ?: days.find { it.at == at }?.kept ?: Kept(at, LISTEN_MS, 0).takeIf { OpenTape.has(context, at) } }
    val recorded by produceState<Around?>(null, chosen, hidden) {
        value = null
        if (chosen != null) {
            value = withContext(Dispatchers.IO) { readScan(context, chosen.at) }?.let { Scanner.explain(context, it, hidden) }
                ?: Around(recorded = true, problems = listOf("This scan cannot be read. Its file may be damaged."))
        }
    }
    // The last 10 minutes from the short scans of the history, one after another.
    val snapsReady = lastStarts?.let { ids -> ids.all { id -> days.any { it.at == id } } } ?: false
    val recent by produceState<Recent?>(null, lastKey, hidden, snapsReady) {
        value = null
        if (lastStarts != null) {
            value = withContext(Dispatchers.IO) {
                val loaded = lastStarts.mapNotNull { at ->
                    History.read(context, at, log = false)?.let { (at to it.length) to Scanner.explain(context, it, hidden) }
                }
                Recent.of(loaded.map { it.first }, loaded.map { it.second })
            }
        }
    }
    val whole = when {
        lastStarts != null -> recent?.around ?: Around(recorded = true)
        path.any { Pages.scanOf(it) != null } -> recorded ?: Around(recorded = true)
        else -> now
    }
    val asOf = path.asReversed().firstNotNullOfOrNull(Pages::stepOf)
    var step by rememberSaveable(chosen?.at, lastKey) { mutableIntStateOf(asOf?.takeIf { it.first == chosen?.at }?.second ?: 0) }
    // Behind the page of the time, only about the moment chosen there.
    val isMoment = Pages.FILM in path || asOf != null || lastKey != null
    val around = remember(whole, step, isMoment, lastKey) { if (isMoment) whole.at(step) else whole }
    val done = finished(kept)
    val from = path.dropLast(1).lastOrNull(Pages::isPage)?.let(Pages::titleOf).orEmpty()

    val open = { next: String -> path = path + next }
    val onDevice = { id: String -> open(Pages.DEVICE + id) }
    val onRouter = { id: String -> open(Pages.ROUTER + id) }
    val onGroup = { group: Group -> open(if (group == Group.WIFI) Pages.WIFI else Pages.GROUP + group.name) }
    val onType = { one: Species -> open(Pages.SPECIES + one.id) }
    val onScan = { one: Kept -> open(Pages.SCAN + one.at) }
    val onPlay = { one: Kept -> path = path + (Pages.SCAN + one.at) + Pages.FILM }
    val onNetwork = { name: String -> open(Pages.NETWORK + name) }
    /** To a page about something in a scan, from one that is not about that scan. */
    val openIn = { at: Long, next: String -> path = path + (Pages.VIA + at) + next }
    // From one page of the hunt to another: they do not pile up, so the way back is always the first page.
    val huntBar = @Composable { HuntBar(page) { tab -> path = path.dropLast(1) + tab } }
    /** What follows [start] in the open page. */
    fun about(start: String) = page.removePrefix(start)

    // Each page comes back where it was left.
    rememberSaveableStateHolder().SaveableStateProvider(path.joinToString("|")) {
        when {
            page == Pages.RADAR -> {
                val at = chosen?.at?.takeIf { around.moment }
                val crowd = at?.let { album.hauls.find { it.at == at } }?.crowd?.takeIf { it.step == step }
                val moment = at?.let { it + Film.restAt(step).toLong() } ?: recent?.clock(Film.restAt(step))?.takeIf { lastKey != null }
                RadarScreen(
                    around, moment?.let(::whenText),
                    crowd?.place?.let { Mark(at, "${album.busiest.indexOfFirst { one -> one.at == at } + 1}", it) }, hidden,
                    { open(Pages.FILM) }.takeIf { at != null && Pages.FILM !in path }, onRouter, onDevice,
                )
            }
            page == Pages.WIFI -> WifiScreen(around, onPast = { open(Pages.WIFI_PAST) }, onOpen = onRouter)
            page == Pages.USE -> WifiScreen(around, usedFirst = true, onPast = { open(Pages.WIFI_PAST) }, onOpen = onRouter)
            page == Pages.SETTINGS -> SettingsScreen()
            page == Pages.RECORDED -> InventoryScreen(done, hidden, open)
            page == Pages.LIVE -> LiveScreen(hidden, open)
            page == Pages.TALK -> {
                val moment = chosen?.takeIf { isMoment }?.let { TalkMoment(it.at, (step + 1) * STEP_MS) }
                TalkScreen(if (moment == null) now else around, moment, onDevice)
            }
            page == Pages.SATELLITES -> SatellitesScreen(hidden) { open(Pages.SATELLITE + it) }
            page.startsWith(Pages.SATELLITE) -> SatellitePage(about(Pages.SATELLITE), from, back)
            page == Pages.ANTENNAS -> AntennasScreen(hidden) { open(Pages.ANTENNA_NOW) }
            page == Pages.ANTENNA_NOW -> AntennaNowScreen(hidden) { open(Pages.ANTENNAS) }
            page == Pages.RECORDS -> RecordsScreen(hidden, onScan, done, days)
            // One that is gone at the chosen moment: what the whole scan knows of it.
            page.startsWith(Pages.DEVICE) -> about(Pages.DEVICE).let { id -> DevicePage(id, if (around.sights.any { it.id == id }) around else whole, from, back) }
            page.startsWith(Pages.ROUTER) -> RouterPage(about(Pages.ROUTER), around, from, back) { open(Pages.NETWORK_PAST + familyOf(it)) }
            page == Pages.WIFI_PAST -> WifiPastScreen { open(Pages.NETWORK_PAST + it) }
            page.startsWith(Pages.NETWORK_PAST) -> NetworkPastPage(about(Pages.NETWORK_PAST), now, from, back, onNetwork)
            page == Pages.AIRTAGS || page == Pages.KNOWN || page == Pages.ALONG || page == Pages.ALWAYS ||
                page.startsWith(Pages.KIND) || page.startsWith(Pages.GROUP) -> DeviceList(page, around, onDevice)

            page == Pages.SCANS -> ScansScreen(done, walks, { open(Pages.WALK + it.at) }, onScan)
            page.startsWith(Pages.SCAN) -> ScanScreen(around, chosen, walks.any { chosen?.at in it.parts }, open)
            page.startsWith(Pages.WALK) -> WalkScreen(walks.find { it.at == about(Pages.WALK).toLongOrNull() }, done, album, onPlay, onScan, onType)
            page == Pages.HISTORY -> HistoryScreen { onScan(it.kept) }
            page == Pages.FILM -> TimeScreen(
                whole, chosen, done, step, { step = it },
                { other -> path = Pages.about(path, other.at) }, onDevice, onGroup, { open(Pages.MOMENT) },
                // A walk goes on with its next scan.
                onEnd = { chosen?.let { walks.after(it.at, done) }?.let { next -> path = Pages.about(path, next.at) } },
            )
            page.startsWith(Pages.LAST) -> TimeScreen(
                whole, null, emptyList(), step, { step = it }, {}, onDevice, onGroup, { open(Pages.MOMENT) },
                clock = { at -> recent?.clock(at) ?: 0L },
                title = recent?.let { "${it.scans} short scans of 30 s; gaps skipped" } ?: "last 10 minutes",
                pickable = false,
            )
            page == Pages.MOMENT -> MomentScreen(whole, around, chosen, step, at = if (lastKey != null) recent?.clock(Film.restAt(step)) else null) {
                if (around.sights.isNotEmpty()) OpenRow("radar", listOf(Say("${around.sights.size} devices at this moment"))) { open(Pages.RADAR) }
                if (around.sights.isNotEmpty() && chosen != null) OpenRow("Bluetooth then", listOf(Say("who called, what for, and how often"))) { open(Pages.TALK) }
                Found(around, open)
            }
            page == Pages.REPORT -> ReportScreen(around, chosen, album, open)
            page.startsWith(Pages.FIND) -> FindScreen(about(Pages.FIND), around, album, chosen?.at, open)

            page == Pages.NEW -> NewScreen(album, walks, huntBar, open, { openIn(it, Pages.REPORT) }, onType)
            page == Pages.FINDINGS -> FindingsScreen(album, huntBar, onType)
            page == Pages.MAP -> RareMapScreen(album, huntBar, { open(Pages.OPEN_WIFI) }, onType)
            page == Pages.STATS -> HuntStatsScreen(album, huntBar, open)
            page.startsWith(Pages.SPECIES) -> speciesOf(about(Pages.SPECIES))?.let { SpeciesScreen(it, album, from, back, openIn) }
            page == Pages.DIARY -> DiaryScreen(album, days, { open(Pages.HISTORY) }, { open(Pages.SCAN + it) }, onType)
            page == Pages.MEDALS -> MedalsScreen(album, walks)
            page == Pages.BUSY -> BusyScreen(album, done) { at, crowd, next -> path = path + (Pages.VIA + at) + "${Pages.STEP}$at ${crowd.step}" + next }
            page == Pages.NAMES -> NamesScreen(now, { open(Pages.OPEN_WIFI) }, onNetwork)
            page == Pages.OPEN_WIFI -> OpenWifiScreen(now, onNetwork)
            page.startsWith(Pages.NETWORK) -> NamePage(about(Pages.NETWORK), now, from, back)
            page == Pages.WHAT -> WhatScreen(album)
            page == Pages.MAKERS -> MakersScreen(album)
            page == Pages.WIFI_STATS -> WifiStatsScreen(album)
            page == Pages.DAY -> DayStatsScreen(album)
            page == Pages.ALL_TIME -> AllTimeScreen(album)
            else -> Now(around, done, onPlay, { scans -> if (scans.isNotEmpty()) open(Pages.LAST + scans.joinToString(",") { it.at.toString() }) }, open)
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
            ListenBlock(kept, walks, recent, onPlay, { open(Pages.WALK + it.at) }, { onPlayLast(Recent.lastTen(days, System.currentTimeMillis())) }) { open(Pages.SCANS) }
            val album by Collection.album.collectAsStateWithLifecycle()
            val last = album.hauls.lastOrNull()
            val lastWalk = last?.let { walks.find { walk -> it.at in walk.parts } }
            val fresh = last?.let { (lastWalk?.parts ?: listOf(it.at)).flatMap(album::newIn) }
            OpenRow(
                "collection: ${album.caught.size} of ${SPECIES.size}",
                listOfNotNull(
                    newsText(album)?.let { Say("by itself: $it", strong = true) },
                    if (fresh == null) Say("a hunt for rare things: a walk starts it", quiet = true)
                    else Say("new in the last ${if (lastWalk != null) "walk" else "scan"}: ${freshText(fresh)}"),
                ),
            ) { open(Pages.NEW) }
            val today = remember(days) { days.count { it.day == LocalDate.now() } }
            OpenRow("history", listOf(Say(if (on) "a short scan every $SNAP_MINUTES minutes, $today today" else "off: it can scan every $SNAP_MINUTES minutes by itself", quiet = !on))) { open(Pages.HISTORY) }
            Found(around, open)
            if (around.sights.isEmpty() && around.problems.isEmpty()) Body("Listening…")
        }
        BarMenu(
            menu,
            items = listOf(
                (if (hidden) "show names" else "hide names, to show it to others") to { menu = false; Hide.set(context, !hidden) },
                "satellites" to { menu = false; open(Pages.SATELLITES) },
                "antennas" to { menu = false; open(Pages.ANTENNA_NOW) },
                "what is recorded" to { menu = false; open(Pages.RECORDED) },
                "settings" to { menu = false; open(Pages.SETTINGS) },
            ),
        )
        AppBar(
            listOf(
                BarAction(R.drawable.ic_radar, "radar") { open(Pages.RADAR) },
                BarAction(R.drawable.ic_wifi, "networks") { open(Pages.WIFI) },
                BarAction(R.drawable.ic_hunt, "hunting") { open(Pages.NEW) },
            ),
        ) { menu = !menu }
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
            listOf(Say("${recent.size} short scans, ${clockText(first.at)} to ${clockText(last.at + last.length)}")),
        ) { onPlayLast() }
    }
    if (kept.isNotEmpty()) OpenRow("all scans: ${kept.size}", listOf(Say("each with what it heard in total", quiet = true))) { onOpen() }
}
