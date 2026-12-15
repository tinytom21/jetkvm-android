package io.github.tinytom21.jetpad.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val OS_RESOLUTIONS = listOf("1280x720", "1920x1080", "2560x1440", "3840x2160")
private val QUALITIES = listOf(1.0 to "High", 0.5 to "Medium", 0.1 to "Low")

/** Menu → Video: what the picture is, its quality, and OS Services video. */
@Composable
fun VideoPanel(
    info: VideoInfo,
    onQuality: (Double) -> Unit,
    onOsVideo: (Boolean) -> Unit,
    onOsResolution: (String) -> Unit,
    sound: SoundInfo,
    onSound: (Boolean) -> Unit,
    onVolume: (Float) -> Unit,
    onClose: () -> Unit,
) {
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
                .padding(16.dp)
                .widthIn(max = 480.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xF21B1F27))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Video & sound", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                Text("Close", color = Color(0xFF9DB7FF), fontSize = 14.sp,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClose).padding(8.dp))
            }

            val viaOs = info.source == "guest"
            Text(
                buildString {
                    if (info.width > 0) {
                        append("Picture: ${info.width} × ${info.height}")
                        if (info.fps > 0) append(", ${info.fps.toInt()} fps")
                    } else {
                        append("Picture: unknown")
                    }
                    append(if (viaOs) "\nFrom OS Services (the PC sends its screen over USB)" else "\nFrom the HDMI capture (up to 1920 × 1080)")
                },
                color = Color.White,
                fontSize = 14.sp,
            )

            Label("Quality")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((factor, label) in QUALITIES) {
                    Choice(label, selected = info.quality == factor, modifier = Modifier.weight(1f)) { onQuality(factor) }
                }
            }

            Label("Sound from the PC")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("On", selected = sound.on == true, modifier = Modifier.weight(1f)) { onSound(true) }
                Choice("Off", selected = sound.on == false, modifier = Modifier.weight(1f)) { onSound(false) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Volume", color = Color.White, fontSize = 14.sp)
                Slider(value = sound.volume, onValueChange = onVolume, modifier = Modifier.weight(1f).padding(start = 12.dp))
            }
            Text(
                if (sound.usbAudio == false) {
                    "The JetKVM's USB sound card is off. Turn on Audio in the JetKVM web UI (Settings → USB devices)."
                } else {
                    "The PC sees the JetKVM as a USB sound card: pick \"JetKVM\" as its sound output. " +
                        "Phone-call quality, a little behind the picture."
                },
                color = Color.LightGray,
                fontSize = 13.sp,
            )

            Label("OS Services video")
            if (!info.osServicesConnected) {
                Text(
                    "Install JetKVM OS Services on the PC (and turn it on in the JetKVM's settings) " +
                        "and the PC can send its screen at up to 3840 × 2160 instead of through HDMI.",
                    color = Color.LightGray,
                    fontSize = 13.sp,
                )
            } else {
                Text(
                    "OS Services is connected" + (info.osServicesOs?.let { " ($it)" } ?: "") +
                        ". With video on, the PC shows the JetKVM as an extra display at this size.",
                    color = Color.LightGray,
                    fontSize = 13.sp,
                )
                info.osVideoError?.let { Text(it, color = Color(0xFFFFB4A9), fontSize = 13.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice("On", selected = info.osVideoEnabled == true, modifier = Modifier.weight(1f)) { onOsVideo(true) }
                    Choice("Off", selected = info.osVideoEnabled == false, modifier = Modifier.weight(1f)) { onOsVideo(false) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (r in OS_RESOLUTIONS) {
                        Choice(r.replace("x", "×"), selected = info.osResolution == r, small = true,
                            modifier = Modifier.weight(1f)) { onOsResolution(r) }
                    }
                }
                Label("Clipboard")
                Text(
                    when {
                        info.osApprovalPending -> "OS Services on the PC is waiting to be approved."
                        info.guestClipboard?.write == true ->
                            "Paste from phone goes through the PC's clipboard; Copy from PC copies what's selected there."
                        else -> "The PC's clipboard isn't shared (check Clipboard in the JetKVM's OS Services settings)."
                    },
                    color = Color.LightGray,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun Label(text: String) =
    Text(text, color = Color.Gray, fontSize = 12.sp, fontWeight = FontWeight.Medium)

@Composable
private fun Choice(label: String, selected: Boolean, modifier: Modifier, small: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color(0xFF3D6FE0) else Color(0xFF2A2F3B))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = if (small) 11.sp else 14.sp, maxLines = 1)
    }
}
