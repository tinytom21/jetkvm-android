package io.github.tinytom21.jetpad.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tinytom21.jetpad.jetkvm.DeviceSettings
import io.github.tinytom21.jetpad.jetkvm.SettingsInfo
import io.github.tinytom21.jetpad.jetkvm.WolDevice

private val Accent = Color(0xFF9DB7FF)
private val Dim = Color.LightGray

/** Menu → Settings: cursor speed, then the JetKVM's own settings. */
@Composable
fun SettingsPanel(
    info: SettingsInfo,
    settings: DeviceSettings,
    cursorSpeed: Pair<Float, Float>,
    onCursorSpeed: (speed: Float, acceleration: Float) -> Unit,
    mouseSpeed: Float,
    onMouseSpeed: (Float) -> Unit,
    onClose: () -> Unit,
) {
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .imePadding()
                .padding(12.dp)
                .widthIn(max = 520.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xF71B1F27))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                Link("Close", onClose)
            }
            info.busy?.let { Text(it, color = Accent, fontSize = 13.sp) }

            Section("Cursor")
            val (speed, accel) = cursorSpeed
            SliderRow("Speed", speed, 0.2f..1.6f, "%.1f×".format(speed)) { onCursorSpeed(it, accel) }
            SliderRow("Flick boost", accel, 0f..1.6f, if (accel < 0.05f) "off" else "%.1f".format(accel)) {
                onCursorSpeed(speed, it)
            }
            Link("Reset to default") { onCursorSpeed(0.6f, 0.8f) }
            Label("Bluetooth mouse")
            SliderRow("Speed", mouseSpeed, 0.3f..3f, "%.1f×".format(mouseSpeed), onMouseSpeed)

            Section("Keyboard")
            KeyboardLayout(info) { settings.setLayout(it) }
            Label("Macros")
            if (info.macros.isEmpty()) {
                Note("No macros yet. Make them in the JetKVM web UI (Settings → Keyboard) and they appear here.")
            } else {
                for (row in info.macros.chunked(2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (m in row) Choice(m.name, false, Modifier.weight(1f)) { settings.runMacro(m) }
                        if (row.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }

            Section("Mouse jiggler")
            Note("Moves the mouse slightly now and then so the PC doesn't sleep or lock.")
            OnOff(info.jiggler) { settings.setJiggler(it) }

            Section("Virtual media (USB drive)")
            VirtualMedia(info, settings)

            Section("Wake-on-LAN")
            WakeOnLan(info, settings) { device ->
                confirm = "Remove ${device.name} from the list?" to { settings.removeWol(device) }
            }

            Section("JetKVM")
            Note(
                "Software ${info.appVersion ?: "…"}" + (info.systemVersion?.let { ", system $it" } ?: ""),
            )
            val update = info.update
            when {
                info.checkingUpdate -> Note("Checking for updates…")
                update == null -> {}
                update.error != null -> Note("Update check: ${update.error}")
                update.available -> Note(
                    "Update available: " + listOfNotNull(
                        update.remoteApp?.takeIf { update.appUpdate }?.let { "software $it" },
                        update.remoteSystem?.takeIf { update.systemUpdate }?.let { "system $it" },
                    ).joinToString(", "),
                )
                else -> Note("Up to date.")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("Check for updates", false, Modifier.weight(1f)) { settings.checkUpdate() }
                if (update?.available == true) {
                    Choice("Install update", true, Modifier.weight(1f)) {
                        confirm = "Install the update? The JetKVM restarts when it's done and the picture " +
                            "goes away for a minute or two." to { settings.installUpdate() }
                    }
                }
            }
            Label("Automatic updates")
            OnOff(info.autoUpdate) { settings.setAutoUpdate(it) }
            Choice("Restart the JetKVM", false, Modifier.fillMaxWidth()) {
                confirm = "Restart the JetKVM? (Not the PC.) The picture goes away for about a minute, " +
                    "then the app reconnects." to { settings.rebootJetKvm() }
            }
        }
    }
    confirm?.let { (question, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(question) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    action()
                }) { Text("Yes") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun KeyboardLayout(info: SettingsInfo, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = info.layouts.firstOrNull { it.id == info.layout }?.name ?: info.layout ?: "…"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Layout: $name", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (info.layouts.isNotEmpty()) Link(if (open) "Done" else "Change") { open = !open }
    }
    Note("Set the PC to the same layout. The app's own fallback typing (old firmware) is UK only.")
    if (open) {
        Column(
            Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF232833))
                .verticalScroll(rememberScrollState()),
        ) {
            for (l in info.layouts) {
                Text(
                    l.name,
                    color = if (l.id == info.layout) Accent else Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onPick(l.id)
                            open = false
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun VirtualMedia(info: SettingsInfo, settings: DeviceSettings) {
    val media = info.media
    if (media != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Mounted: ${media.name} (${if (media.mode == "Disk") "disk" else "CD-ROM"})",
                color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Link("Eject") { settings.unmount() }
        }
    } else {
        Note("Nothing mounted. A mounted image shows up on the PC as a USB drive (to install or rescue a system).")
    }
    Choice("Mount the OS Services installer", false, Modifier.fillMaxWidth()) { settings.mountInstaller() }

    var url by remember { mutableStateOf("") }
    var disk by remember { mutableStateOf(false) }
    Label("From a web address (the JetKVM downloads it as the PC reads)")
    Field(url, "https://…/image.iso", KeyboardType.Uri) { url = it }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice("CD-ROM", !disk, Modifier.weight(1f)) { disk = false }
        Choice("Disk", disk, Modifier.weight(1f)) { disk = true }
        Choice("Mount", false, Modifier.weight(1f)) {
            if (url.isNotBlank()) settings.mountUrl(url, if (disk) "Disk" else "CDROM")
        }
    }
    if (info.files.isNotEmpty()) {
        Label("On the JetKVM")
        for (f in info.files) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DeviceSettings.formatSize(f.size), color = Color.Gray, fontSize = 12.sp)
                }
                Link("Mount") {
                    settings.mountFile(f, if (f.name.endsWith(".iso", ignoreCase = true)) "CDROM" else "Disk")
                }
            }
        }
    }
}

@Composable
private fun WakeOnLan(info: SettingsInfo, settings: DeviceSettings, onRemove: (WolDevice) -> Unit) {
    Note("Wakes a PC on the JetKVM's network that's off or asleep (Wake-on-LAN must be on in its BIOS).")
    for (d in info.wol) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(d.name, color = Color.White, fontSize = 14.sp)
                Text(d.mac, color = Color.Gray, fontSize = 12.sp)
            }
            Choice("Wake", true, Modifier.width(80.dp)) { settings.wake(d) }
            Link("Remove") { onRemove(d) }
        }
    }
    var name by remember { mutableStateOf("") }
    var mac by remember { mutableStateOf("") }
    val macOk = DeviceSettings.validMac(mac)
    Label("Add a PC")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) { Field(name, "Name", KeyboardType.Text) { name = it } }
        Box(Modifier.weight(1.3f)) { Field(mac, "MAC aa:bb:cc:dd:ee:ff", KeyboardType.Ascii) { mac = it } }
    }
    if (mac.isNotBlank() && !macOk) Note("A MAC address is six pairs like aa:bb:cc:dd:ee:ff")
    Choice("Add", false, Modifier.fillMaxWidth()) {
        if (macOk) {
            settings.addWol(WolDevice(name.trim().ifEmpty { mac.trim() }, mac.trim()))
            name = ""
            mac = ""
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    shown: String,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 14.sp, modifier = Modifier.width(90.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        Text(shown, color = Dim, fontSize = 13.sp, modifier = Modifier.width(44.dp).padding(start = 8.dp))
    }
}

@Composable
private fun Field(value: String, placeholder: String, type: KeyboardType, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text(placeholder, fontSize = 13.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = Accent,
            unfocusedBorderColor = Color(0xFF4A5060),
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun OnOff(on: Boolean?, onSet: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice("On", on == true, Modifier.weight(1f)) { onSet(true) }
        Choice("Off", on == false, Modifier.weight(1f)) { onSet(false) }
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(color = Color(0xFF2F3542), modifier = Modifier.padding(top = 4.dp))
    Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Label(text: String) =
    Text(text, color = Color.Gray, fontSize = 12.sp, fontWeight = FontWeight.Medium)

@Composable
private fun Note(text: String) = Text(text, color = Dim, fontSize = 13.sp)

@Composable
private fun Link(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = Accent,
        fontSize = 14.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun Choice(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color(0xFF3D6FE0) else Color(0xFF2A2F3B))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
