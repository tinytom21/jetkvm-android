package io.github.tinytom21.jetpad.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhysicalKeyboardTest {
    private val sent = mutableListOf<Pair<Int, Boolean>>()
    private var keepAlives = 0
    private val scheduled = ArrayDeque<() -> Unit>()
    private val keyboard = PhysicalKeyboard(
        send = { code, down -> sent += code to down },
        keepAlive = { keepAlives++ },
        schedule = { _, action -> scheduled.addLast(action) },
    )

    private fun runTimers(n: Int) = repeat(n) { scheduled.removeFirstOrNull()?.invoke() }

    @Test
    fun mapsScanCodesByPosition() {
        assertEquals(0x14, PhysicalKeyboard.hidCode(16, 0)) // Q
        assertEquals(0x04, PhysicalKeyboard.hidCode(30, 0)) // A
        assertEquals(0x10, PhysicalKeyboard.hidCode(50, 0)) // M
        assertEquals(0x32, PhysicalKeyboard.hidCode(43, 0)) // # by Enter
        assertEquals(0x64, PhysicalKeyboard.hidCode(86, 0)) // \ by Z
        assertEquals(0xE6, PhysicalKeyboard.hidCode(100, 0)) // AltGr
        assertEquals(0x45, PhysicalKeyboard.hidCode(88, 0)) // F12
        assertNull(PhysicalKeyboard.hidCode(0, 0))
    }

    @Test
    fun heldKeyGetsKeepAlivesUntilReleased() {
        keyboard.press(0x04)
        assertEquals(listOf(0x04 to true), sent)
        runTimers(3)
        assertEquals(3, keepAlives)
        keyboard.release(0x04)
        runTimers(3)
        assertEquals(3, keepAlives)
        assertEquals(0x04 to false, sent.last())
        assertEquals(0, scheduled.size)
    }

    @Test
    fun modifiersAloneNeedNoKeepAlive() {
        keyboard.press(0xE0)
        assertEquals(0, scheduled.size)
        keyboard.press(0x06) // Ctrl+C
        keyboard.release(0x06)
        keyboard.release(0xE0)
        assertEquals(listOf(0xE0 to true, 0x06 to true, 0x06 to false, 0xE0 to false), sent)
    }

    @Test
    fun pressingTwiceSendsOnceAndReleaseAllLetsGo() {
        keyboard.press(0xE1)
        keyboard.press(0x04)
        keyboard.press(0x04)
        keyboard.releaseAll()
        assertEquals(listOf(0xE1 to true, 0x04 to true, 0x04 to false, 0xE1 to false), sent)
    }
}
