package io.github.tinytom21.jetpad.input

import org.junit.Assert.assertEquals
import org.junit.Test

class ComposingTextTest {
    @Test
    fun growingWordTypesOnlyNewLetters() {
        val c = ComposingText()
        assertEquals(ComposingText.Edit(0, "h"), c.update("h"))
        assertEquals(ComposingText.Edit(0, "e"), c.update("he"))
        assertEquals(ComposingText.Edit(0, "y"), c.update("hey"))
    }

    @Test
    fun autocorrectReplacesTheDifference() {
        val c = ComposingText()
        c.update("teh")
        // Keyboard commits its correction: back over "eh", type "he ".
        assertEquals(ComposingText.Edit(2, "he "), c.commit("the "))
        assertEquals("", c.text)
    }

    @Test
    fun commitWithoutComposingJustTypes() {
        assertEquals(ComposingText.Edit(0, "ok"), ComposingText().commit("ok"))
    }

    @Test
    fun finishKeepsWhatWasTyped() {
        val c = ComposingText()
        c.update("word")
        c.finish()
        assertEquals(ComposingText.Edit(0, "x"), c.update("x"))
    }
}
