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
}
