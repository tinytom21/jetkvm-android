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
    /**
     * Overall speed multiplier. At 1, a medium-speed drag moves the cursor as far as your
     * finger moves over the picture.
     */
    var speed = 0.6f

    /** How much faster flicks move the cursor than medium drags. 0 = no acceleration. */
    var acceleration = 0.8f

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

    /**
     * Speed curve by finger velocity (phone px per ms):
     * - very slow (< 0.15): half speed, for landing on small targets;
     * - 0.15..0.4: ramps up to normal;
     * - faster: flicks get a boost of up to 1 + 2 * [acceleration].
     */
    private fun gain(distance: Float, dtMs: Long): Float {
        val velocity = distance / maxOf(dtMs, 1L)
        return when {
            velocity < SLOW -> PRECISION
            velocity < NORMAL -> PRECISION + (1f - PRECISION) * (velocity - SLOW) / (NORMAL - SLOW)
            else -> 1f + min((velocity - NORMAL) / 2f, 1f) * 2f * acceleration.coerceAtLeast(0f)
        }
    }

    companion object {
        const val HID_MAX = 32767
        private const val SLOW = 0.15f
        private const val NORMAL = 0.4f
        private const val PRECISION = 0.5f
    }
}
