package io.github.tinytom21.jetpad.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tinytom21.jetpad.input.HidKeys

private val PanelBackground = Color(0xF5151820)
private val ButtonColor = Color(0xFF2A2F3B)
private val BootColor = Color(0xFF2F4E8C)

/**
 * The boot panel, shown under the desktop while the PC starts: one tap to pick Linux or
 * Windows in the boot menu, plus the keys you need in boot menus and BIOS setup.
 */
@Composable
fun BootPanel(
    downs: BootDowns,
    onBoot: (downs: Int) -> Unit,
    onKey: (code: Int) -> Unit,
    onChangeDowns: (BootDowns) -> Unit,
    onRestart: () -> Unit,
    onClose: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 320.dp)
            .background(PanelBackground)
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Boot menu",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            SmallButton("Restart PC", onClick = onRestart)
            SmallButton(if (editing) "Done" else "Edit") { editing = !editing }
            SmallButton("Close", onClick = onClose)
        }
        Text(
            if (editing) {
                "How many times Down is pressed from the top of the boot menu to reach each system."
            } else {
                "Restart the PC, then tap the system to start when the boot menu appears. " +
                    "Stop stops the countdown."
            },
            color = Color.LightGray,
            fontSize = 12.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BootButton("Linux", downs.linux, editing, { onBoot(downs.linux) }) {
                onChangeDowns(downs.copy(linux = it))
            }
            BootButton("Windows", downs.windows, editing, { onBoot(downs.windows) }) {
                onChangeDowns(downs.copy(windows = it))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PanelKey("Stop", HidKeys.HOME, onKey)
            PanelKey("↑", HidKeys.UP, onKey)
            PanelKey("↓", HidKeys.DOWN, onKey)
            PanelKey("Enter", HidKeys.ENTER, onKey)
            PanelKey("Esc", HidKeys.ESCAPE, onKey)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in listOf(2, 8, 10, 11, 12)) PanelKey("F$n", HidKeys.f(n), onKey)
            PanelKey("Del", HidKeys.DELETE, onKey)
        }
    }
}

@Composable
private fun RowScope.BootButton(
    label: String,
    downs: Int,
    editing: Boolean,
    onBoot: () -> Unit,
    onChange: (Int) -> Unit,
) {
    if (editing) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ButtonColor),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("−", color = Color.White, fontSize = 22.sp, textAlign = TextAlign.Center,
                modifier = Modifier.width(44.dp).clickable { onChange((downs - 1).coerceAtLeast(0)) })
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, color = Color.White, fontSize = 14.sp)
                Text("$downs down", color = Color.LightGray, fontSize = 12.sp)
            }
            Text("+", color = Color.White, fontSize = 22.sp, textAlign = TextAlign.Center,
                modifier = Modifier.width(44.dp).clickable { onChange((downs + 1).coerceAtMost(20)) })
        }
    } else {
        PanelButton(label, BootColor, height = 56.dp, fontSize = 17, onClick = onBoot)
    }
}

@Composable
private fun RowScope.PanelKey(label: String, code: Int, onKey: (Int) -> Unit) =
    PanelButton(label, ButtonColor, onClick = { onKey(code) })

@Composable
private fun RowScope.PanelButton(
    label: String,
    color: Color,
    height: Dp = 44.dp,
    fontSize: Int = 14,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    Box(
        modifier = Modifier
            .weight(1f)
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(color)
            .clickable {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = fontSize.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun SmallButton(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = Color(0xFF9DB7FF),
        fontSize = 14.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/**
 * Asks before restarting the PC, and which system it's running: the restart command is typed
 * differently on Windows and Linux. The system OS Services reports comes first.
 */
@Composable
fun RestartDialog(detectedOs: String?, onRestart: (os: String) -> Unit, onDismiss: () -> Unit) {
    val systems = listOf("windows" to "Windows", "linux" to "Linux")
        .sortedByDescending { it.first == detectedOs }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restart the PC?") },
        text = {
            Text(
                "This types the restart command on the PC (Windows: Win+R, Linux: a terminal), so " +
                    "the PC needs to be unlocked at its desktop. Unsaved work is lost. The boot panel " +
                    "stays open so you can pick a system when the boot menu appears.",
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                for ((os, label) in systems) {
                    val text = "Restart $label" + if (os == detectedOs) " (running now)" else ""
                    if (detectedOs == null || os == detectedOs) {
                        Button(onClick = { onRestart(os) }) { Text(text) }
                    } else {
                        OutlinedButton(onClick = { onRestart(os) }) { Text(text) }
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
