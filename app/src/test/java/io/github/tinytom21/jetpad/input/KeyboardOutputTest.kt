package io.github.tinytom21.jetpad.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardOutputTest {
    private val CTRL = 0xE0
    private val SHIFT = 0xE1
    private val WIN = 0xE3

    /** Everything sent: "+code" press, "-code" release, "text:…". */
    private val sent = mutableListOf<String>()
    private val waits = mutableListOf<Long>()
    private var time = 0L
    private var deviceTypes = false

    private val transport = object : KeyTransport {
        override fun key(code: Int, down: Boolean) {
            sent += (if (down) "+" else "-") + code
        }

        override val canTypeText get() = deviceTypes
        override fun typeText(text: String) {
            sent += "text:$text"
        }
    }

    private val kb = KeyboardOutput(transport, now = { time }, schedule = { ms, action ->
        waits += ms
        action()
    })

    private fun p(code: Int) = "+$code"
    private fun r(code: Int) = "-$code"

    @Test
    fun tapHoldsTheKeyThenReleases() {
        kb.tap(HidKeys.ENTER)
        assertEquals(listOf(p(HidKeys.ENTER), r(HidKeys.ENTER)), sent)
        assertEquals(listOf(KeyboardOutput.KEY_HOLD_MS), waits)
    }

    @Test
    fun shiftedCharacterPressesShiftAroundTheKey() {
        assertEquals("", kb.type("@"))
        assertEquals(listOf(p(SHIFT), p(HidKeys.QUOTE), r(HidKeys.QUOTE), r(SHIFT)), sent)
    }

    @Test
    fun untypeableCharactersAreSkippedAndReported() {
        assertEquals("é", kb.type("café"))
        assertEquals(6, sent.size) // c, a, f pressed and released
    }

    @Test
    fun oneShotModifierIsHeldThenLetGoAfterOneKey() {
        kb.toggle(ModKey.CTRL)
        assertEquals(ModState.ONCE, kb.modifiers.value[ModKey.CTRL])
        assertEquals(listOf(p(CTRL)), sent) // held on the PC now
        sent.clear()

        kb.type("cv")
        assertEquals(
            listOf(p(HidKeys.A + 2), r(HidKeys.A + 2), r(CTRL), p(HidKeys.A + 21), r(HidKeys.A + 21)),
            sent,
        )
        assertEquals(ModState.OFF, kb.modifiers.value[ModKey.CTRL])
    }

    @Test
    fun heldShiftIsNotPressedTwiceForAShiftedCharacter() {
        time = 0
        kb.toggle(ModKey.SHIFT)
        time = 100
        kb.toggle(ModKey.SHIFT) // locked
        sent.clear()
        kb.type("@")
        assertEquals(listOf(p(HidKeys.QUOTE), r(HidKeys.QUOTE)), sent)
    }

    @Test
    fun doubleTapLocksUntilTappedAgain() {
        kb.toggle(ModKey.SHIFT)
        time += 200
        kb.toggle(ModKey.SHIFT)
        assertEquals(ModState.LOCKED, kb.modifiers.value[ModKey.SHIFT])
        kb.tap(HidKeys.LEFT)
        kb.tap(HidKeys.LEFT)
        assertEquals(ModState.LOCKED, kb.modifiers.value[ModKey.SHIFT])
        assertTrue(r(SHIFT) !in sent)
        time += 2000
        kb.toggle(ModKey.SHIFT)
        assertEquals(ModState.OFF, kb.modifiers.value[ModKey.SHIFT])
        assertEquals(r(SHIFT), sent.last())
    }

    @Test
    fun slowSecondTapLetsGo() {
        kb.toggle(ModKey.WIN)
        time += 1000
        kb.toggle(ModKey.WIN)
        assertEquals(ModState.OFF, kb.modifiers.value[ModKey.WIN])
        // Win down then up with nothing in between: opens the Start menu, like a real key.
        assertEquals(listOf(p(WIN), r(WIN)), sent)
    }

    @Test
    fun mouseUseLetsGoOfOneShotModifiersOnly() {
        kb.toggle(ModKey.CTRL)
        kb.toggle(ModKey.ALT)
        time += 100
        kb.toggle(ModKey.ALT) // locked
        kb.consumeOnce()
        assertEquals(ModState.OFF, kb.modifiers.value[ModKey.CTRL])
        assertEquals(ModState.LOCKED, kb.modifiers.value[ModKey.ALT])
        assertEquals(r(CTRL), sent.last())
    }

    @Test
    fun releaseAllLetsGoOfEverythingHeld() {
        kb.toggle(ModKey.CTRL)
        kb.toggle(ModKey.SHIFT)
        sent.clear()
        kb.releaseAll()
        assertEquals(setOf(r(CTRL), r(SHIFT)), sent.toSet())
        assertEquals(0, kb.heldBits)
    }

    @Test
    fun keysWaitForTheOneBeingHeld() {
        // With a real (delayed) scheduler, later keys queue up behind the held one.
        var pending: (() -> Unit)? = null
        val slow = KeyboardOutput(transport, now = { 0L }, schedule = { _, action -> pending = action })
        slow.tap(HidKeys.ENTER)
        slow.tap(HidKeys.BACKSPACE)
        assertEquals(listOf(p(HidKeys.ENTER)), sent)
        pending!!.invoke()
        assertEquals(listOf(p(HidKeys.ENTER), r(HidKeys.ENTER), p(HidKeys.BACKSPACE)), sent)
        pending!!.invoke()
        assertEquals(r(HidKeys.BACKSPACE), sent.last())
    }

    @Test
    fun textGoesToTheDeviceWhenItCanTypeIt() {
        deviceTypes = true
        kb.toggle(ModKey.CTRL)
        assertEquals("", kb.type("it’s"))
        assertEquals(listOf(p(CTRL), "text:it's", r(CTRL)), sent)
    }

    @Test
    fun modifierCodes() {
        assertEquals(listOf(0xE1), KeyboardOutput.modifierCodes(HidKeys.MOD_SHIFT))
        assertEquals(listOf(0xE6), KeyboardOutput.modifierCodes(HidKeys.MOD_ALTGR))
        assertEquals(listOf(0xE0, 0xE2), KeyboardOutput.modifierCodes(HidKeys.MOD_CTRL or HidKeys.MOD_ALT))
    }
}
