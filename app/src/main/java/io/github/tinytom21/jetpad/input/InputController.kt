package io.github.tinytom21.jetpad.input

import io.github.tinytom21.jetpad.video.Viewport
import io.github.tinytom21.jetpad.video.ViewportMath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Glue between touches, the on-screen view and the remote mouse. Main thread only.
 *
 * Holds the view's zoom/position ([viewport]) and the cursor ([cursor], 0..1 of the remote
 * screen), applies [GestureAction]s to them, and sends the mouse through [mouse].
 */
class InputController(
    private val mouse: MouseOutput,
    initialViewport: Viewport,
    private val onViewportSettled: (Viewport) -> Unit,
    /** Called after a click, the end of a drag or a scroll (lets one-shot Ctrl/Shift go). */
    private val onPointerUsed: () -> Unit = {},
) {
    val interpreter = GestureInterpreter()
    private val trackpad = Trackpad()

    private val _viewport = MutableStateFlow(initialViewport)
    val viewport: StateFlow<Viewport> = _viewport.asStateFlow()

    private val _cursor = MutableStateFlow(Pair(trackpad.x, trackpad.y))
    val cursor: StateFlow<Pair<Float, Float>> = _cursor.asStateFlow()

    // Cursor position before each recent move (move time, x, y), for UndoMovesAfter.
    private val history = ArrayDeque<Triple<Long, Float, Float>>()

    private var scrolled = false

    private var viewW = 0f
    private var viewH = 0f
    private var videoW = 0f
    private var videoH = 0f

    /** How close (px) the cursor may get to the edge of the phone screen before the view follows it. */
    var followMargin = 140f

    var directTouch: Boolean
        get() = interpreter.directTouch
        set(value) {
            interpreter.directTouch = value
        }

    fun setViewSize(w: Int, h: Int) {
        viewW = w.toFloat()
        viewH = h.toFloat()
        reclamp()
    }

    fun setVideoSize(w: Int, h: Int) {
        videoW = w.toFloat()
        videoH = h.toFloat()
        reclamp()
    }

    private val ready get() = viewW > 0f && viewH > 0f && videoW > 0f && videoH > 0f

    fun handle(actions: List<GestureAction>) {
        if (!ready) return
        for (a in actions) when (a) {
            is GestureAction.MoveCursor -> {
                history.addLast(Triple(a.timeMs, trackpad.x, trackpad.y))
                if (history.size > 64) history.removeFirst()
                val r = rect()
                trackpad.move(a.dx, a.dy, a.dtMs, r.width, r.height)
                cursorMoved(follow = true)
            }
            is GestureAction.PointAt -> {
                val (nx, ny) = ViewportMath.viewToRemote(rect(), a.x, a.y)
                trackpad.moveTo(nx, ny)
                cursorMoved(follow = false)
            }
            is GestureAction.UndoMovesAfter -> {
                val before = history.firstOrNull { it.first > a.timeMs }
                if (before != null) {
                    trackpad.moveTo(before.second, before.third)
                    cursorMoved(follow = true)
                }
            }
            is GestureAction.Click -> {
                mouse.click(a.button)
                onPointerUsed()
            }
            is GestureAction.ButtonDown -> mouse.press(a.button)
            is GestureAction.ButtonUp -> {
                mouse.release(a.button)
                onPointerUsed()
            }
            is GestureAction.Scroll -> {
                scrolled = true
                mouse.scroll(a.dx, a.dy)
            }
            is GestureAction.ZoomPan -> _viewport.value = ViewportMath.zoomAndPan(
                viewW, viewH, videoW, videoH, _viewport.value, a.factor, a.focusX, a.focusY, a.panX, a.panY,
            )
            GestureAction.GestureEnded -> {
                history.clear()
                if (scrolled) {
                    scrolled = false
                    onPointerUsed()
                }
                onViewportSettled(_viewport.value)
            }
        }
    }

    /** The left button is being held down between strokes. */
    val leftHeld: Boolean get() = interpreter.leftHeld

    /** Press the left button and keep it down until [releaseLeft] or a tap. */
    fun holdLeft() = handle(interpreter.holdLeft())

    fun releaseLeft() = handle(interpreter.releaseLeft())

    fun rightClick() = handle(listOf(GestureAction.Click(MouseButton.RIGHT)))

    /** Where the cursor is on the phone's screen (view pixels), or null before video starts. */
    fun cursorInView(): Pair<Float, Float>? =
        if (ready) ViewportMath.remoteToView(rect(), trackpad.x, trackpad.y) else null

    /** Remote-screen pixels per count from a real mouse. */
    var mouseSpeed = 1f

    /** A real mouse moved by ([dx], [dy]) counts. */
    fun mouseMove(dx: Float, dy: Float) {
        if (!ready || (dx == 0f && dy == 0f)) return
        trackpad.moveTo(trackpad.x + dx * mouseSpeed / videoW, trackpad.y + dy * mouseSpeed / videoH)
        cursorMoved(follow = true)
    }

    fun mouseButton(button: MouseButton, down: Boolean) {
        if (down) {
            mouse.press(button)
        } else {
            mouse.release(button)
            onPointerUsed()
        }
    }

    /** A real mouse's wheel, in notches (up and right positive; may be fractions). */
    fun mouseWheel(vertical: Float, horizontal: Float) = mouse.wheelNotches(vertical, horizontal)

    /** Trackpad speed and flick acceleration (see [Trackpad]). */
    fun setCursorSpeed(speed: Float, acceleration: Float) {
        trackpad.speed = speed
        trackpad.acceleration = acceleration
    }

    /** Fit the whole remote screen again. */
    fun resetZoom() {
        _viewport.value = Viewport()
        onViewportSettled(_viewport.value)
    }

    /** True when the whole remote screen fits (not zoomed in). */
    val isFit: Boolean get() = _viewport.value.zoom <= 1.01f

    /**
     * Zooms so one remote pixel covers one phone pixel (the sharpest picture), centred on the
     * cursor. When the phone is as big as the remote screen or bigger, fitting is already that.
     */
    fun zoomToActualSize() {
        if (!ready) return
        _viewport.value = ViewportMath.actualSize(viewW, viewH, videoW, videoH, trackpad.x, trackpad.y)
        onViewportSettled(_viewport.value)
    }

    /** Releases held buttons, e.g. when the touch is cancelled or the connection drops. */
    fun releaseAll() = mouse.releaseAll()

    private fun cursorMoved(follow: Boolean) {
        _cursor.value = Pair(trackpad.x, trackpad.y)
        mouse.moveTo(trackpad.hidX(), trackpad.hidY())
        if (follow) {
            _viewport.value = ViewportMath.follow(
                viewW, viewH, videoW, videoH, _viewport.value, trackpad.x, trackpad.y, followMargin,
            )
        }
    }

    private fun rect() = ViewportMath.displayRect(viewW, viewH, videoW, videoH, _viewport.value)

    private fun reclamp() {
        if (ready) _viewport.value = ViewportMath.clamp(viewW, viewH, videoW, videoH, _viewport.value)
    }
}
