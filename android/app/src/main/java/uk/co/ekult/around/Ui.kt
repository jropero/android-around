package uk.co.ekult.around

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
fun OpenRow(title: String, lines: List<Say>, strong: Boolean = false, onClick: () -> Unit) = DrawnRow(title, lines, strong, onClick = onClick)

/** The same with a drawing before it ([start]), something after it ([end]), and a graph below ([below]). */
@Composable
fun DrawnRow(title: String, lines: List<Say>, strong: Boolean = false, start: (@Composable () -> Unit)? = null, end: (@Composable () -> Unit)? = null, below: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().tap(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        start?.let {
            it()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f).padding(end = 12.dp), Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Light, color = if (strong) Metro.Strong else Metro.Ink)
            lines.forEach {
                Text(it.short, fontSize = 18.sp, lineHeight = 24.sp, color = if (it.strong) Metro.Strong else if (it.quiet) Metro.Muted else Metro.Ink)
            }
            below?.invoke()
        }
        end?.let {
            it()
            Spacer(Modifier.width(10.dp))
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
fun Legend(color: Color, text: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Canvas(Modifier.size(12.dp)) { drawRect(color) }
    Small(text, Metro.Ink)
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

@Composable
fun Mono(text: String) = Text(text, color = Metro.Ink, fontSize = 15.sp, lineHeight = 21.sp, fontFamily = FontFamily.Monospace)

/** Two tiles of the same height. */
@Composable
fun Pair2(left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
    left(Modifier.weight(1f).fillMaxHeight())
    right(Modifier.weight(1f).fillMaxHeight())
}

/** The first [most] of a list, and all of it after a tap. */
@Composable
fun <T> Few(list: List<T>, most: Int, row: @Composable (Int, T) -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    list.take(if (all) list.size else most).forEachIndexed { i, one -> row(i, one) }
    if (!all && list.size > most) SmallButton("Show all ${list.size}") { all = true }
}

/** Instead of a page that is only about names. */
@Composable
fun HiddenNote() = Body("Names are hidden now. The menu of the first page shows them again.")

/** A number that changes all the time, and what it is. Always of the same size, so that the page below does not move. */
@Composable
fun BigNumber(number: Int, color: Color, what: String, more: String, quiet: String, width: Dp = 84.dp) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Text("$number", Modifier.widthIn(min = width), color = color, fontSize = 64.sp, lineHeight = 68.sp, fontWeight = FontWeight.Light, maxLines = 1)
    Column(Modifier.weight(1f)) {
        Text(what, fontSize = 20.sp, lineHeight = 25.sp, maxLines = 1)
        Text(more, fontSize = 20.sp, lineHeight = 25.sp, maxLines = 1)
        Text(quiet, color = Metro.Muted, fontSize = 16.sp, lineHeight = 21.sp, maxLines = 1)
    }
}
