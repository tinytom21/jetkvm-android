package io.github.tinytom21.jetpad.input

import kotlin.math.abs
import kotlin.math.hypot

/** What a gesture means for the remote computer or the view. */
sealed interface GestureAction {
    /** Trackpad movement in phone pixels. */
    data class MoveCursor(val dx: Float, val dy: Float, val dtMs: Long, val timeMs: Long = 0) : GestureAction

    /**
     * Put the cursor back where it was at [timeMs]: undoes the small wobble a thumb makes as
     * it lifts off the glass, so the cursor stays where it was aimed.
     */
    data class UndoMovesAfter(val timeMs: Long) : GestureAction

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
 * Left-button hold: [holdLeft] presses the left button and keeps it down between gestures, so
 * the thumb can lift and stroke again while dragging something a long way; a tap releases it.
 * A drag that lifts while [keepHeldOnLift] is set (the hold pop-up is showing) keeps its button
 * down the same way.
 *
 * A touch that starts within [bounceMs] of the previous lift is treated as a bounce (a thumb
 * briefly touching again as it lifts): it can still move the cursor but never clicks.
 *
 * Pure logic (no Android types), so it is unit-tested.
 */
class GestureInterpreter(
    private val touchSlop: Float = 24f,
    private val tapTimeoutMs: Long = 250,
    private val doubleTapWindowMs: Long = 300,
    private val bounceMs: Long = 80,
    private val liftWindowMs: Long = 80,
    private val liftWobblePx: Float = 36f,
) {
    var directTouch = false

    /**
     * True: double-tap and hold, then drag = click-drag. False: a double tap is just a double
     * click and moving after it only moves the cursor (drag with the hold pop-up instead).
     */
    var doubleTapDrags = true

    /** Gets a line per touch start and end, for the debug log. */
    var log: ((String) -> Unit)? = null

    /** The left button is being kept down between gestures (see [holdLeft]). */
    var leftHeld = false
        private set

    /** Set while the hold pop-up shows: a drag that lifts now keeps its button down. */
    var keepHeldOnLift = false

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

    /** A double-tap drag (or direct-touch drag) has the left button down right now. */
    val isDragging: Boolean get() = dragging
    private var lastGestureEndTime = -10_000L
    private var bounce = false

    // Drag mode: a tap's click waits out the double-tap window, so that tap-then-drag reaches the
    // PC as one press and drag (as a laptop touchpad does), not a click followed by a press,
    // which Windows takes as a double click.
    private var pendingClick = false
    private var pendingClickAt = 0L

    /** A tap's click is waiting; call [flushPendingClick] once [doubleTapWindowMs] has passed. */
    val clickPending: Boolean get() = pendingClick
    val clickDelayMs: Long get() = doubleTapWindowMs

    // Recent single-finger positions, to measure the wobble as the finger lifts.
    private val recent = ArrayDeque<Triple<Long, Float, Float>>()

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
            takePendingClick(out)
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

    /** Press the left button (if a drag hasn't already) and keep it down until [releaseLeft] or a tap. */
    fun holdLeft(): List<GestureAction> {
        if (leftHeld) return emptyList()
        leftHeld = true
        if (dragging) {
            // Mid-drag: the button is already down; it just stays down at the lift.
            dragging = false
            return emptyList()
        }
        return listOf(GestureAction.ButtonDown(MouseButton.LEFT))
    }

    /** Let go of a held left button. */
    fun releaseLeft(): List<GestureAction> {
        if (!leftHeld) return emptyList()
        leftHeld = false
        lastTapUpTime = -10_000L
        return listOf(GestureAction.ButtonUp(MouseButton.LEFT))
    }

    /** Sends a waiting tap's click once the double-tap window is over and no finger is down. */
    fun flushPendingClick(timeMs: Long): List<GestureAction> {
        if (!pendingClick || mode != Mode.NONE || timeMs < pendingClickAt) return emptyList()
        val out = mutableListOf<GestureAction>()
        takePendingClick(out)
        return out
    }

    private fun takePendingClick(out: MutableList<GestureAction>) {
        if (!pendingClick) return
        pendingClick = false
        out += GestureAction.Click(MouseButton.LEFT)
    }

    /** The system took the touch away (e.g. a system gesture): end without clicking. */
    fun cancel(): List<GestureAction> {
        if (mode == Mode.NONE) return emptyList()
        val out = mutableListOf<GestureAction>()
        takePendingClick(out)
        if (dragging && keepHeldOnLift) leftHeld = true
        else if (dragging) out += GestureAction.ButtonUp(MouseButton.LEFT)
        dragging = false
        keepHeldOnLift = false
        out += GestureAction.GestureEnded
        mode = Mode.NONE
        maxFingers = 0
        start.clear()
        last.clear()
        recent.clear()
        lastGestureEndTime = lastTime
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
        // A quick second tap is a double tap, however soon it lands; only a touch soon after a
        // stroke (a thumb bouncing as it lifts) is a bounce.
        val sinceTap = timeMs - lastTapUpTime
        secondTapCandidate = mode == Mode.ONE && sinceTap in TAP_BOUNCE_MS..doubleTapWindowMs
        bounce = !secondTapCandidate && timeMs - lastGestureEndTime < bounceMs
        if (!secondTapCandidate) takePendingClick(out)
        recent.clear()
        log?.invoke(
            "down fingers=${points.size} sinceLastTap=${timeMs - lastTapUpTime}ms" +
                " sinceLastLift=${timeMs - lastGestureEndTime}ms bounce=$bounce secondTap=$secondTapCandidate" +
                " held=$leftHeld",
        )
        if (mode == Mode.ONE) recent.addLast(Triple(timeMs, points[0].x, points[0].y))
        if (mode == Mode.ONE && directTouch) {
            out += GestureAction.PointAt(points[0].x, points[0].y)
        }
        resetMultiFinger(points)
    }

    private fun oneFinger(p: TouchPoint, timeMs: Long, out: MutableList<GestureAction>) {
        val s = start[p.id] ?: return
        val prev = last[p.id] ?: p
        recent.addLast(Triple(timeMs, p.x, p.y))
        while (recent.size > 2 && recent[1].first <= timeMs - liftWindowMs) recent.removeFirst()
        if (!moved && hypot(p.x - s.x, p.y - s.y) > touchSlop) {
            moved = true
            // Double-tap then drag (or any drag in direct-touch mode) holds the left button.
            if (((secondTapCandidate && doubleTapDrags) || directTouch) && !leftHeld) {
                // The first tap's waiting click becomes this press.
                pendingClick = false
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
            if (dx != 0f || dy != 0f) out += GestureAction.MoveCursor(dx, dy, timeMs - lastTime, timeMs)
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
        log?.invoke(
            "up after ${timeMs - downTime}ms fingers=$maxFingers moved=$moved dragging=$dragging" +
                " keepHeld=$keepHeldOnLift held=$leftHeld",
        )
        liftWobble(timeMs)?.let { out += it }
        // A second touch that didn't drag: the first tap's click goes now.
        takePendingClick(out)
        when {
            dragging && keepHeldOnLift -> {
                // Lifted while the hold pop-up shows: keep the button down.
                dragging = false
                leftHeld = true
                lastTapUpTime = -10_000L
            }
            bounce && !dragging -> Unit // a bounce never clicks
            leftHeld && !moved && quick -> {
                // A tap ends the hold (and drops whatever was being dragged).
                leftHeld = false
                out += GestureAction.ButtonUp(MouseButton.LEFT)
                lastTapUpTime = -10_000L
            }
            leftHeld -> Unit // strokes while holding never click
            dragging -> {
                out += GestureAction.ButtonUp(MouseButton.LEFT)
                dragging = false
                lastTapUpTime = -10_000L
            }
            !moved && quick && maxFingers >= 3 -> out += GestureAction.Click(MouseButton.MIDDLE)
            !moved && quick && maxFingers == 2 -> out += GestureAction.Click(MouseButton.RIGHT)
            !moved && maxFingers == 1 && (quick || directTouch) -> {
                if (doubleTapDrags && !directTouch && !secondTapCandidate) {
                    // Wait: a second touch may turn this into a drag.
                    pendingClick = true
                    pendingClickAt = timeMs + doubleTapWindowMs
                } else {
                    out += GestureAction.Click(MouseButton.LEFT)
                }
                // A double-tap's second click shouldn't start another double-tap window.
                lastTapUpTime = if (secondTapCandidate) -10_000L else timeMs
            }
        }
        out += GestureAction.GestureEnded
        mode = Mode.NONE
        maxFingers = 0
        start.clear()
        last.clear()
        recent.clear()
        lastGestureEndTime = timeMs
        keepHeldOnLift = false
    }

    private companion object {
        /** A touch this soon after a tap is the thumb bouncing, not a second tap. */
        const val TAP_BOUNCE_MS = 30L
    }

    /** If the finger only wobbled a little just before lifting, undo that last bit. */
    private fun liftWobble(timeMs: Long): GestureAction? {
        if (mode != Mode.ONE || !moved || directTouch || recent.size < 2) return null
        val cutoff = timeMs - liftWindowMs
        val anchor = recent.lastOrNull { it.first <= cutoff } ?: return null
        val end = recent.last()
        if (end.first <= anchor.first) return null
        val wobble = hypot(end.second - anchor.second, end.third - anchor.third)
        return if (wobble > 0f && wobble < liftWobblePx) GestureAction.UndoMovesAfter(anchor.first) else null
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
