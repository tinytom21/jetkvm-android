package io.github.tinytom21.jetpad.input

/**
 * Follows a phone keyboard's "composing" (underlined, still-being-predicted) word and works out
 * which keys to send so the PC shows the same text: some Backspaces, then new characters.
 * Keys are sent as the word changes, so typing shows up live.
 */
class ComposingText {
    var text: String = ""
        private set

    /** The keyboard replaced the composing word with [new]. */
    fun update(new: String): Edit {
        val common = text.commonPrefixWith(new).length
        val edit = Edit(backspaces = text.length - common, type = new.substring(common))
        text = new
        return edit
    }

    /** The keyboard committed [committed] in place of the composing word. */
    fun commit(committed: String): Edit {
        val edit = update(committed)
        text = ""
        return edit
    }

    /** The composing word is now final as it stands. */
    fun finish() {
        text = ""
    }

    /** [count] characters before the cursor were deleted. */
    fun deleteBefore(count: Int) {
        text = text.dropLast(count)
    }

    data class Edit(val backspaces: Int, val type: String)
}
