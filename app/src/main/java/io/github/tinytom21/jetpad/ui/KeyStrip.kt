package io.github.tinytom21.jetpad.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tinytom21.jetpad.input.HidKeys
import io.github.tinytom21.jetpad.input.ModKey
import io.github.tinytom21.jetpad.input.ModState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val StripBackground = Color(0xF0151820)
private val KeyColor = Color(0xFF2A2F3B)
private val OnceColor = Color(0xFF2F4E8C)
private val LockedColor = Color(0xFF3D6FE0)

/** A key on the strip: label, HID code, extra modifier bits, and whether holding repeats it. */
private data class StripKeyDef(val label: String, val code: Int, val mods: Int = 0, val repeats: Boolean = false)

private val mainKeys = listOf(
    StripKeyDef("Esc", HidKeys.ESCAPE),
    StripKeyDef("Tab", HidKeys.TAB, repeats = true),
    StripKeyDef("←", HidKeys.LEFT, repeats = true),
    StripKeyDef("↑", HidKeys.UP, repeats = true),
    StripKeyDef("↓", HidKeys.DOWN, repeats = true),
    StripKeyDef("→", HidKeys.RIGHT, repeats = true),
)
private val navKeys = listOf(
    StripKeyDef("Home", HidKeys.HOME),
    StripKeyDef("End", HidKeys.END),
    StripKeyDef("PgUp", HidKeys.PAGE_UP, repeats = true),
    StripKeyDef("PgDn", HidKeys.PAGE_DOWN, repeats = true),
    StripKeyDef("Del", HidKeys.DELETE, repeats = true),
    StripKeyDef("Ins", HidKeys.INSERT),
    StripKeyDef("PrtSc", HidKeys.PRINT_SCREEN),
)
private val fKeys = (1..12).map { StripKeyDef("F$it", HidKeys.f(it)) }
private val combos = listOf(
    StripKeyDef("Ctrl+Alt+Del", HidKeys.DELETE, HidKeys.MOD_CTRL or HidKeys.MOD_ALT),
    StripKeyDef("Alt+Tab", HidKeys.TAB, HidKeys.MOD_ALT),
    StripKeyDef("Alt+F4", HidKeys.f(4), HidKeys.MOD_ALT),
)

/**
 * The always-available key row: sticky modifiers on the left, a sideways-scrolling run of
 * keys (Esc, Tab, arrows, Home/End…, F1–F12, combos) and the phone-keyboard button.
 */
@Composable
fun KeyStrip(
    modifierStates: Map<ModKey, ModState>,
    keyboardOpen: Boolean,
    onModifier: (ModKey) -> Unit,
    onKey: (code: Int, mods: Int) -> Unit,
    onToggleKeyboard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .background(StripBackground)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (mod in ModKey.entries) {
            val state = modifierStates[mod] ?: ModState.OFF
            StripKey(
                label = mod.label,
                horizontalPadding = 7.dp,
                fontSize = 13,
                color = when (state) {
                    ModState.OFF -> KeyColor
                    ModState.ONCE -> OnceColor
                    ModState.LOCKED -> LockedColor
                },
                underline = state == ModState.LOCKED,
                onPress = { onModifier(mod) },
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(6.dp))
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for ((i, group) in listOf(mainKeys, navKeys, fKeys, combos).withIndex()) {
                if (i > 0) Spacer(Modifier.width(8.dp))
                for (k in group) {
                    StripKey(
                        label = k.label,
                        width = if (k.label.length <= 2) 38.dp else Dp.Unspecified,
                        repeats = k.repeats,
                        onPress = { onKey(k.code, k.mods) },
                    )
                }
            }
        }
        StripKey(
            label = "⌨",
            width = 42.dp,
            color = if (keyboardOpen) LockedColor else KeyColor,
            fontSize = 20,
            onPress = onToggleKeyboard,
        )
    }
}

@Composable
private fun StripKey(
    label: String,
    width: Dp = Dp.Unspecified,
    color: Color = KeyColor,
    underline: Boolean = false,
    repeats: Boolean = false,
    fontSize: Int = 14,
    horizontalPadding: Dp = 10.dp,
    onPress: () -> Unit,
) {
    val view = LocalView.current
    val action by rememberUpdatedState(onPress)
    val fire = {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        action()
    }
    Box(
        modifier = Modifier
            .then(if (width != Dp.Unspecified) Modifier.width(width) else Modifier)
            .fillMaxHeight()
            .clip(RoundedCornerShape(6.dp))
            .background(color)
            .pointerInput(repeats) {
                coroutineScope {
                    detectTapGestures(onPress = {
                        // Fire on release, so swiping the strip sideways doesn't press keys;
                        // keys that repeat start repeating after a hold.
                        var repeated = false
                        val job = if (repeats) launch {
                            delay(REPEAT_DELAY_MS)
                            while (true) {
                                repeated = true
                                fire()
                                delay(REPEAT_INTERVAL_MS)
                            }
                        } else null
                        val released = tryAwaitRelease()
                        job?.cancel()
                        if (released && !repeated) fire()
                    })
                }
            }
            .then(if (width == Dp.Unspecified) Modifier.widthIn(min = 38.dp) else Modifier)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = fontSize.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        if (underline) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .width(18.dp)
                    .height(2.dp)
                    .background(Color.White),
            )
        }
    }
}

private const val REPEAT_DELAY_MS = 400L
private const val REPEAT_INTERVAL_MS = 60L
