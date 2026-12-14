package io.github.tinytom21.jetpad.jetkvm

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HidRpcTest {
    @Test
    fun handshake() = assertArrayEquals(byteArrayOf(0x01, 0x01), HidRpc.handshake())

    @Test
    fun keyboardReport() {
        assertArrayEquals(byteArrayOf(0x02, 0x02, 0x34), HidRpc.keyboardReport(0x02, intArrayOf(0x34)))
        assertArrayEquals(byteArrayOf(0x02, 0x00), HidRpc.keyboardReport(0, IntArray(0)))
    }

    @Test
    fun typeTextHeaderThenUtf8() {
        // type, flags, run, delay as big-endian uint16 (20 ms), then the text.
        val msg = HidRpc.typeText(flags = 0, run = 0, text = "£a")
        assertArrayEquals(byteArrayOf(0x0A, 0, 0, 0, 20), msg.copyOfRange(0, 5))
        assertEquals("£a", String(msg, 5, msg.size - 5, Charsets.UTF_8))
    }

    @Test
    fun pasteIsSplitWithFirstAndLastMarked() {
        val msgs = HidRpc.pasteMessages(run = 7, text = "abcde", max = 2)
        assertEquals(3, msgs.size)
        assertEquals(HidRpc.TYPE_TEXT_PASTE or HidRpc.TYPE_TEXT_FIRST, msgs[0][1].toInt())
        assertEquals(HidRpc.TYPE_TEXT_PASTE, msgs[1][1].toInt())
        assertEquals(HidRpc.TYPE_TEXT_PASTE or HidRpc.TYPE_TEXT_LAST, msgs[2][1].toInt())
        assertEquals(7, msgs[0][2].toInt())
        assertEquals("e", String(msgs[2], 5, msgs[2].size - 5, Charsets.UTF_8))
    }

    @Test
    fun singlePiecePasteIsFirstAndLast() {
        val msgs = HidRpc.pasteMessages(run = 1, text = "hi")
        assertEquals(1, msgs.size)
        assertEquals(HidRpc.TYPE_TEXT_PASTE or HidRpc.TYPE_TEXT_FIRST or HidRpc.TYPE_TEXT_LAST, msgs[0][1].toInt())
    }

    @Test
    fun chunksNeverSplitAnEmoji() {
        assertEquals(listOf("a😀", "b"), HidRpc.chunkByCodePoints("a😀b", 2))
    }

    @Test
    fun keypress() {
        assertArrayEquals(byteArrayOf(0x05, 0x28, 1), HidRpc.keypress(0x28, true))
        assertArrayEquals(byteArrayOf(0x05, 0xE1.toByte(), 0), HidRpc.keypress(0xE1, false))
    }

    @Test
    fun pastePiecesUseTheQuickerDelay() {
        val msg = HidRpc.pasteMessages(run = 1, text = "x").single()
        assertEquals(HidRpc.PASTE_DELAY_MS, msg[4].toInt())
    }
}
