package uk.co.ekult.around

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Leaving.isOn(context) }
    var theme by remember { mutableStateOf(Theme.of(context)) }
    val hidden by Hide.on.collectAsStateWithLifecycle()
    Page {
        Title("settings")
        Column {
            Heading("theme")
            Theme.entries.forEach { one -> RadioRow(one.label, one == theme) { theme = one; one.use(context) } }
        }
        Heading("walks")
        val leaving by Leaving.on.collectAsStateWithLifecycle()
        MetroSwitch("start by itself without Wi-Fi", leaving) { Leaving.set(context, it) }
        Small("When you leave home: after a minute without Wi-Fi, once the phone moves. It rests when you sit down, and ends 2 minutes after you are on Wi-Fi again. If you end it yourself, the next one starts only after the next Wi-Fi. It needs the history, and switches it on.")
        if (leaving) BackgroundNeeds()
        Heading("showing it to others")
        MetroSwitch("hide names and addresses", hidden) { Hide.set(context, it) }
        Small("Numbers take their place: always the same for the same thing, until the app is closed.")
        Heading("colours")
        Small("For the ${if (Metro.light) "light" else "dark"} theme: the other one has its own.")
        Tint.entries.forEach { TintPicker(it) }
    }
}

private const val PER_ROW = 5

/** The colours as squares, as on Windows Phone. The line above them shows the chosen one as text. */
@Composable
private fun TintPicker(tint: Tint) {
    val context = LocalContext.current
    val chosen = Metro.accent(tint)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Text("${tint.label}: ${chosen.label}", color = chosen.color, fontSize = 22.sp, lineHeight = 28.sp)
        if (chosen.isFaint(Metro.Paper)) Small("Hard to read on ${if (Metro.light) "white" else "black"}.", Metro.Ink)
        Accent.entries.chunked(PER_ROW).forEach { row ->
            Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(8.dp)) {
                row.forEach { accent ->
                    val lit = accent == chosen
                    Box(
                        Modifier.weight(1f).height(48.dp).border(3.dp, if (lit) Metro.Ink else Color.Transparent).padding(if (lit) 6.dp else 0.dp).background(accent.color)
                            .selectable(lit, role = Role.RadioButton) { tint.use(context, accent) }.semantics { contentDescription = accent.label },
                    )
                }
            }
        }
    }
}
