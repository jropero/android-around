package uk.co.ekult.around

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")
private fun clock(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(CLOCK)

private fun long(ms: Long) = if (ms < 3_600_000) span(ms) else "${ms / 3_600_000} h ${ms / 60_000 % 60} min"
private fun countOf(count: Int, one: String) = if (count == 1) "1 $one" else "$count ${one}s"

/** The switch on the first page, and what the walk does now. */
@Composable
fun WalkBlock() {
    val context = LocalContext.current
    val walking by ListenService.walks.collectAsStateWithLifecycle()
    // It works without notifications too, so the answer does not matter.
    val ask = rememberLauncherForActivityResult(RequestPermission()) { ListenService.startWalk(context) }
    MetroSwitch("walk: listen all the time while you move", walking != null) { on ->
        if (on) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) else ListenService.stop(context)
    }
    val now = walking ?: return
    val time by produceState(System.currentTimeMillis(), now.since) {
        while (true) {
            value = System.currentTimeMillis()
            delay(5_000)
        }
    }
    if (now.moving) {
        Body("Walking: ${long(time - now.since)}, ${metresText(now.metres)}. You can turn the screen off.")
    } else {
        Body("Resting since ${clock(now.changed)}. It goes on by itself when you move.")
    }
}

/** One line of the list of all scans. */
@Composable
fun WalkRow(walk: Walk, scans: List<Kept>, onOpen: () -> Unit) = OpenRow(
    scans.first().whenText,
    listOf(Say("a walk: ${long(scans.sumOf { it.length })} of listening, ${metresText(walk.metres)}" + if (walk.end == null) ", goes on" else "")),
    onClick = onOpen,
)

@Composable
fun WalkScreen(walk: Walk?, kept: List<Kept>, album: Album, onPlay: (Kept) -> Unit, onScan: (Kept) -> Unit, onType: (Species) -> Unit) = Page {
    Title("a walk")
    val scans = remember(walk, kept) { walk?.scans(kept).orEmpty() }
    if (walk == null || scans.isEmpty()) {
        Body(if (walk == null) "It is not there any more." else "Its first scan is not finished yet.")
        return@Page
    }
    val last = scans.last()
    Small("${scans.first().whenText} to ${clock(last.at + last.length)}" + if (walk.end == null) ", and it goes on." else ".")
    val starts = scans.mapTo(HashSet()) { it.at }
    val pace = paceOf(album.hauls.filter { it.at in starts })
    if (pace.walked + pace.rode > 0) Body(wayText(pace) + ".")
    val rests = restsOf(scans)
    Body("It listened for ${long(scans.sumOf { it.length })}" + if (rests.isEmpty()) ", without a rest." else ", with ${countOf(rests.size, "rest")} of ${long(rests.sum())} in total.")
    BigButton("play the walk") { onPlay(scans.first()) }
    Small("One scan after the other, without the rests. 10 minutes take 2.")
    val fresh = scans.flatMap { album.newIn(it.at) }.sortedByDescending { it.grade }
    Heading("new in the collection: ${fresh.size}")
    if (fresh.isEmpty()) Small("Nothing new this time.")
    fresh.forEach { one -> OpenRow(one.name, listOf(Say(one.grade.label, quiet = true))) { onType(one) } }
    Heading(countOf(scans.size, "scan"))
    scans.forEach { one -> OpenRow("${clock(one.at)} to ${clock(one.at + one.length)}", listOf(Say("${one.devices} addresses in ${span(one.length)}"))) { onScan(one) } }
}
