package io.github.tinytom21.jetpad.input

import android.os.Handler
import android.os.Looper
import org.json.JSONObject

/**
 * Sends the mouse to the JetKVM (JSON-RPC `absMouseReport` / `wheelReport`).
 *
 * Cursor moves are coalesced to at most one report per [MOVE_INTERVAL_MS], so a fast finger
 * doesn't flood the link; button changes go out immediately (after any pending move).
 * Call from the main thread.
 */
class MouseOutput(private val send: (method: String, params: JSONObject) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private var x = 0
    private var y = 0
    private var buttons = 0
    private var movePending = false
    private val wheel = WheelAccumulator()

    fun moveTo(hidX: Int, hidY: Int) {
        x = hidX
        y = hidY
        if (!movePending) {
            movePending = true
            handler.postDelayed(::flushMove, MOVE_INTERVAL_MS)
        }
    }

    fun press(button: MouseButton) = setButtons(buttons or button.bit)
    fun release(button: MouseButton) = setButtons(buttons and button.bit.inv())

    fun click(button: MouseButton) {
        press(button)
        release(button)
    }

    /** Releases any held buttons (e.g. when the connection drops mid-drag). */
    fun releaseAll() {
        if (buttons != 0) setButtons(0)
    }

    /** Finger travel in phone pixels; natural (phone-style) scrolling. */
    fun scroll(dx: Float, dy: Float) {
        val (stepsY, stepsX) = wheel.add(dx, dy)
        if (stepsY != 0 || stepsX != 0) {
            send("wheelReport", JSONObject().put("wheelY", stepsY).put("wheelX", stepsX))
        }
    }

    private var notchY = 0f
    private var notchX = 0f

    /** Wheel notches from a real mouse (up and right positive), keeping fractions for later. */
    fun wheelNotches(vertical: Float, horizontal: Float) {
        notchY += vertical
        notchX += horizontal
        val y = notchY.toInt().coerceIn(-127, 127)
        val x = notchX.toInt().coerceIn(-127, 127)
        notchY -= y
        notchX -= x
        if (y != 0 || x != 0) send("wheelReport", JSONObject().put("wheelY", y).put("wheelX", x))
    }

    private fun setButtons(newButtons: Int) {
        if (movePending) {
            handler.removeCallbacksAndMessages(null)
            movePending = false
        }
        buttons = newButtons
        report()
    }

    private fun flushMove() {
        movePending = false
        report()
    }

    private fun report() {
        send("absMouseReport", JSONObject().put("x", x).put("y", y).put("buttons", buttons))
    }

    companion object {
        const val MOVE_INTERVAL_MS = 16L
    }
}

/**
 * Turns finger travel into whole scroll-wheel steps, keeping the remainder so slow scrolls
 * still add up. Natural scrolling: fingers down = content down (wheel up).
 */
class WheelAccumulator(private val pixelsPerStep: Float = 40f) {
    private var accX = 0f
    private var accY = 0f

    /** Returns (wheelY, wheelX) steps to send now, each limited to a signed byte. */
    fun add(dx: Float, dy: Float): Pair<Int, Int> {
        accY += dy / pixelsPerStep
        accX += -dx / pixelsPerStep
        val y = accY.toInt().coerceIn(-127, 127)
        val x = accX.toInt().coerceIn(-127, 127)
        // Keep only a fraction of a step; anything beyond one report's limit is dropped,
        // so a huge flick doesn't keep scrolling afterwards.
        accY = (accY - y).coerceIn(-1f, 1f)
        accX = (accX - x).coerceIn(-1f, 1f)
        return Pair(y, x)
    }

    fun reset() {
        accX = 0f
        accY = 0f
    }
}
