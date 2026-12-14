package io.github.tinytom21.jetpad.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UkLayoutTest {
    @Test
    fun lettersAndDigits() {
        assertEquals(Stroke(HidKeys.A), UkLayout.strokeFor('a'))
        assertEquals(Stroke(HidKeys.A + 25, HidKeys.MOD_SHIFT), UkLayout.strokeFor('Z'))
        assertEquals(Stroke(HidKeys.DIGIT_0), UkLayout.strokeFor('0'))
    }

    @Test
    fun ukSpecificSymbols() {
        // These are where a UK keyboard differs from a US one.
        assertEquals(Stroke(HidKeys.QUOTE, HidKeys.MOD_SHIFT), UkLayout.strokeFor('@'))
        assertEquals(Stroke(HidKeys.DIGIT_1 + 1, HidKeys.MOD_SHIFT), UkLayout.strokeFor('"'))
        assertEquals(Stroke(HidKeys.DIGIT_1 + 2, HidKeys.MOD_SHIFT), UkLayout.strokeFor('£'))
        assertEquals(Stroke(HidKeys.HASH), UkLayout.strokeFor('#'))
        assertEquals(Stroke(HidKeys.HASH, HidKeys.MOD_SHIFT), UkLayout.strokeFor('~'))
        assertEquals(Stroke(HidKeys.INTL_BACKSLASH), UkLayout.strokeFor('\\'))
        assertEquals(Stroke(HidKeys.INTL_BACKSLASH, HidKeys.MOD_SHIFT), UkLayout.strokeFor('|'))
        assertEquals(Stroke(HidKeys.BACKQUOTE, HidKeys.MOD_SHIFT), UkLayout.strokeFor('¬'))
        assertEquals(Stroke(HidKeys.DIGIT_1 + 3, HidKeys.MOD_ALTGR), UkLayout.strokeFor('€'))
    }

    @Test
    fun whitespace() {
        assertEquals(Stroke(HidKeys.SPACE), UkLayout.strokeFor(' '))
        assertEquals(Stroke(HidKeys.ENTER), UkLayout.strokeFor('\n'))
        assertEquals(Stroke(HidKeys.TAB), UkLayout.strokeFor('\t'))
    }

    @Test
    fun untypeableCharacters() {
        assertNull(UkLayout.strokeFor('é'))
        assertNull(UkLayout.strokeFor("😀".first()))
    }

    @Test
    fun normalizesPhoneKeyboardPunctuation() {
        assertEquals("it's \"fine\" - ok...", UkLayout.normalize("it’s “fine” – ok…"))
        assertEquals("a\nb\nc", UkLayout.normalize("a\r\nb\rc"))
        assertEquals("plain", UkLayout.normalize("plain"))
    }
}
