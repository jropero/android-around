package uk.co.ekult.around

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

/** One line of the list of all scans. */
@Composable
fun WalkRow(walk: Walk, scans: List<Kept>, onOpen: () -> Unit) = OpenRow(
    scans.first().whenText,
    listOf(Say("a walk: ${longSpan(scans.sumOf { it.length })} of listening, ${metresText(walk.metres)}" + if (walk.end == null) ", goes on" else "")),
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
    Small("${scans.first().whenText} to ${clockText(last.at + last.length)}" + if (walk.end == null) ", and it goes on." else ".")
    val starts = scans.mapTo(HashSet()) { it.at }
    val pace = paceOf(album.hauls.filter { it.at in starts })
    if (pace.walked + pace.rode > 0) Body(wayText(pace) + ".")
    val rests = restsOf(scans)
    Body("It listened for ${longSpan(scans.sumOf { it.length })}" + if (rests.isEmpty()) ", without a rest." else ", with ${countOf(rests.size, "rest")} of ${longSpan(rests.sum())} in total.")
    BigButton("play the walk") { onPlay(scans.first()) }
    Small("One scan after the other, without the rests. 10 minutes take 2.")
    val fresh = scans.flatMap { album.newIn(it.at) }.sortedByDescending { it.grade }
    Heading("new in the collection: ${fresh.size}")
    if (fresh.isEmpty()) Small("Nothing new this time.")
    fresh.forEach { one -> OpenRow(one.name, listOf(Say(one.grade.label, quiet = true))) { onType(one) } }
    Heading(countOf(scans.size, "scan"))
    scans.forEach { one -> OpenRow("${clockText(one.at)} to ${clockText(one.at + one.length)}", listOf(Say("${one.devices} addresses in ${span(one.length)}"))) { onScan(one) } }
}
