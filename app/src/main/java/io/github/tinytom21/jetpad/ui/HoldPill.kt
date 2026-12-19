package io.github.tinytom21.jetpad.ui

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tinytom21.jetpad.input.InputController
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The hold pop-up: rest one finger still for a moment (0.6 s on a fresh touch, 0.9 s after
 * moving; any movement starts the wait again) and a small pill appears beside it with
 * "Hold left" and "Right click". "Hold left" keeps the left button down while the thumb lifts
 * and strokes again, so something can be dragged further than one swipe; a tap on the picture
 * (or on the pill) lets go.
 *
 * Rest still a little longer in the middle of a double-tap drag and the pill appears too: lift
 * then, and the button stays down for a moment so "Hold left" can be tapped. If it isn't, the
 * drag drops after a moment, or at once when the picture is touched (that touch then works
 * as normal, so a double tap straight after is still a double click).
 */
class HoldPill(private val input: InputController, private val density: Float) {
    /** Where the pill is (view px, where the finger rested) and what it shows; null = hidden. */
    data class State(val x: Float, val y: Float, val held: Boolean, val locked: Boolean)

    var state by mutableStateOf<State?>(null)
        private set

    var enabled = true

    private val handler = Handler(Looper.getMainLooper())
    private var oneFinger = false
    private var anchorX = 0f
    private var anchorY = 0f
    private val showSoon = Runnable {
        // Mid-drag, wait a little longer: a short pause to aim before dropping is normal.
        if (input.interpreter.isDragging) handler.postDelayed(showNow, DRAG_EXTRA_MS) else offer()
    }
    private val showNow = Runnable { offer() }
    private val hideSoon = Runnable { if (state?.held != true) state = null }
    private val dropSoon = Runnable {
        // The drag lifted with the pill showing but "Hold left" wasn't tapped: drop it.
        if (state?.locked != true) release()
    }

    /** Call before the touch goes to the gesture interpreter. */
    fun beforeTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                handler.removeCallbacks(hideSoon)
                handler.removeCallbacks(dropSoon)
                val s = state
                // A drag lifted with the pill up, and "Hold left" wasn't tapped: drop it now,
                // so this touch is an ordinary one.
                if (s != null && s.held && !s.locked) release()
                if (s != null && !s.held) state = null
                oneFinger = true
                restartWait(event, HOLD_MS)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                oneFinger = false
                cancelWait()
            }
            MotionEvent.ACTION_MOVE -> if (oneFinger &&
                hypot(event.x - anchorX, event.y - anchorY) > STILL_SLOP_DP * density
            ) {
                // Still moving, even slowly: the wait starts again from here, so the pill only
                // comes once the finger has truly stopped.
                if (state?.held == false) {
                    state = null
                    input.interpreter.keepHeldOnLift = false
                }
                restartWait(event, HOLD_AFTER_MOVE_MS)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                oneFinger = false
                cancelWait()
            }
        }
    }

    /** Call after the touch went to the gesture interpreter. */
    fun afterTouch(event: MotionEvent) {
        val action = event.actionMasked
        if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) return
        val s = state
        when {
            // A tap let go of a held button.
            !input.leftHeld && s != null && s.held -> state = null
            // A drag lifted while the pill showed: its button is still down for now.
            input.leftHeld && s != null && !s.held -> {
                state = s.copy(held = true, locked = false)
                handler.postDelayed(dropSoon, DROP_MS)
            }
            input.leftHeld && s == null -> state = State(event.x, event.y, held = true, locked = true)
            s != null && !s.held -> handler.postDelayed(hideSoon, HIDE_MS)
        }
    }

    private fun restartWait(event: MotionEvent, delayMs: Long) {
        anchorX = event.x
        anchorY = event.y
        cancelWait()
        if (enabled && state?.held != true) handler.postDelayed(showSoon, delayMs)
    }

    private fun cancelWait() {
        handler.removeCallbacks(showSoon)
        handler.removeCallbacks(showNow)
    }

    private fun offer() {
        if (!enabled || !oneFinger || state != null) return
        state = State(anchorX, anchorY, held = false, locked = false)
        input.interpreter.keepHeldOnLift = true
    }

    fun holdLeft() {
        handler.removeCallbacks(hideSoon)
        handler.removeCallbacks(dropSoon)
        input.holdLeft()
        val s = state ?: State(anchorX, anchorY, held = true, locked = true)
        state = s.copy(held = true, locked = true)
    }

    fun release() {
        handler.removeCallbacks(dropSoon)
        input.releaseLeft()
        state = null
    }

    fun rightClick() {
        handler.removeCallbacks(hideSoon)
        if (input.leftHeld) input.releaseLeft()
        input.rightClick()
        state = null
    }

    /** Let go of everything (the menu opened, the connection dropped). */
    fun reset() {
        cancelWait()
        handler.removeCallbacks(hideSoon)
        handler.removeCallbacks(dropSoon)
        if (input.leftHeld) input.releaseLeft()
        input.interpreter.keepHeldOnLift = false
        state = null
    }

    private companion object {
        /** Finger down and not moved at all: a plain long press. */
        const val HOLD_MS = 600L
        /** Finger moved, then stopped: wait a bit longer, as a pause to aim is normal. */
        const val HOLD_AFTER_MOVE_MS = 900L
        const val HIDE_MS = 3000L
        const val DRAG_EXTRA_MS = 400L
        const val DROP_MS = 2000L
        /**
         * How far the finger can drift and still count as resting. Kept small: with a bigger
         * allowance, slow, careful cursor moves counted as resting and the pill came up mid-move.
         */
        const val STILL_SLOP_DP = 4f
    }
}

private val Orange = Color(0xFFF59E0B)

/** Draws the [HoldPill] above where the finger rested, kept on screen. */
@Composable
fun HoldPillView(pill: HoldPill, areaSize: IntSize) {
    val s = pill.state ?: return
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val gap = with(density) { 56.dp.toPx() }
    val margin = with(density) { 8.dp.toPx() }
    val x = (s.x - size.width / 2f).coerceIn(margin, (areaSize.width - size.width - margin).coerceAtLeast(margin))
    val above = s.y - gap - size.height
    val y = if (above > margin) above else (s.y + gap).coerceAtMost(areaSize.height - size.height - margin)
    Row(
        modifier = Modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .onSizeChanged { size = it }
            .background(Color(0xEE1B1F27), RoundedCornerShape(24.dp))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(24.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (s.locked) {
            PillButton("Left held · tap to let go", Icons.Filled.LockOpen, Orange, filled = true) { pill.release() }
        } else {
            PillButton(
                if (s.held) "Keep holding" else "Hold left",
                Icons.Filled.Lock,
                Orange,
                filled = false,
            ) { pill.holdLeft() }
            PillButton("Right click", Icons.Filled.Mouse, Color(0xFF60A5FA), filled = false) { pill.rightClick() }
        }
    }
}

@Composable
private fun PillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    filled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (filled) color else Color.Transparent)
            .border(1.5.dp, color, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) Color.Black else color, modifier = Modifier.size(18.dp))
        Text(label, color = if (filled) Color.Black else Color.White, fontSize = 14.sp, maxLines = 1)
    }
}
