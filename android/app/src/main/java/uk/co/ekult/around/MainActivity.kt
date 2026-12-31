package uk.co.ekult.around

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Metro.light = !resources.configuration.isNightModeActive
        Tint.load(this)
        Hide.load(this)
        hideIfAsked(intent)
        val bar = if (Metro.light) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bar, bar)
        setContent {
            MetroTheme { Surface(Modifier.fillMaxSize()) { HomeScreen() } }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        hideIfAsked(intent)
    }

    /** For screenshots from the PC. It can only hide, never show: any app could send this. */
    private fun hideIfAsked(intent: Intent) {
        if (intent.getBooleanExtra("hide", false)) Hide.set(this, true)
    }
}
