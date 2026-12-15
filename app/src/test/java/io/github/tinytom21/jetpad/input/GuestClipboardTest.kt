package io.github.tinytom21.jetpad.input

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuestClipboardTest {
    private val v = 0x19
    private val c = 0x06

    @Test
    fun parsesTheVideoStateObject() {
        val g = GuestClipboard.parse(JSONObject("""{"read":true,"write":true,"primary":false,"os":"windows"}"""))!!
        assertEquals(GuestClipboard(read = true, write = true, primary = false, os = "windows"), g)
        assertNull(GuestClipboard.parse(null))
    }

    @Test
    fun windowsUsesCtrlVAndCtrlC() {
        val g = GuestClipboard(true, true, false, "windows")
        assertEquals(v to HidKeys.MOD_CTRL, g.pasteShortcut)
        assertEquals(c to HidKeys.MOD_CTRL, g.copyShortcut)
    }

    @Test
    fun linuxWithPrimaryUsesInsertShortcuts() {
        val g = GuestClipboard(true, true, true, "linux")
        assertEquals(HidKeys.INSERT to HidKeys.MOD_SHIFT, g.pasteShortcut)
        assertEquals(HidKeys.INSERT to HidKeys.MOD_CTRL, g.copyShortcut)
        assertEquals(v to HidKeys.MOD_CTRL, g.copy(primary = false).pasteShortcut)
    }

    @Test
    fun sizeLimitCountsUtf8Bytes() {
        assertTrue(GuestClipboard.fits("a".repeat(GuestClipboard.MAX_BYTES)))
        assertFalse(GuestClipboard.fits("a".repeat(GuestClipboard.MAX_BYTES + 1)))
        assertFalse(GuestClipboard.fits("€".repeat(GuestClipboard.MAX_BYTES / 3 + 1)))
    }
}
