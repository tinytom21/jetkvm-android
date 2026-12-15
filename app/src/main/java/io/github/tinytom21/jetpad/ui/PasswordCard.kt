package io.github.tinytom21.jetpad.ui

import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import javax.crypto.Cipher

/**
 * Shown when the JetKVM has a password: unlock the saved one with a fingerprint, or type it
 * (optionally remembering it on this phone).
 */
@Composable
fun PasswordCard(
    status: ConnectionStatus,
    biometricAvailable: Boolean,
    onSubmit: (password: String, remember: Boolean) -> Unit,
    unlockCipher: () -> Cipher?,
    onUnlocked: (Cipher) -> Unit,
    onTypeInstead: () -> Unit,
    onChangeDevice: () -> Unit,
) {
    val context = LocalContext.current
    val needs = status as? ConnectionStatus.NeedsPassword
    val busy = status is ConnectionStatus.LoggingIn
    val unlock = {
        unlockCipher()?.let { cipher ->
            askFingerprint(context, "Unlock the JetKVM", "Opens the password saved on this phone", cipher,
                onSuccess = onUnlocked, onCancel = {})
        }
    }
    // Ask for the fingerprint straight away when there's a saved password.
    LaunchedEffect(needs) {
        if (needs?.unlock == true) unlock()
    }
    Column(
        modifier = Modifier
            .safeDrawingPadding()
            .padding(16.dp)
            .widthIn(max = 420.dp)
            .background(Color(0xEE1B1F27), RoundedCornerShape(18.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("This JetKVM has a password", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        needs?.message?.let { Text(it, color = Color(0xFFFFB4A9), fontSize = 14.sp) }
        when {
            busy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(modifier = Modifier.widthIn(max = 24.dp))
                Text("Logging in…", color = Color.White)
            }
            needs?.unlock == true -> {
                Button(onClick = { unlock() }) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null)
                    Text("Unlock with fingerprint", modifier = Modifier.padding(start = 8.dp))
                }
                TextButton(onClick = onTypeInstead) { Text("Type the password instead") }
            }
            else -> PasswordForm(biometricAvailable, onSubmit)
        }
        TextButton(onClick = onChangeDevice) { Text("Change JetKVM") }
    }
}

@Composable
private fun PasswordForm(biometricAvailable: Boolean, onSubmit: (String, Boolean) -> Unit) {
    var password by rememberSaveable { mutableStateOf("") }
    var remember by rememberSaveable { mutableStateOf(true) }
    val submit = { onSubmit(password, remember) }
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text("Password") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { submit() }),
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable { remember = !remember },
    ) {
        Checkbox(checked = remember, onCheckedChange = { remember = it })
        Text(
            if (biometricAvailable) "Remember it, unlocked with my fingerprint" else "Remember it on this phone",
            color = Color.White,
            fontSize = 14.sp,
        )
    }
    Button(onClick = submit, enabled = password.isNotEmpty()) { Text("Log in") }
}

/** The system fingerprint (or face) prompt, unlocking [cipher] for one use. */
fun askFingerprint(
    context: Context,
    title: String,
    subtitle: String,
    cipher: Cipher,
    onSuccess: (Cipher) -> Unit,
    onCancel: () -> Unit,
) {
    val executor = context.mainExecutor
    val prompt = BiometricPrompt.Builder(context)
        .setTitle(title)
        .setSubtitle(subtitle)
        .setNegativeButton("Cancel", executor) { _, _ -> onCancel() }
        .build()
    prompt.authenticate(
        BiometricPrompt.CryptoObject(cipher),
        CancellationSignal(),
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                result.cryptoObject?.cipher?.let(onSuccess) ?: onCancel()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onCancel()
        },
    )
}
