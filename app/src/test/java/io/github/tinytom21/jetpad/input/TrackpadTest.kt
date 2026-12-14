package io.github.tinytom21.jetpad.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackpadTest {
    @Test
    fun slowMovementTracksTheFinger() {
        val t = Trackpad(0.5f, 0.5f)
        // Remote screen drawn 1920 px wide; a slow 96 px drag = 5% of the screen.
        t.move(96f, 0f, dtMs = 1000, pixelsPerRemoteX = 1920f, pixelsPerRemoteY = 1080f)
        assertEquals(0.55f, t.x, 0.001f)
    }

    @Test
    fun fastFlicksGoFurther() {
        val slow = Trackpad(0.2f, 0.5f).apply { move(100f, 0f, 1000, 1920f, 1080f) }
        val fast = Trackpad(0.2f, 0.5f).apply { move(100f, 0f, 20, 1920f, 1080f) }
        assertTrue(fast.x > slow.x * 1.2f)
    }

    @Test
    fun zoomedInMovesFiner() {
        val fit = Trackpad(0.5f, 0.5f).apply { move(100f, 0f, 1000, 1920f, 1080f) }
        val zoomed = Trackpad(0.5f, 0.5f).apply { move(100f, 0f, 1000, 1920f * 3, 1080f * 3) }
        assertEquals((fit.x - 0.5f) / 3f, zoomed.x - 0.5f, 0.0001f)
    }

    @Test
    fun staysOnScreenAndMapsToHid() {
        val t = Trackpad(0.99f, 0.01f)
        t.move(5000f, -5000f, 1000, 1920f, 1080f)
        assertEquals(1f, t.x, 0f)
        assertEquals(0f, t.y, 0f)
        assertEquals(32767, t.hidX())
        assertEquals(0, t.hidY())
    }
}
