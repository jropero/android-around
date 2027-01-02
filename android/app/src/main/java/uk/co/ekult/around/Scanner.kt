package uk.co.ekult.around

import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.Manifest.permission.BLUETOOTH_CONNECT
import android.Manifest.permission.BLUETOOTH_SCAN
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.location.LocationManager
import android.net.wifi.ScanResult as WifiResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val PERMISSIONS = arrayOf(BLUETOOTH_SCAN, BLUETOOTH_CONNECT, ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)

fun canScan(context: Context) = PERMISSIONS.all { context.checkSelfPermission(it) == PERMISSION_GRANTED }

private const val TICK_MS = 1_000L
private const val SCREEN = "screen"
/** Not heard for this long: gone from the list. Some only send every 10 s. */
private const val GONE_MS = 40_000L
/** Android allows 4 Wi-Fi scans in 2 min to an app on screen. */
private const val WIFI_EVERY_MS = 35_000L
private const val WIFI_FRESH_MS = 90_000L
const val HISTORY = 60
const val MAX_SHAPES = 8
private const val MAX_TAPE = 5_000
/** Android turns down scans that run for long, after 10 min or more depending on its version. */
private const val SCAN_AGAIN_MS = 6 * 60_000L
/**
 * Every type of block in the standard: a message with any of them passes. Only empty messages do not.
 * They are more than the chip has room for; then Android lets all through and sorts them itself.
 */
private val ALL_BLOCKS = (0x01..0x0A) + (0x0D..0x12) + (0x14..0x32) + listOf(0x34, 0x35, 0x3D, 0xFF)

/** What is around now. [at] in ms since the phone started. */
data class Around(
    val at: Long = 0,
    val since: Long = 0,
    val sights: List<Sight> = emptyList(),
    val points: List<Point> = emptyList(),
    /** Null until the first list of networks. */
    val wifiAt: Long? = null,
    val problems: List<String> = emptyList(),
    /** All of a recording instead of what is there now: times count from its start. */
    val recorded: Boolean = false,
    /** One moment of a recording. */
    val moment: Boolean = false,
    /** The own way during a recording. */
    val route: Route? = null,
    /** What its raw log adds, by the id of a sight. */
    val raw: Raw? = null,
    /** Only of a recording: what of the collection's list is in it. */
    val finds: List<Find> = emptyList(),
    /** What is not common, by the id of a sight: only where it is certain. */
    val rare: Map<String, Species> = emptyMap(),
    /** The id of the sight that each address is in: another one for [Twins], and a number while names are hidden. */
    val ids: Map<String, String> = emptyMap(),
)

/**
 * Listens while the app is on screen or [ListenService] runs. Everything is written: into the scan that is being made (see [Recording]), or else into [OpenTape].
 * It never connects to anything.
 */
object Scanner {
    private val state = MutableStateFlow(Around())
    val around: StateFlow<Around> = state

    /** Only used on the main thread, where the results arrive. */
    private class Track(val address: String, val kind: AddressKind, val first: Long) {
        var name: String? = null
        var paired = false
        var connectable = false
        var level = 0.0
        var last = first
        var times = 0
        /** Raw, by shape: the newest at the end. */
        val adverts = LinkedHashMap<String, Advert>()
        val history = ArrayDeque<Int?>()
        var best = -200
        var minutes = 0
        val levels = IntArray(STEPS)

        /** The same for the page, but nothing of before is counted in the recording. */
        fun forNewTape() = Track(address, kind, first).also {
            it.name = name
            it.paired = paired
            it.connectable = connectable
            it.level = level
            it.last = last
            it.adverts += adverts
            it.history += history
        }
    }

    private val tracks = HashMap<String, Track>()
    private var bleProblem: String? = null
    private var decoder: Pair<Names, Decoder>? = null
    private val disguise = Disguise()

    /** Who needs it: the screen, the service or both. */
    private val users = HashSet<String>()
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Only on the main thread, as the rest. */
    fun use(context: Context, who: String, on: Boolean) {
        if (who == SCREEN) OpenTape.use(context, who, on)
        if (on) users += who else users -= who
        if (users.isEmpty()) {
            job?.cancel()
            job = null
        } else if (job == null) {
            job = scope.launch { run(context.applicationContext) }
        }
    }

    /** What is being recorded: devices stay in it after they are gone. */
    private class Tape(val at: Long, val start: Long, val log: RawLog, val fixes: List<Fix>) {
        val tracks = HashMap<String, Track>()
        val points = HashMap<String, Point>()
        val pointLevels = HashMap<String, IntArray>()
        /** The access point last written as the connected one. */
        var own: String? = null
        val reel = Reel(log, start)

        fun step(now: Long) = ((now - start) / STEP_MS).toInt().coerceIn(0, STEPS - 1)
    }

    private var tape: Tape? = null
        set(value) {
            field = value
            recording.value = value != null
        }
    private val recording = MutableStateFlow(false)
    /** Whether a scan of any kind is being recorded: it reads all sensors itself, so nobody else should. */
    val isTaping: StateFlow<Boolean> = recording
    /** The access point last written into [OpenTape] as the connected one, and where. */
    private var openOwn: Pair<Reel, String>? = null
    /** Time of the result last written of each access point, as the next file must not have it again. */
    private val written = HashMap<String, Long>()

    /** The live page: gets what arrives, with the time since the phone started. Only on the main thread. */
    var live: Lines? = null

    /** The one being made is not finished, so it is not in the list yet. */
    val tapeAt get() = tape?.at

    /** [at]: the date, [start]: the same moment since the phone started. [fixes] grows while it runs. */
    fun startTape(at: Long, start: Long, log: RawLog, fixes: List<Fix>, fresh: Boolean = true) {
        // A short scan of the history must not empty the page that somebody is looking at.
        if (fresh) tracks.clear() else tracks.replaceAll { _, track -> track.forNewTape() }
        tape = Tape(at, start, log, fixes)
    }

    fun tapeSoFar(): Recording? = tape?.let { tape ->
        Recording(
            tape.at, SystemClock.elapsedRealtime() - tape.start,
            tape.tracks.values.map {
                Heard(it.address, it.kind, it.name, it.paired, it.connectable, it.best, (it.first - tape.start).coerceAtLeast(0), it.last - tape.start, it.times, it.adverts.values.toList(), emptyList(), it.minutes, it.levels.toList())
            },
            tape.points.values.map { it.copy(levels = tape.pointLevels[it.bssid]?.toList().orEmpty()) },
            tape.fixes.toList(),
        )
    }

    fun endTape() {
        tape = null
    }

    private suspend fun decoder(context: Context) = decoder
        ?: withContext(Dispatchers.IO) { readNames(context).let { it to Decoder(it) } }.also { decoder = it }

    suspend fun explain(context: Context, recording: Recording, hide: Boolean): Around {
        val (names, explain) = decoder(context)
        return withContext(Dispatchers.Default) {
            val twins = TwinBook.load(context).inScan(recording.heard)
            val heard = recording.heard.joined(twins)
            val plain = heard.map { sightOf(it, explain, names) }
            val sights = if (hide) plain.map(disguise::of) else plain
            val ids = heard.indices.associate { heard[it].address to sights[it].id }
            val finds = findsIn(plain, recording.points, recording.fixes, names)
                .map { Find(it.species, it.sure, it.sights.mapNotNull(ids::get), it.points, it.place.takeIf { !hide }) }
            Around(
                recording.length, 0, sights,
                if (hide) recording.points.map(disguise::of) else recording.points, recording.length, recorded = true,
                route = Route(recording.fixes).takeIf { it.spots.isNotEmpty() },
                raw = recording.raw?.joined(twins)?.let { raw -> Raw(raw.levels.mapNotNull { (address, levels) -> ids[address]?.let { it to levels } }.toMap(), raw.pace) },
                finds = finds,
                rare = plain.indices.mapNotNull { i -> rareTypeOf(plain[i], names)?.let { sights[i].id to it } }.toMap(),
                ids = ids + twins.mapNotNull { (gone, stays) -> ids[stays]?.let { gone to it } },
            )
        }
    }

    /** Who made a network card, by its address. */
    suspend fun cards(context: Context): (String) -> String? = decoder(context).first::card

    /** The sights must not be disguised. */
    suspend fun tally(context: Context, around: Around): Tally {
        val (names, _) = decoder(context)
        return withContext(Dispatchers.Default) { tallyOf(around.sights, around.points, names::card) }
    }

    private suspend fun run(context: Context) = coroutineScope {
        val (names, explain) = decoder(context)
        val rareTypes = RareTypes(names)
        val start = SystemClock.elapsedRealtime()
        tracks.clear()
        bleProblem = null
        state.value = Around(at = start, since = start)
        val wifi = Wifi(context) { results ->
            if (results.isNotEmpty()) (tape?.reel ?: OpenTape.reel())?.let { reel -> results.forEach { logPoint(reel, it) } }
            written.values.removeIf { SystemClock.elapsedRealtime() - it > 2 * WIFI_FRESH_MS }
            live?.let { live -> results.forEach { toLive(live, it) } }
        }
        var scanning: BluetoothLeScanner? = null
        var forTape = false
        var scanningSince = 0L
        try {
            wifi.listen(this)
            while (true) {
                val now = SystemClock.elapsedRealtime()
                if (scanning != null && (forTape != (tape != null) || now - scanningSince > SCAN_AGAIN_MS)) {
                    stopBluetooth(scanning)
                    scanning = null
                }
                if (scanning == null) {
                    forTape = tape != null
                    scanning = startBluetooth(context, forTape)
                    scanningSince = now
                }
                tracks.values.removeIf { now - it.last > GONE_MS }
                val heard = tracks.values.map { it.toHeard(now) }
                val points = wifi.points
                tape?.let { tape ->
                    // As received: the pages fill the gaps (see Point.recentAt).
                    wifi.latest.forEach { p ->
                        val old = tape.points[p.bssid]
                        val merged = (if (old == null || p.level >= old.level) p else old).copy(inUse = p.inUse || old?.inUse == true)
                        tape.points[p.bssid] = merged
                        tape.pointLevels.getOrPut(p.bssid) { IntArray(STEPS) }[tape.step(now)] = p.level
                    }
                    val own = wifi.latest.firstOrNull { it.inUse }
                    if (own != null && own.bssid != tape.own) {
                        tape.own = own.bssid
                        tape.points.replaceAll { _, p -> if (p.bssid != own.bssid && p.inUse) p.copy(inUse = false) else p }
                        tape.points[own.bssid] = (tape.points[own.bssid] ?: own).copy(inUse = true)
                        tape.log.line("o", now - tape.start, own.bssid, own.ssid, own.level, own.frequency, own.capabilities)
                    }
                }
                val live = live
                if (live != null) wifi.own()?.let { Tee(live, OpenTape).line("o", now, it.bssid, it.ssid, it.level, it.frequency, it.capabilities) }
                else if (tape == null) wifi.latest.firstOrNull { it.inUse }?.let { own ->
                    val here = OpenTape.reel()?.let { it to own.bssid }
                    if (here != null && here != openOwn) OpenTape.line("o", now, own.bssid, own.ssid, own.level, own.frequency, own.capabilities)
                    openOwn = here
                }
                val hide = Hide.on.value
                val problems = listOfNotNull(problemOf(context), bleProblem, wifi.problem)
                state.value = withContext(Dispatchers.Default) {
                    val twins = TwinBook.load(context).inScan(heard, CLOSE_NOW_DB)
                    val plain = heard.joined(twins).map { sightOf(it, explain, names) }
                    val sights = if (hide) plain.map(disguise::of) else plain
                    val shown = plain.indices.associate { plain[it].id to sights[it].id }
                    val ids = heard.mapNotNull { one -> shown[twins[one.address] ?: one.address]?.let { one.address to it } }.toMap()
                    Around(
                        now, start,
                        sights,
                        if (hide) points.map(disguise::of) else points,
                        wifi.at, problems,
                        rare = plain.indices.mapNotNull { i -> rareTypes.of(plain[i])?.let { sights[i].id to it } }.toMap(),
                        ids = ids,
                    )
                }
                delay(TICK_MS)
            }
        } finally {
            scanning?.let(::stopBluetooth)
            wifi.stop()
        }
    }

    private fun Track.toHeard(now: Long): Heard {
        history += if (now - last < 2 * TICK_MS) level.toInt() else null
        while (history.size > HISTORY) history.removeFirst()
        return Heard(address, kind, name, paired, connectable, level.toInt(), first, last, times, adverts.values.toList(), history.toList())
    }

    private val callback = object : ScanCallback() {
        override fun onScanResult(type: Int, result: ScanResult) = heard(result)
        override fun onScanFailed(errorCode: Int) {
            bleProblem = "Bluetooth does not scan (error $errorCode). Leave the app for half a minute and come back."
        }
    }

    @SuppressLint("MissingPermission") // checked before run
    private fun heard(result: ScanResult) {
        val now = SystemClock.elapsedRealtime()
        val device = result.device
        val track = tracks.getOrPut(device.address) {
            val random = when (device.addressType) {
                BluetoothDevice.ADDRESS_TYPE_PUBLIC -> false
                BluetoothDevice.ADDRESS_TYPE_RANDOM -> true
                else -> null
            }
            tape?.tracks?.get(device.address) ?: Track(device.address, AddressKind.of(device.address, random), now).apply {
                paired = device.bondState == BluetoothDevice.BOND_BONDED
                name = device.name
                level = result.rssi.toDouble()
            }
        }
        track.last = now
        track.times++
        track.best = maxOf(track.best, result.rssi)
        tape?.let {
            track.minutes = track.minutes or (1 shl ((now - it.start) / 60_000).toInt().coerceIn(0, 30))
            val step = it.step(now)
            track.levels[step] = if (track.levels[step] == 0) result.rssi else maxOf(track.levels[step], result.rssi)
            if (it.tracks.size < MAX_TAPE) it.tracks[track.address] = track
        }
        live?.line("b", now, track.address, "", result.rssi, result.scanRecord?.bytes.contentHashCode())
        track.connectable = track.connectable || result.isConnectable
        track.level += (result.rssi - track.level) * 0.3
        val advert = Advert(result.scanRecord?.bytes ?: return)
        (tape?.reel ?: OpenTape.reel())?.let {
            it.log.packet(
                result.timestampNanos / 1_000_000 - it.start, listOf(track.address, track.kind, track.paired, if (track.paired) track.name else null), advert.bytes,
                result.rssi, result.txPower, result.primaryPhy, result.secondaryPhy, result.advertisingSid, result.periodicAdvertisingInterval, result.isConnectable,
            )
        }
        advert.name?.let { track.name = it }
        // Again at the end, so that the oldest shape goes first.
        track.adverts.remove(advert.shape)
        track.adverts[advert.shape] = advert
        if (track.adverts.size > MAX_SHAPES) track.adverts.remove(track.adverts.keys.first())
    }

    @SuppressLint("MissingPermission")
    private fun startBluetooth(context: Context, screenMayBeOff: Boolean): BluetoothLeScanner? {
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter?.takeIf { it.isEnabled } ?: return null
        val scanner = adapter.bluetoothLeScanner ?: return null
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE).setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
            // Also the long adverts of newer devices, such as drones.
            .setLegacy(false).setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED).build()
        // With the screen off Android gives nothing to a scan without filters, so ask for "any of these".
        val filters = if (screenMayBeOff) ALL_BLOCKS.map { ScanFilter.Builder().setAdvertisingDataType(it).build() } else null
        scanner.startScan(filters, settings, callback)
        return scanner
    }

    @SuppressLint("MissingPermission")
    private fun stopBluetooth(scanner: BluetoothLeScanner) {
        runCatching { scanner.stopScan(callback) } // Bluetooth may have been turned off meanwhile
    }

    @Suppress("DEPRECATION")
    private fun logPoint(reel: Reel, result: WifiResult) {
        val measured = result.timestamp / 1000
        val time = measured - reel.start
        if (tape != null) {
            if (time < 0) return
        } else if (written[result.BSSID.orEmpty()] == measured) return
        written[result.BSSID.orEmpty()] = measured
        reel.log.point(
            time, result.BSSID.orEmpty(), result.level,
            listOf(
                result.SSID, result.frequency, result.channelWidth, result.centerFreq0, result.centerFreq1, result.wifiStandard, result.is80211mcResponder, result.capabilities,
                // Without what changes every time (how busy it is), or each would be a new access point; that has its own line.
                *result.informationElements.filter { it.id != LOAD }.map { "${it.id}/${it.idExt}/${it.data().hex()}" }.toTypedArray(),
            ),
        )
        result.informationElements.firstOrNull { it.id == LOAD }?.let { reel.log.line("l", time, result.BSSID, it.data().hex()) }
    }

    /** With the time of the result last: the same list is read several times. */
    @Suppress("DEPRECATION")
    private fun toLive(live: Lines, result: WifiResult) {
        val time = result.timestamp / 1000
        live.line("w", SystemClock.elapsedRealtime(), result.BSSID, result.level, time)
        result.informationElements.firstOrNull { it.id == LOAD }?.let { live.line("l", SystemClock.elapsedRealtime(), result.BSSID, it.data().hex(), time) }
    }

    private fun problemOf(context: Context): String? {
        val bluetooth = context.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true
        val location = context.getSystemService(LocationManager::class.java).isLocationEnabled
        return listOfNotNull(
            "Bluetooth is off.".takeIf { !bluetooth },
            "Location is off: without it Android gives apps no networks and few devices.".takeIf { !location },
        ).joinToString(" ").ifEmpty { null }
    }
}

private const val LOAD = 11

private fun WifiResult.InformationElement.data(): ByteArray = bytes.let { buffer -> ByteArray(buffer.remaining()).also { buffer.duplicate().get(it) } }

private fun readNames(context: Context): Names {
    // They are not in git: without them everything works, but no maker has a name.
    fun read(file: String) = runCatching { Names.read(context.assets.open(file).bufferedReader()) }.getOrDefault(emptyMap())
    return Names(read("companies.txt"), read("services.txt"), read("oui.txt"))
}

/** The networks: asks for a new list as often as Android allows, and also takes those that others asked for. */
private class Wifi(private val context: Context, private val onResults: (List<WifiResult>) -> Unit) {
    private val manager = context.getSystemService(WifiManager::class.java)
    /** The last list. Android often gives only a part of what is there. */
    var latest: List<Point> = emptyList()
        private set
    /** All that was heard lately, by address, with the time. */
    private val lately = HashMap<String, Pair<Long, Point>>()
    val points get() = SystemClock.elapsedRealtime().let { now -> lately.values.filter { now - it.first < WIFI_FRESH_MS }.map { it.second } }
    var at: Long? = null
        private set
    var problem: String? = null
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = read()
    }

    fun listen(scope: CoroutineScope) {
        ContextCompat.registerReceiver(context, receiver, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION), ContextCompat.RECEIVER_EXPORTED)
        read()
        scope.launch {
            while (true) {
                @Suppress("DEPRECATION") // there is no other way, and it still works
                val asked = manager.startScan()
                problem = if (!asked && !manager.isWifiEnabled && !manager.isScanAlwaysAvailable) "Wi-Fi is off." else null
                // Results come a few seconds after asking; a short scan lasts 30 s.
                delay(4_000)
                read()
                delay(WIFI_EVERY_MS - 4_000)
                read()
            }
        }
    }

    fun stop() = context.unregisterReceiver(receiver)

    @SuppressLint("MissingPermission")
    private fun read() {
        val now = SystemClock.elapsedRealtime()
        val fresh = manager.scanResults.filter { now - it.timestamp / 1000 < WIFI_FRESH_MS }
        val own = own()
        if (fresh.isEmpty() && own == null && at == null) return
        onResults(fresh)
        val heard = fresh.map { it.timestamp / 1000 to pointOf(it) }
        // Android's list may leave out the very network that is in use.
        val all = if (own == null) heard else heard.filter { it.second.bssid != own.bssid } + (now to own)
        latest = all.map { it.second }
        lately.replaceAll { _, (time, point) -> time to point.copy(inUse = false) }
        all.forEach { lately[it.second.bssid] = it }
        lately.values.removeIf { now - it.first >= WIFI_FRESH_MS }
        at = fresh.maxOfOrNull { it.timestamp / 1000 } ?: now
    }

    /** The access point this phone is connected to, with its signal of now. */
    @Suppress("DEPRECATION") // the newer way needs one more permission
    @SuppressLint("MissingPermission")
    fun own(): Point? {
        val info = manager.connectionInfo ?: return null
        val bssid = info.bssid?.takeIf { it != "02:00:00:00:00:00" && info.networkId != -1 } ?: return null
        val known = manager.scanResults.find { it.BSSID == bssid }?.let(::pointOf)
        val guard = when (info.currentSecurityType) {
            WifiInfo.SECURITY_TYPE_OPEN -> ""
            WifiInfo.SECURITY_TYPE_OWE -> "[OWE]"
            WifiInfo.SECURITY_TYPE_WEP -> "[WEP]"
            WifiInfo.SECURITY_TYPE_PSK -> "[WPA2]"
            WifiInfo.SECURITY_TYPE_SAE -> "[SAE]"
            WifiInfo.SECURITY_TYPE_EAP, WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE, WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> "[EAP]"
            // Rather not shown than with a wrong protection.
            else -> null
        }
        val point = known ?: guard?.let { Point(info.ssid.removeSurrounding("\"").takeIf { name -> name != WifiManager.UNKNOWN_SSID }.orEmpty(), bssid, info.rssi, info.frequency, null, it) }
        return point?.copy(level = info.rssi, inUse = true)
    }

    @Suppress("DEPRECATION") // SSID: the newer one is the same with quotes
    private fun pointOf(result: WifiResult) = Point(
        result.SSID.orEmpty(), result.BSSID.orEmpty(), result.level, result.frequency,
        when (result.wifiStandard) {
            WifiResult.WIFI_STANDARD_11N -> 4
            WifiResult.WIFI_STANDARD_11AC -> 5
            WifiResult.WIFI_STANDARD_11AX -> 6
            WifiResult.WIFI_STANDARD_11BE -> 7
            else -> null
        },
        result.capabilities.orEmpty(),
        result.informationElements.map { element ->
            (if (element.id == 255) EXTENDED + element.idExt else element.id) to element.data()
        },
    )
}
