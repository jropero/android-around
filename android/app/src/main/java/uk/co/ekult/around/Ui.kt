package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Title(text: String) = Text(text, color = Metro.Head, fontSize = 44.sp, lineHeight = 50.sp, fontWeight = FontWeight.Light)

@Composable
fun Body(text: String, warning: Boolean = false) = Text(
    text,
    color = if (warning) Metro.Strong else Color.Unspecified,
    fontSize = 22.sp,
    lineHeight = 30.sp,
)

@Composable
fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.4f).tap(enabled, onClick = onClick)
            .background(Metro.Cobalt).heightIn(min = 72.dp).padding(16.dp),
        Alignment.Center,
    ) { Text(text, color = Color.White, fontSize = 24.sp, textAlign = TextAlign.Center) }
}

@Composable
fun SmallButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().tap(onClick = onClick)
            .border(2.dp, Metro.Ink).heightIn(min = 60.dp).padding(12.dp),
        Alignment.Center,
    ) { Text(text, fontSize = 20.sp, textAlign = TextAlign.Center) }
}

@Composable
fun Small(text: String, color: Color = Metro.Muted) = Text(text, color = color, fontSize = 16.sp, lineHeight = 21.sp)

/** The way back, above the title of a page that is more than one step from the first: "apps › Flipboard". A tap goes there. */
@Composable
fun Crumbs(vararg steps: Pair<String, () -> Unit>) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    steps.forEachIndexed { i, (name, onClick) ->
        Box(Modifier.weight(1f, fill = false).tap(label = "go back", onClick = onClick).heightIn(min = 48.dp), Alignment.CenterStart) {
            Text(name, fontSize = 18.sp, color = Metro.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (i < steps.lastIndex) "  ›  " else "  ›", fontSize = 18.sp, color = Metro.Muted)
    }
}

@Composable
fun Heading(text: String) = Text(text, color = Metro.Head, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Light)

/** A line under a title. */
class Say(val short: String, val strong: Boolean = false, val quiet: Boolean = false)

/** A title and what it says, in short; a tap opens the page behind it. */
@Composable
fun OpenRow(title: String, lines: List<Say>, strong: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().tap(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Light, color = if (strong) Metro.Strong else Metro.Ink)
            lines.forEach {
                Text(it.short, fontSize = 18.sp, lineHeight = 24.sp, color = if (it.strong) Metro.Strong else if (it.quiet) Metro.Muted else Metro.Ink)
            }
        }
        Text("›", fontSize = 32.sp, color = Metro.Muted)
    }
}

/** One of several choices, each on its own line. */
@Composable
fun RadioRow(text: String, chosen: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton, onClick = onClick).heightIn(min = 48.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Canvas(Modifier.size(24.dp)) {
        val line = 2.dp.toPx()
        drawCircle(Metro.Ink, (size.width - line) / 2, style = Stroke(line))
        if (chosen) drawCircle(Metro.Ink, size.width / 4)
    }
    Text(text, fontSize = 20.sp)
}

/** What was opened with a tap, on grey from its name to its last choice, so that it is clear what belongs to it. */
@Composable
fun OpenBlock(open: Boolean, content: @Composable ColumnScope.() -> Unit) =
    Column(if (open) Modifier.fillMaxWidth().background(Metro.Bar).padding(12.dp) else Modifier.fillMaxWidth(), content = content)
