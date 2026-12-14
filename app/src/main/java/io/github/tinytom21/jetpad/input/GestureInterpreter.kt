package io.github.tinytom21.jetpad.input

import kotlin.math.abs
import kotlin.math.hypot

/** What a gesture means for the remote computer or the view. */
sealed interface GestureAction {
    /** Trackpad movement in phone pixels. */
    data class MoveCursor(val dx: Float, val dy: Float, val dtMs: Long) : GestureAction

    /** Direct-touch: put the cursor under this view point. */
    data class PointAt(val x: Float, val y: Float) : GestureAction

    data class Click(val button: MouseButton) : GestureAction
    data class ButtonDown(val button: MouseButton) : GestureAction
    data class ButtonUp(val button: MouseButton) : GestureAction

    /** Scroll wheel, in phone pixels of finger travel (positive dy = fingers moved down). */
    data class Scroll(val dx: Float, val dy: Float) : GestureAction

    /** Pinch/pan the view: scale [factor] about ([focusX], [focusY]), then pan by ([panX], [panY]). */
    data class ZoomPan(val factor: Float, val focusX: Float, val focusY: Float, val panX: Float, val panY: Float) :
        GestureAction

    /** A gesture ended (used to save the view, release drags, and so on). */
    data object GestureEnded : GestureAction
}

enum class MouseButton(val bit: Int) { LEFT(1), RIGHT(2), MIDDLE(4) }

/** One finger on the screen. */
data class TouchPoint(val id: Int, val x: Float, val y: Float)

/**
 * Turns raw touches into [GestureAction]s.
 *
 * Trackpad mode (default):
 * - 1 finger: move the cursor; tap = left click; double-tap and hold, then drag = click-drag.
 * - 2 fingers: pinch to zoom and drag to pan the view; tap = right click.
 * - 3 fingers: scroll the wheel at the cursor; tap = middle click.
 *
 * Direct-touch mode: 1 finger points and clicks where it touches (drag = click-drag);
 * 2 and 3 fingers work as above.
 *
 * Once a gesture has used several fingers it stays that kind until every finger is lifted,
 * so lifting fingers one at a time doesn't suddenly move the cursor.
 *
 * Pure logic (no Android types), so it is unit-tested.
 */
class GestureInterpreter(
    private val touchSlop: Float = 24f,
    private val tapTimeoutMs: Long = 250,
    private val doubleTapWindowMs: Long = 300,
) {
    var directTouch = false

    private enum class Mode { NONE, ONE, TWO, THREE }

    private var mode = Mode.NONE
    private var downTime = 0L
    private var lastTime = 0L
    private var maxFingers = 0
    private var moved = false
    private val start = HashMap<Int, TouchPoint>()
    private val last = HashMap<Int, TouchPoint>()

    // Tap / double-tap-drag tracking for one finger.
    private var lastTapUpTime = -10_000L
    private var secondTapCandidate = false
    private var dragging = false

    // Two-finger state.
    private var lastSpan = 0f
    private var lastFocusX = 0f
    private var lastFocusY = 0f

    // Three-finger state.
    private var lastScrollX = 0f
    private var lastScrollY = 0f

    /** Feed every touch change: [points] are the fingers currently down (after the change). */
    fun onTouch(points: List<TouchPoint>, timeMs: Long, ended: Boolean = points.isEmpty()): List<GestureAction> {
        val out = mutableListOf<GestureAction>()
        if (mode == Mode.NONE) {
            if (points.isEmpty()) return out
            beginGesture(points, timeMs, out)
        }

        // Finger count went up: switch to the multi-finger mode.
        if (points.size > maxFingers) {
            maxFingers = points.size
            if (dragging) {
                out += GestureAction.ButtonUp(MouseButton.LEFT)
                dragging = false
            }
            mode = when {
                points.size >= 3 -> Mode.THREE
                points.size == 2 -> Mode.TWO
                else -> mode
            }
            points.forEach { p -> if (p.id !in start) start[p.id] = p }
            resetMultiFinger(points)
        } else if (points.size < last.size && points.isNotEmpty() && mode != Mode.ONE) {
            // A finger lifted mid-gesture: re-anchor so the view/scroll doesn't jump.
            resetMultiFinger(points)
        }

        if (points.isNotEmpty()) {
            when (mode) {
                Mode.ONE -> oneFinger(points[0], timeMs, out)
                Mode.TWO -> if (points.size >= 2) twoFingers(points, out)
                Mode.THREE -> if (points.size >= 3) threeFingers(points, out)
                Mode.NONE -> Unit
            }
        }

        last.clear()
        points.forEach { last[it.id] = it }
        lastTime = timeMs

        if (ended) endGesture(timeMs, out)
        return out
    }

    /** The system took the touch away (e.g. a system gesture): end without clicking. */
    fun cancel(): List<GestureAction> {
        if (mode == Mode.NONE) return emptyList()
        val out = mutableListOf<GestureAction>()
        if (dragging) out += GestureAction.ButtonUp(MouseButton.LEFT)
        dragging = false
        out += GestureAction.GestureEnded
        mode = Mode.NONE
        maxFingers = 0
        start.clear()
        last.clear()
        return out
    }

    private fun beginGesture(points: List<TouchPoint>, timeMs: Long, out: MutableList<GestureAction>) {
        mode = if (points.size >= 3) Mode.THREE else if (points.size == 2) Mode.TWO else Mode.ONE
        downTime = timeMs
        lastTime = timeMs
        maxFingers = points.size
        moved = false
        start.clear()
        last.clear()
        points.forEach { start[it.id] = it; last[it.id] = it }
        secondTapCandidate = mode == Mode.ONE && timeMs - lastTapUpTime <= doubleTapWindowMs
        if (mode == Mode.ONE && directTouch) {
            out += GestureAction.PointAt(points[0].x, points[0].y)
        }
        resetMultiFinger(points)
    }

    private fun oneFinger(p: TouchPoint, timeMs: Long, out: MutableList<GestureAction>) {
        val s = start[p.id] ?: return
        val prev = last[p.id] ?: p
        if (!moved && hypot(p.x - s.x, p.y - s.y) > touchSlop) {
            moved = true
            // Double-tap then drag (or any drag in direct-touch mode) holds the left button.
            if (secondTapCandidate || directTouch) {
                out += GestureAction.ButtonDown(MouseButton.LEFT)
                dragging = true
            }
        }
        if (!moved) return
        if (directTouch) {
            out += GestureAction.PointAt(p.x, p.y)
        } else {
            val dx = p.x - prev.x
            val dy = p.y - prev.y
            if (dx != 0f || dy != 0f) out += GestureAction.MoveCursor(dx, dy, timeMs - lastTime)
        }
    }

    private fun twoFingers(points: List<TouchPoint>, out: MutableList<GestureAction>) {
        val (fx, fy, span) = focusAndSpan(points.take(2))
        if (!moved && movedBeyondSlop(points)) moved = true
        if (!moved) return
        val factor = if (lastSpan > 0f && span > 0f) span / lastSpan else 1f
        out += GestureAction.ZoomPan(factor, lastFocusX, lastFocusY, fx - lastFocusX, fy - lastFocusY)
        lastSpan = span
        lastFocusX = fx
        lastFocusY = fy
    }

    private fun threeFingers(points: List<TouchPoint>, out: MutableList<GestureAction>) {
        val (fx, fy, _) = focusAndSpan(points.take(3))
        if (!moved && movedBeyondSlop(points)) moved = true
        if (!moved) return
        val dx = fx - lastScrollX
        val dy = fy - lastScrollY
        if (dx != 0f || dy != 0f) out += GestureAction.Scroll(dx, dy)
        lastScrollX = fx
        lastScrollY = fy
    }

    private fun endGesture(timeMs: Long, out: MutableList<GestureAction>) {
        val quick = timeMs - downTime <= tapTimeoutMs
        when {
            dragging -> {
                out += GestureAction.ButtonUp(MouseButton.LEFT)
                dragging = false
                lastTapUpTime = -10_000L
            }
            !moved && quick && maxFingers >= 3 -> out += GestureAction.Click(MouseButton.MIDDLE)
            !moved && quick && maxFingers == 2 -> out += GestureAction.Click(MouseButton.RIGHT)
            !moved && maxFingers == 1 && (quick || directTouch) -> {
                out += GestureAction.Click(MouseButton.LEFT)
                // A double-tap's second click shouldn't start another double-tap window.
                lastTapUpTime = if (secondTapCandidate) -10_000L else timeMs
            }
        }
        out += GestureAction.GestureEnded
        mode = Mode.NONE
        maxFingers = 0
        start.clear()
        last.clear()
    }

    private fun resetMultiFinger(points: List<TouchPoint>) {
        if (points.size >= 2) {
            val (fx, fy, span) = focusAndSpan(points.take(2))
            lastSpan = span
            lastFocusX = fx
            lastFocusY = fy
        }
        if (points.size >= 3) {
            val (fx, fy, _) = focusAndSpan(points.take(3))
            lastScrollX = fx
            lastScrollY = fy
        }
    }

    private fun movedBeyondSlop(points: List<TouchPoint>): Boolean = points.any { p ->
        val s = start[p.id] ?: return@any false
        abs(p.x - s.x) > touchSlop || abs(p.y - s.y) > touchSlop
    }

    private fun focusAndSpan(points: List<TouchPoint>): Triple<Float, Float, Float> {
        val fx = points.map { it.x }.average().toFloat()
        val fy = points.map { it.y }.average().toFloat()
        val span = if (points.size >= 2) hypot(points[0].x - points[1].x, points[0].y - points[1].y) else 0f
        return Triple(fx, fy, span)
    }
}
