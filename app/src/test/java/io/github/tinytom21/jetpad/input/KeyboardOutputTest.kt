package io.github.tinytom21.jetpad.input

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardOutputTest {
    private val sent = mutableListOf<Pair<Int, List<Int>>>()
    private var time = 0L
    private val kb = KeyboardOutput(
        send = { modifier, keys -> sent += modifier to keys.toList() },
        now = { time },
    )

    @Test
    fun tapPressesThenReleases() {
        kb.tap(HidKeys.ESCAPE)
        assertEquals(listOf(0 to listOf(HidKeys.ESCAPE), 0 to emptyList()), sent)
    }

    @Test
    fun typingUsesShiftWhereTheLayoutNeedsIt() {
        val skipped = kb.type("a@")
        assertEquals("", skipped)
        assertEquals(
            listOf(
                0 to listOf(HidKeys.A), 0 to emptyList(),
                HidKeys.MOD_SHIFT to listOf(HidKeys.QUOTE), 0 to emptyList(),
            ),
            sent,
        )
    }

    @Test
    fun untypeableCharactersAreSkippedAndReported() {
        assertEquals("é", kb.type("café"))
        assertEquals(6, sent.size) // c, a, f
    }

    @Test
    fun oneShotModifierIsHeldThenLetGoAfterOneKey() {
        kb.toggle(ModKey.CTRL)
        assertEquals(ModState.ONCE, kb.modifiers.value[ModKey.CTRL])
        assertEquals(HidKeys.MOD_CTRL to emptyList<Int>(), sent.last()) // held on the PC now
        sent.clear()

        kb.type("cv")
        assertEquals(HidKeys.MOD_CTRL to listOf(HidKeys.A + 2), sent[0]) // Ctrl+C
        assertEquals(0 to emptyList<Int>(), sent.last())
        assertEquals(0 to listOf(HidKeys.A + 21), sent[sent.size - 2]) // plain v
        assertEquals(ModState.OFF, kb.modifiers.value[ModKey.CTRL])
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
        assertEquals(HidKeys.MOD_SHIFT to emptyList<Int>(), sent.last())
        time += 2000
        kb.toggle(ModKey.SHIFT)
        assertEquals(ModState.OFF, kb.modifiers.value[ModKey.SHIFT])
        assertEquals(0 to emptyList<Int>(), sent.last())
    }

    @Test
    fun slowSecondTapLetsGo() {
        kb.toggle(ModKey.WIN)
        time += 1000
        kb.toggle(ModKey.WIN)
        assertEquals(ModState.OFF, kb.modifiers.value[ModKey.WIN])
        // Win down then up with nothing in between: opens the Start menu, like a real key.
        assertEquals(listOf(HidKeys.MOD_WIN to emptyList(), 0 to emptyList<Int>()), sent)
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
        assertEquals(HidKeys.MOD_ALT to emptyList<Int>(), sent.last())
    }

    @Test
    fun releaseAllClearsEverything() {
        kb.toggle(ModKey.CTRL)
        kb.releaseAll()
        assertEquals(0, kb.heldBits)
        assertEquals(0 to emptyList<Int>(), sent.last())
    }
}

class KeyboardOutputDeviceTypingTest {
    @Test
    fun textGoesToTheDeviceWhenItCanTypeAndOneShotModifiersAreThenReleased() {
        val sent = mutableListOf<Pair<Int, List<Int>>>()
        val typed = mutableListOf<String>()
        val kb = KeyboardOutput(
            send = { m, k -> sent += m to k.toList() },
            now = { 0L },
            deviceTyping = { typed += it; true },
        )
        kb.toggle(ModKey.CTRL)
        assertEquals("", kb.type("it’s"))
        assertEquals(listOf("it's"), typed)
        assertEquals(0 to emptyList<Int>(), sent.last())
    }

    @Test
    fun fallsBackToKeyPressesWhenTheDeviceCant() {
        val sent = mutableListOf<Pair<Int, List<Int>>>()
        val kb = KeyboardOutput(send = { m, k -> sent += m to k.toList() }, now = { 0L }, deviceTyping = { false })
        kb.type("a")
        assertEquals(listOf(0 to listOf(HidKeys.A), 0 to emptyList()), sent)
    }
}
