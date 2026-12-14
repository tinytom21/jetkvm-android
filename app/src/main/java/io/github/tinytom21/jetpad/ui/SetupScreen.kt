package io.github.tinytom21.jetpad.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun SetupScreen(initialAddress: String, onConnect: (String) -> Unit) {
    var address by rememberSaveable { mutableStateOf(initialAddress) }
    val submit = { if (address.isNotBlank()) onConnect(address.trim()) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Jetpad", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Enter your JetKVM's address: its Tailscale name (e.g. jetkvm), " +
                    "its MagicDNS name, or its IP address. Make sure Tailscale is connected on this phone.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.widthIn(max = 480.dp),
            )
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("JetKVM address") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp),
            )
            Button(onClick = submit, enabled = address.isNotBlank()) {
                Text("Connect")
            }
        }
    }
}
