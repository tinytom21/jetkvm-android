package io.github.tinytom21.jetpad.input

import kotlin.math.hypot
import kotlin.math.min

/**
 * The cursor, moved like a laptop trackpad. Position is kept here (as a 0..1 fraction of the
 * remote screen) and sent to the JetKVM as an absolute position, so the app always knows
 * exactly where the cursor is.
 */
class Trackpad(
    var x: Float = 0.5f,
    var y: Float = 0.5f,
) {
    /** Overall speed multiplier (1 = the cursor moves as far as your finger on screen, when slow). */
    var speed = 1.0f

    /** How much faster flicks move the cursor than slow drags. 0 = no acceleration. */
    var acceleration = 1.0f

    /**
     * Moves by a finger movement of ([dx], [dy]) phone pixels over [dtMs] milliseconds.
     * [pixelsPerRemote] is how many phone pixels one full remote-screen width/height
     * currently covers (it grows as you zoom in, so zoomed-in movement is finer).
     */
    fun move(dx: Float, dy: Float, dtMs: Long, pixelsPerRemoteX: Float, pixelsPerRemoteY: Float) {
        if (pixelsPerRemoteX <= 0f || pixelsPerRemoteY <= 0f) return
        val gain = speed * gain(hypot(dx, dy), dtMs)
        x = (x + dx * gain / pixelsPerRemoteX).coerceIn(0f, 1f)
        y = (y + dy * gain / pixelsPerRemoteY).coerceIn(0f, 1f)
    }

    /** Puts the cursor at a remote point (direct touch), clamped to the screen. */
    fun moveTo(nx: Float, ny: Float) {
        x = nx.coerceIn(0f, 1f)
        y = ny.coerceIn(0f, 1f)
    }

    /** Absolute HID coordinates as JetKVM expects them (0..32767 on each axis). */
    fun hidX(): Int = (x * HID_MAX).toInt().coerceIn(0, HID_MAX)
    fun hidY(): Int = (y * HID_MAX).toInt().coerceIn(0, HID_MAX)

    /** Slow movement 1:1 for precision; faster flicks travel further. */
    private fun gain(distance: Float, dtMs: Long): Float {
        if (acceleration <= 0f) return 1f
        val velocity = distance / maxOf(dtMs, 1L) // phone px per ms
        // Below ~0.3 px/ms (a careful drag) no boost; ramps up to 1 + 2.5 * acceleration.
        val boost = ((velocity - 0.3f) / 2f).coerceIn(0f, 1f)
        return 1f + min(boost * 2.5f * acceleration, 4f)
    }

    companion object {
        const val HID_MAX = 32767
    }
}
