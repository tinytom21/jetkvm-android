package io.github.tinytom21.jetpad.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.TextButton
import io.github.tinytom21.jetpad.AppLog
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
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
fun SetupScreen(
    initialAddress: String,
    onConnect: (String) -> Unit,
    crashReport: String? = null,
    onDismissCrash: () -> Unit = {},
) {
    var address by rememberSaveable { mutableStateOf(initialAddress) }
    val submit = { if (address.isNotBlank()) onConnect(address.trim()) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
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
            if (crashReport != null) CrashCard(crashReport, onDismissCrash)
            val context = LocalContext.current
            TextButton(onClick = { AppLog.copyToClipboard(context) }) { Text("Copy debug log") }
        }
    }
}

@Composable
private fun CrashCard(report: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Card(modifier = Modifier.widthIn(max = 480.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Jetpad crashed last time", style = MaterialTheme.typography.titleMedium)
            Text(
                "Copy these details and send them to the developer. Then tap Connect to try again.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                report,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                maxLines = 12,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText("Jetpad crash report", report))
                }) { Text("Copy details") }
                OutlinedButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}
