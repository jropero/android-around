package uk.co.ekult.around

import android.app.UiModeManager
import android.content.Context
import androidx.core.content.edit

/** Light or dark, only for Around. Android remembers it too, and starts the screen again when it changes. */
enum class Theme(val label: String, val mode: Int) {
    PHONE("as the phone", UiModeManager.MODE_NIGHT_AUTO),
    DARK("dark", UiModeManager.MODE_NIGHT_YES),
    LIGHT("light", UiModeManager.MODE_NIGHT_NO);

    fun use(context: Context) {
        prefs(context).edit { putString("theme", name) }
        context.getSystemService(UiModeManager::class.java).setApplicationNightMode(mode)
    }

    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("theme", Context.MODE_PRIVATE)

        fun of(context: Context) = entries.find { it.name == prefs(context).getString("theme", null) } ?: PHONE
    }
}
