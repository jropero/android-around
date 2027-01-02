package uk.co.ekult.around

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.core.content.edit

/** The 20 colours of Windows Phone 8, in its order. */
enum class Accent(argb: Long) {
    LIME(0xFFA4C400), GREEN(0xFF60A917), EMERALD(0xFF008A00), TEAL(0xFF00ABA9), CYAN(0xFF1BA1E2),
    COBALT(0xFF0050EF), INDIGO(0xFF6A00FF), VIOLET(0xFFAA00FF), PINK(0xFFF472D0), MAGENTA(0xFFD80073),
    CRIMSON(0xFFA20025), RED(0xFFE51400), ORANGE(0xFFFA6800), AMBER(0xFFF0A30A), YELLOW(0xFFE3C800),
    BROWN(0xFF825A2C), OLIVE(0xFF6D8764), STEEL(0xFF647687), MAUVE(0xFF76608A), TAUPE(0xFF87794E);

    val color = Color(argb)
    val label = name.lowercase()

    /** Any can be chosen, but the user is told. */
    fun isFaint(paper: Color) = contrast(color, paper) < 3f
}

/** From 1 (the same) to 21 (black on white). */
fun contrast(a: Color, b: Color): Float {
    val (dark, bright) = listOf(a.luminance(), b.luminance()).sorted()
    return (bright + 0.05f) / (dark + 0.05f)
}

/** What the user can colour. Light and dark each have their own choice: what is clear on black can be too pale on white. */
enum class Tint(val label: String, private val onWhite: Accent, private val onBlack: Accent) {
    TITLES("titles", Accent.COBALT, Accent.CYAN),
    HIGHLIGHTS("highlights", Accent.VIOLET, Accent.AMBER);

    fun usual(light: Boolean) = if (light) onWhite else onBlack

    private fun key(light: Boolean) = "${name.lowercase()}_${if (light) "light" else "dark"}"

    fun use(context: Context, accent: Accent) {
        prefs(context).edit { putString(key(Metro.light), accent.name) }
        Metro.tints += this to accent
    }

    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("colours", Context.MODE_PRIVATE)

        /** For the theme in use: after [Metro.light] is set. */
        fun load(context: Context) {
            Metro.tints = entries.mapNotNull { tint ->
                val saved = prefs(context).getString(tint.key(Metro.light), null)
                Accent.entries.find { it.name == saved }?.let { tint to it }
            }.toMap()
        }
    }
}
