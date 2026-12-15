package io.github.tinytom21.jetpad

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.tinytom21.jetpad.input.PhysicalKeyboard
import io.github.tinytom21.jetpad.ui.SessionScreen
import io.github.tinytom21.jetpad.ui.SessionViewModel
import io.github.tinytom21.jetpad.ui.SetupScreen

class MainActivity : ComponentActivity() {

    private val viewModel: SessionViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var crashReport by remember { mutableStateOf(CrashReports.pending(this)) }
                // Go straight to the desktop if a JetKVM is already set up, unless the app
                // crashed last time (so a crash can't trap you in a loop).
                var inSession by rememberSaveable {
                    mutableStateOf(viewModel.store.address != null && crashReport == null)
                }
                if (inSession) {
                    SessionScreen(viewModel, window, onExit = { inSession = false })
                } else {
                    SetupScreen(
                        initialAddress = viewModel.store.address.orEmpty(),
                        crashReport = crashReport,
                        onDismissCrash = {
                            CrashReports.dismiss(this)
                            crashReport = null
                        },
                        onConnect = { address ->
                            if (crashReport != null) {
                                CrashReports.dismiss(this)
                                crashReport = null
                            }
                            // A saved password belongs to the JetKVM it was typed for.
                            if (address != viewModel.store.address) viewModel.forgetPassword()
                            viewModel.store.address = address
                            inSession = true
                        },
                    )
                }
            }
        }
    }

    // A real keyboard's keys go straight to the PC, before Android or a text box sees them
    // (so Tab, arrows and Ctrl shortcuts reach the PC too).
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val handler = viewModel.physicalKeys
        if (handler != null && !isVolumeKey(event.keyCode) && PhysicalKeyboard.isFrom(event) && handler(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Key-ups won't reach us while another window has focus.
        if (!hasFocus) viewModel.physicalKeyboard.releaseAll()
    }

    // While the desktop is showing, volume up opens the menu and volume down the keyboard.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val handler = viewModel.volumeKeys
        if (handler != null && isVolumeKey(keyCode)) {
            if (event.repeatCount == 0) handler(keyCode == KeyEvent.KEYCODE_VOLUME_UP)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (viewModel.volumeKeys != null && isVolumeKey(keyCode)) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun isVolumeKey(keyCode: Int) =
        keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
}
