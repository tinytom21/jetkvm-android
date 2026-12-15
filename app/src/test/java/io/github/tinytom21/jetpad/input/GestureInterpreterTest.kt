package io.github.tinytom21.jetpad.input

import io.github.tinytom21.jetpad.input.GestureAction.ButtonDown
import io.github.tinytom21.jetpad.input.GestureAction.ButtonUp
import io.github.tinytom21.jetpad.input.GestureAction.Click
import io.github.tinytom21.jetpad.input.GestureAction.GestureEnded
import io.github.tinytom21.jetpad.input.GestureAction.MoveCursor
import io.github.tinytom21.jetpad.input.GestureAction.PointAt
import io.github.tinytom21.jetpad.input.GestureAction.Scroll
import io.github.tinytom21.jetpad.input.GestureAction.ZoomPan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureInterpreterTest {
    private val g = GestureInterpreter()
    private fun p(id: Int, x: Float, y: Float) = TouchPoint(id, x, y)

    /** Runs a sequence of (time, fingers) frames and returns all actions. */
    private fun run(vararg frames: Pair<Long, List<TouchPoint>>): List<GestureAction> =
        frames.flatMap { (t, pts) -> g.onTouch(pts, t) }

    @Test
    fun tapIsLeftClick() {
        val a = run(0L to listOf(p(0, 100f, 100f)), 80L to emptyList())
        // The click waits out the double-tap window (a drag might follow)...
        assertEquals(listOf(GestureEnded), a)
        assertEquals(emptyList<GestureAction>(), g.flushPendingClick(200L))
        // ...then goes.
        assertEquals(listOf(Click(MouseButton.LEFT)), g.flushPendingClick(400L))
    }

    @Test
    fun tapClicksAtOnceInDoubleClickMode() {
        g.doubleTapDrags = false
        val a = run(0L to listOf(p(0, 100f, 100f)), 80L to emptyList())
        assertEquals(listOf(Click(MouseButton.LEFT), GestureEnded), a)
    }

    @Test
    fun slowPressWithoutMovingIsNotAClick() {
        val a = run(0L to listOf(p(0, 100f, 100f)), 600L to emptyList())
        assertEquals(listOf(GestureEnded), a)
    }

    @Test
    fun oneFingerDragMovesCursorAfterSlop() {
        val a = run(
            0L to listOf(p(0, 100f, 100f)),
            10L to listOf(p(0, 110f, 100f)), // within slop: nothing yet
            20L to listOf(p(0, 160f, 100f)),
            30L to listOf(p(0, 200f, 120f)),
            40L to emptyList(),
        )
        val moves = a.filterIsInstance<MoveCursor>()
        assertEquals(2, moves.size)
        assertEquals(50f, moves[0].dx, 0.01f)
        assertEquals(40f, moves[1].dx, 0.01f)
        assertEquals(20f, moves[1].dy, 0.01f)
        assertFalse(a.any { it is Click })
    }

    @Test
    fun doubleTapAndHoldThenDragIsClickDrag() {
        val a = run(
            0L to listOf(p(0, 100f, 100f)),
            60L to emptyList(), // first tap -> click
            200L to listOf(p(0, 100f, 100f)), // second press inside the window
            260L to listOf(p(0, 200f, 100f)), // drag
            300L to listOf(p(0, 250f, 100f)),
            900L to emptyList(),
        )
        // One press and drag, with no click before it (Windows would see a double click).
        assertFalse(a.any { it is Click })
        assertEquals(emptyList<GestureAction>(), g.flushPendingClick(2000L))
        val down = a.indexOf(ButtonDown(MouseButton.LEFT))
        val up = a.indexOf(ButtonUp(MouseButton.LEFT))
        assertTrue(down in 0 until up)
        assertTrue(a.subList(down, up).any { it is MoveCursor })
    }

    @Test
    fun doubleTapIsTwoClicks() {
        val a = run(
            0L to listOf(p(0, 100f, 100f)), 60L to emptyList(),
            150L to listOf(p(0, 102f, 101f)), 210L to emptyList(),
        )
        assertEquals(2, a.count { it == Click(MouseButton.LEFT) })
        assertFalse(a.any { it is ButtonDown })
    }

    @Test
    fun tripleTapDoesNotTurnIntoADrag() {
        // After a double-tap, a third quick press shouldn't start a drag window.
        run(0L to listOf(p(0, 100f, 100f)), 60L to emptyList(), 150L to listOf(p(0, 100f, 100f)), 210L to emptyList())
        val a = run(300L to listOf(p(0, 100f, 100f)), 360L to listOf(p(0, 200f, 100f)), 400L to emptyList())
        assertFalse(a.any { it is ButtonDown })
    }

    @Test
    fun twoFingerTapIsRightClick() {
        val a = run(
            0L to listOf(p(0, 100f, 100f)),
            20L to listOf(p(0, 100f, 100f), p(1, 300f, 100f)),
            100L to listOf(p(1, 300f, 100f)),
            120L to emptyList(),
        )
        assertEquals(listOf(Click(MouseButton.RIGHT), GestureEnded), a)
    }

    @Test
    fun pinchZooms() {
        val a = run(
            0L to listOf(p(0, 100f, 500f), p(1, 300f, 500f)),
            50L to listOf(p(0, 50f, 500f), p(1, 350f, 500f)),
            100L to emptyList(),
        )
        val z = a.filterIsInstance<ZoomPan>().single()
        assertEquals(1.5f, z.factor, 0.01f)
        assertEquals(200f, z.focusX, 0.01f)
        assertFalse(a.any { it is Click })
    }

    @Test
    fun liftingOneOfTwoFingersDoesNotMoveTheCursor() {
        val a = run(
            0L to listOf(p(0, 100f, 500f), p(1, 300f, 500f)),
            50L to listOf(p(0, 50f, 500f), p(1, 350f, 500f)),
            60L to listOf(p(1, 350f, 500f)),
            80L to listOf(p(1, 450f, 500f)),
            100L to emptyList(),
        )
        assertFalse(a.any { it is MoveCursor })
    }

    @Test
    fun threeFingerDragScrolls() {
        val a = run(
            0L to listOf(p(0, 100f, 500f), p(1, 200f, 500f), p(2, 300f, 500f)),
            50L to listOf(p(0, 100f, 400f), p(1, 200f, 400f), p(2, 300f, 400f)),
            100L to emptyList(),
        )
        val s = a.filterIsInstance<Scroll>().single()
        assertEquals(-100f, s.dy, 0.01f)
        assertFalse(a.any { it is ZoomPan })
    }

    @Test
    fun threeFingerTapIsMiddleClick() {
        val a = run(
            0L to listOf(p(0, 100f, 500f), p(1, 200f, 500f)),
            10L to listOf(p(0, 100f, 500f), p(1, 200f, 500f), p(2, 300f, 500f)),
            90L to emptyList(),
        )
        assertEquals(listOf(Click(MouseButton.MIDDLE), GestureEnded), a)
    }

    @Test
    fun directTouchPointsAndClicksWhereYouTouch() {
        g.directTouch = true
        val a = run(0L to listOf(p(0, 640f, 360f)), 400L to emptyList())
        assertEquals(listOf(PointAt(640f, 360f), Click(MouseButton.LEFT), GestureEnded), a)
    }

    @Test
    fun directTouchDragHoldsTheButton() {
        g.directTouch = true
        val a = run(0L to listOf(p(0, 100f, 100f)), 50L to listOf(p(0, 200f, 100f)), 90L to emptyList())
        assertEquals(PointAt(100f, 100f), a[0])
        assertEquals(ButtonDown(MouseButton.LEFT), a[1])
        assertEquals(PointAt(200f, 100f), a[2])
        assertEquals(ButtonUp(MouseButton.LEFT), a[3])
    }

    @Test
    fun cancelReleasesADrag() {
        run(0L to listOf(p(0, 100f, 100f)), 60L to emptyList(), 200L to listOf(p(0, 100f, 100f)),
            260L to listOf(p(0, 200f, 100f)))
        assertEquals(listOf(ButtonUp(MouseButton.LEFT), GestureEnded), g.cancel())
    }

    @Test
    fun aBounceAfterLiftingDoesNotClickAgain() {
        // Tap, then the thumb brushes the glass again 20 ms after lifting.
        val a = run(
            0L to listOf(p(0, 100f, 100f)), 70L to emptyList(),
            90L to listOf(p(0, 101f, 100f)), 110L to emptyList(),
        ) + g.flushPendingClick(1000L)
        assertEquals(1, a.count { it == Click(MouseButton.LEFT) })
    }

    @Test
    fun aFastSecondTapStillStartsADrag() {
        // From a real log: the second touch landed 67 ms after the first tap lifted.
        val a = run(
            0L to listOf(p(0, 100f, 100f)), 66L to emptyList(),
            133L to listOf(p(0, 100f, 100f)), 200L to listOf(p(0, 200f, 100f)), 900L to emptyList(),
        )
        assertTrue(a.contains(ButtonDown(MouseButton.LEFT)))
        assertFalse(a.any { it is Click })
    }

    @Test
    fun aBounceAfterMovingDoesNotClick() {
        val a = run(
            0L to listOf(p(0, 100f, 100f)), 50L to listOf(p(0, 200f, 100f)), 300L to emptyList(),
            330L to listOf(p(0, 200f, 100f)), 350L to emptyList(),
        )
        assertFalse(a.any { it is Click })
    }

    @Test
    fun realDoubleTapStillWorks() {
        val a = run(
            0L to listOf(p(0, 100f, 100f)), 70L to emptyList(),
            200L to listOf(p(0, 100f, 100f)), 260L to emptyList(),
        )
        assertEquals(2, a.count { it == Click(MouseButton.LEFT) })
    }

    @Test
    fun liftWobbleIsUndone() {
        val a = run(
            0L to listOf(p(0, 100f, 100f)),
            100L to listOf(p(0, 300f, 100f)), // deliberate move
            400L to listOf(p(0, 300f, 100f)), // resting on the target
            460L to listOf(p(0, 306f, 108f)), // thumb rolls as it lifts
            480L to emptyList(),
        )
        assertTrue(a.contains(GestureAction.UndoMovesAfter(400L)))
    }

    @Test
    fun aFlickIsNotUndone() {
        val a = run(
            0L to listOf(p(0, 100f, 100f)),
            40L to listOf(p(0, 300f, 100f)),
            70L to listOf(p(0, 600f, 100f)),
            80L to emptyList(),
        )
        assertFalse(a.any { it is GestureAction.UndoMovesAfter })
    }

    @Test
    fun heldLeftSurvivesLiftsAndATapReleasesIt() {
        assertEquals(listOf(ButtonDown(MouseButton.LEFT)), g.holdLeft())
        assertTrue(g.leftHeld)
        // Two strokes with a lift between: the cursor moves, nothing clicks or releases.
        val strokes = run(
            1000L to listOf(p(0, 100f, 100f)),
            1020L to listOf(p(0, 200f, 100f)),
            1200L to emptyList(),
            1500L to listOf(p(0, 100f, 100f)),
            1520L to listOf(p(0, 200f, 100f)),
            1700L to emptyList(),
        )
        assertTrue(strokes.any { it is MoveCursor })
        assertFalse(strokes.any { it is Click || it is ButtonUp || it is ButtonDown })
        assertTrue(g.leftHeld)
        // A quick tap lets go instead of clicking.
        val tap = run(2000L to listOf(p(0, 100f, 100f)), 2060L to emptyList())
        assertEquals(listOf(ButtonUp(MouseButton.LEFT), GestureEnded), tap)
        assertFalse(g.leftHeld)
        // The release tap doesn't start a double-tap drag.
        val next = run(2200L to listOf(p(0, 100f, 100f)), 2260L to listOf(p(0, 200f, 100f)), 2400L to emptyList())
        assertFalse(next.any { it is ButtonDown })
    }

    @Test
    fun doubleTapDragKeepsButtonWhenLiftedWithPopUpShowing() {
        val a = run(
            0L to listOf(p(0, 100f, 100f)),
            60L to emptyList(),
            200L to listOf(p(0, 100f, 100f)),
            260L to listOf(p(0, 200f, 100f)),
        )
        assertTrue(a.contains(ButtonDown(MouseButton.LEFT)))
        g.keepHeldOnLift = true
        val lift = run(1200L to emptyList())
        assertFalse(lift.any { it is ButtonUp })
        assertTrue(g.leftHeld)
        assertFalse(g.keepHeldOnLift)
        // Locking it now sends nothing more: the button is already down.
        assertEquals(emptyList<GestureAction>(), g.holdLeft())
        assertEquals(listOf(ButtonUp(MouseButton.LEFT)), g.releaseLeft())
    }

    @Test
    fun doubleTapDragStillReleasesWithoutPopUp() {
        val a = run(
            0L to listOf(p(0, 100f, 100f)),
            60L to emptyList(),
            200L to listOf(p(0, 100f, 100f)),
            260L to listOf(p(0, 200f, 100f)),
            400L to emptyList(),
        )
        assertTrue(a.contains(ButtonUp(MouseButton.LEFT)))
        assertFalse(g.leftHeld)
    }

    @Test
    fun doubleClickModeNeverDragsOnDoubleTap() {
        g.doubleTapDrags = false
        val a = run(
            0L to listOf(p(0, 100f, 100f)),
            60L to emptyList(),
            200L to listOf(p(0, 100f, 100f)),
            260L to listOf(p(0, 200f, 100f)),
            400L to emptyList(),
        )
        assertFalse(a.any { it is ButtonDown || it is ButtonUp })
        assertTrue(a.any { it is MoveCursor })
        val taps = run(1000L to listOf(p(0, 100f, 100f)), 1060L to emptyList(), 1200L to listOf(p(0, 100f, 100f)), 1260L to emptyList())
        assertEquals(2, taps.count { it is Click })
    }
}
