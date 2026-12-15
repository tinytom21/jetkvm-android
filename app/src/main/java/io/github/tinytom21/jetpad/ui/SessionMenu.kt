package io.github.tinytom21.jetpad.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One button in the menu. [on] non-null makes it a switch that shows its state. */
data class MenuItem(val label: String, val icon: ImageVector, val on: Boolean? = null, val action: () -> Unit)

/** What the menu holds, by group. */
data class MenuContent(
    /** The things used most: big blue tiles at the top. */
    val quick: List<MenuItem>,
    /** Things done to the PC: amber tiles. */
    val pc: List<MenuItem>,
    /** On/off switches. */
    val switches: List<MenuItem>,
    /** Pages that open over the desktop: rows with an arrow. */
    val pages: List<MenuItem>,
    val onShareLog: () -> Unit,
    val onDisconnect: () -> Unit,
)

private val CardColor = Color(0xF51B1F27)
private val QuickColor = Color(0xFF2F5BD3)
private val PcColor = Color(0xFF3A2F1E)
private val PcAccent = Color(0xFFFFB547)
private val SwitchOff = Color(0xFF262B36)
private val SwitchOn = Color(0xFF143F3C)
private val SwitchAccent = Color(0xFF3DDBC4)
private val PageColor = Color(0xFF262B36)
private val Danger = Color(0xFFFF8A80)

/**
 * The menu (volume up), over a dimmed desktop; tap outside to close. Groups, top to bottom:
 * quick actions, the PC, switches, pages; then the debug log and Disconnect. Wide screens
 * (landscape) show two columns.
 */
@Composable
fun SessionMenu(title: String, subtitle: String?, content: MenuContent, onClose: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(Modifier.safeDrawingPadding().padding(12.dp), contentAlignment = Alignment.Center) {
            val wide = maxWidth >= 640.dp
            Column(
                modifier = Modifier
                    .widthIn(max = if (wide) 820.dp else 480.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(CardColor)
                    // Swallow taps on the card so they don't close the menu.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Header(title, subtitle, onClose)
                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            QuickGrid(content.quick)
                            Section("PC") { TileGrid(content.pc) { PcTile(it, Modifier.weight(1f)) } }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Section("Switches") { TileGrid(content.switches) { SwitchTile(it, Modifier.weight(1f)) } }
                            Section("Pages") { for (p in content.pages) PageRow(p) }
                        }
                    }
                } else {
                    QuickGrid(content.quick)
                    Section("PC") { TileGrid(content.pc) { PcTile(it, Modifier.weight(1f)) } }
                    Section("Switches") { TileGrid(content.switches) { SwitchTile(it, Modifier.weight(1f)) } }
                    Section("Pages") { for (p in content.pages) PageRow(p) }
                }
                Footer(content)
            }
        }
    }
}

@Composable
private fun Header(title: String, subtitle: String?, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            subtitle?.let { Text(it, color = Color.Gray, fontSize = 12.sp) }
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Close menu", tint = Color.LightGray)
        }
    }
}

@Composable
private fun Section(title: String, body: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title.uppercase(),
            color = Color.Gray,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
        )
        body()
    }
}

/** Two tiles a row. */
@Composable
private fun TileGrid(items: List<MenuItem>, tile: @Composable androidx.compose.foundation.layout.RowScope.(MenuItem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in items.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                for (item in row) tile(item)
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun QuickGrid(items: List<MenuItem>) = TileGrid(items) { item ->
    Column(
        modifier = Modifier
            .weight(1f)
            .height(76.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(QuickColor)
            .clickable(onClick = item.action)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(item.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
        Text(item.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PcTile(item: MenuItem, modifier: Modifier) {
    Row(
        modifier = modifier
            .height(60.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(PcColor)
            .border(1.dp, PcAccent.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
            .clickable(onClick = item.action)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(item.icon, contentDescription = null, tint = PcAccent, modifier = Modifier.size(22.dp))
        Text(item.label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun SwitchTile(item: MenuItem, modifier: Modifier) {
    val on = item.on == true
    Row(
        modifier = modifier
            .height(60.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (on) SwitchOn else SwitchOff)
            .clickable(onClick = item.action)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(item.icon, contentDescription = null, tint = if (on) SwitchAccent else Color.Gray, modifier = Modifier.size(22.dp))
        Text(item.label, color = Color.White, fontSize = 14.sp, lineHeight = 16.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
        // A small switch: the knob sits right when on.
        Box(
            Modifier
                .width(30.dp)
                .height(18.dp)
                .clip(CircleShape)
                .background(if (on) SwitchAccent else Color(0xFF4A5060))
                .padding(3.dp),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(if (on) Color(0xFF0E2B28) else Color.LightGray))
        }
    }
}

@Composable
private fun PageRow(item: MenuItem) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(PageColor)
            .clickable(onClick = item.action)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(item.icon, contentDescription = null, tint = Color(0xFF9DB7FF), modifier = Modifier.size(22.dp))
        Text(item.label, color = Color.White, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(start = 12.dp))
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Color.Gray)
    }
}

@Composable
private fun Footer(content: MenuContent) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            FooterButton("Share debug log", Color.LightGray, content.onShareLog)
            Spacer(Modifier.weight(1f))
            FooterButton("Disconnect", Danger, content.onDisconnect)
        }
        Text(
            "Volume up: this menu · Volume down: keyboard",
            color = Color.Gray,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun FooterButton(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}
