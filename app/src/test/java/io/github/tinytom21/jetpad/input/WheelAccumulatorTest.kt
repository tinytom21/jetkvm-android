package io.github.tinytom21.jetpad.input

import org.junit.Assert.assertEquals
import org.junit.Test

class WheelAccumulatorTest {
    @Test
    fun fingersDownScrollsUp() {
        val w = WheelAccumulator(pixelsPerStep = 40f)
        assertEquals(Pair(2, 0), w.add(0f, 85f))
    }

    @Test
    fun slowScrollingAddsUp() {
        val w = WheelAccumulator(pixelsPerStep = 40f)
        assertEquals(Pair(0, 0), w.add(0f, -15f))
        assertEquals(Pair(0, 0), w.add(0f, -15f))
        assertEquals(Pair(-1, 0), w.add(0f, -15f))
    }

    @Test
    fun fingersRightScrollsLeft() {
        val w = WheelAccumulator(pixelsPerStep = 40f)
        assertEquals(Pair(0, -1), w.add(45f, 0f))
    }

    @Test
    fun hugeMovesAreLimitedToASignedByte() {
        val w = WheelAccumulator(pixelsPerStep = 1f)
        assertEquals(127, w.add(0f, 10_000f).first)
    }
}
