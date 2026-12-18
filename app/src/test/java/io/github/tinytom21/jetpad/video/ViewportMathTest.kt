package io.github.tinytom21.jetpad.video

import org.junit.Assert.assertEquals
import org.junit.Test

class ViewportMathTest {
    private val eps = 0.01f

    @Test
    fun landscapePhoneLetterboxesSidesOf1080p() {
        // S23 landscape: 2340x1080 view, 1920x1080 video -> 1920 wide, centred.
        val r = ViewportMath.displayRect(2340f, 1080f, 1920f, 1080f, Viewport())
        assertEquals(210f, r.left, eps)
        assertEquals(0f, r.top, eps)
        assertEquals(1920f, r.width, eps)
        assertEquals(1080f, r.height, eps)
    }

    @Test
    fun portraitPhoneLetterboxesTopAndBottom() {
        val r = ViewportMath.displayRect(1080f, 2340f, 1920f, 1080f, Viewport())
        assertEquals(0f, r.left, eps)
        assertEquals(1080f, r.width, eps)
        assertEquals(607.5f, r.height, eps)
        assertEquals((2340f - 607.5f) / 2f, r.top, eps)
    }

    @Test
    fun zoomedInFollowsCentreAndClampsAtEdges() {
        // 2x zoom in a 1920x1080 view of a 1920x1080 video; ask for the far left edge.
        val r = ViewportMath.displayRect(1920f, 1080f, 1920f, 1080f, Viewport(2f, 0f, 0.5f))
        assertEquals(0f, r.left, eps) // clamped: can't scroll past the left edge
        assertEquals(3840f, r.width, eps)
        assertEquals(-540f, r.top, eps)
    }

    @Test
    fun zoomIsLimited() {
        val v = ViewportMath.clamp(1920f, 1080f, 1920f, 1080f, Viewport(0.2f, 0.9f, 0.9f))
        assertEquals(1f, v.zoom, eps)
        assertEquals(0.5f, v.centerX, eps)
        assertEquals(0.5f, v.centerY, eps)
        assertEquals(ViewportMath.MAX_ZOOM, ViewportMath.clamp(1920f, 1080f, 1920f, 1080f, Viewport(50f)).zoom, eps)
    }

    @Test
    fun pinchZoomKeepsThePointUnderTheFingers() {
        val view = Pair(2340f, 1080f)
        val start = Viewport()
        // Pinch to 2x around a point right of centre.
        val before = ViewportMath.displayRect(view.first, view.second, 1920f, 1080f, start)
        val (fx, fy) = ViewportMath.viewToRemote(before, 1500f, 400f)
        val zoomed = ViewportMath.zoomAndPan(view.first, view.second, 1920f, 1080f, start, 2f, 1500f, 400f)
        assertEquals(2f, zoomed.zoom, eps)
        val after = ViewportMath.displayRect(view.first, view.second, 1920f, 1080f, zoomed)
        val (x, y) = ViewportMath.remoteToView(after, fx, fy)
        assertEquals(1500f, x, 0.5f)
        assertEquals(400f, y, 0.5f)
    }

    @Test
    fun twoFingerPanMovesTheView() {
        val z = Viewport(3f, 0.5f, 0.5f)
        val panned = ViewportMath.zoomAndPan(1920f, 1080f, 1920f, 1080f, z, 1f, 960f, 540f, panX = 300f)
        // Dragging right shows more of the left: centre moves left.
        assertEquals(0.5f - 300f / (1920f * 3f), panned.centerX, eps)
    }

    @Test
    fun followKeepsCursorInsideTheMargin() {
        val z = Viewport(2f, 0.5f, 0.5f)
        // At 2x the view shows remote x 0.25..0.75. Put the cursor at 0.9 (off screen right).
        val v = ViewportMath.follow(1920f, 1080f, 1920f, 1080f, z, 0.9f, 0.5f, margin = 100f)
        val r = ViewportMath.displayRect(1920f, 1080f, 1920f, 1080f, v)
        val (x, _) = ViewportMath.remoteToView(r, 0.9f, 0.5f)
        assertEquals(1920f - 100f, x, 0.5f)
        // Already inside: nothing changes.
        assertEquals(z, ViewportMath.follow(1920f, 1080f, 1920f, 1080f, z, 0.5f, 0.5f, margin = 100f))
    }

    @Test
    fun followStopsAtTheRemoteEdge() {
        val z = Viewport(2f, 0.5f, 0.5f)
        val v = ViewportMath.follow(1920f, 1080f, 1920f, 1080f, z, 1f, 0.5f, margin = 100f)
        assertEquals(0.75f, v.centerX, eps) // can't scroll past the right edge
    }

    @Test
    fun actualSizeShowsOneVideoPixelPerViewPixel() {
        val v = ViewportMath.actualSize(1080f, 2000f, 1920f, 1080f, 0.1f, 0.5f)
        val r = ViewportMath.displayRect(1080f, 2000f, 1920f, 1080f, v)
        assertEquals(1920f, r.width, 0.5f)
        assertEquals(1080f, r.height, 0.5f)
        // Centred on the cursor as far as the edge allows: the left edge stays on screen.
        assertEquals(0f, r.left, 0.5f)
        // A phone bigger than the video: fitting is already actual size.
        assertEquals(1f, ViewportMath.actualSize(3000f, 2000f, 1280f, 720f, 0.5f, 0.5f).zoom, 0.001f)
    }
}
