package io.github.tinytom21.jetpad

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
                // Go straight to the desktop if a JetKVM is already set up.
                var inSession by rememberSaveable { mutableStateOf(viewModel.store.address != null) }
                if (inSession) {
                    SessionScreen(viewModel, window, onExit = { inSession = false })
                } else {
                    SetupScreen(
                        initialAddress = viewModel.store.address.orEmpty(),
                        onConnect = { address ->
                            viewModel.store.address = address
                            inSession = true
                        },
                    )
                }
            }
        }
    }
}
