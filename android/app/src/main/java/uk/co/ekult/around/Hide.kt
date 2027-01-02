package uk.co.ekult.around

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether names and addresses are replaced by numbers, to show the screen to others. */
object Hide {
    private val state = MutableStateFlow(false)
    val on: StateFlow<Boolean> = state

    private fun prefs(context: Context) = context.getSharedPreferences("hide", Context.MODE_PRIVATE)

    /** Also when the app was never opened since the phone started. */
    fun isOn(context: Context) = prefs(context).getBoolean("on", false)

    fun load(context: Context) {
        state.value = isOn(context)
    }

    fun set(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean("on", on) }
        state.value = on
    }
}
