package uk.co.ekult.around

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import kotlinx.coroutines.launch

/** Before the permissions are given. */
@Composable
fun AskScreen(onAnswer: () -> Unit) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        refused = !canScan(context)
        onAnswer()
    }
    Page {
        Title("around")
        Body("What your phone can hear around it, and you cannot: the devices and networks near you, and what they say about themselves.")
        Body("Android asks for two permissions: nearby devices, and the precise location, because networks can tell where you are. Around reads your position only during a walk, while \"right now\" or \"satellites\" is open, and every 15 minutes with the history on.")
        Small("It only listens. The internet is used for one thing: the map in the collection, whose server sees which area you look at. Nothing that was heard is sent. Everything it measures is kept: while the app is open, on a walk, and in the history if you switch it on. That stays on the phone until you remove the app. The collection of types, with the places where you found them, stays until you erase it.")
        BigButton("Allow") { ask.launch(PERMISSIONS) }
        if (refused) {
            Body("Not everything was allowed. The location must be \"precise\".", warning = true)
            SmallButton("Open Android's settings") {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
            }
        }
    }
}
