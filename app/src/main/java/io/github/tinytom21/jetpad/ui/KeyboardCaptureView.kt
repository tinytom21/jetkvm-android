package io.github.tinytom21.jetpad.ui

import android.content.Context
import android.text.InputType
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import io.github.tinytom21.jetpad.input.ComposingText
import io.github.tinytom21.jetpad.input.HidKeys
import io.github.tinytom21.jetpad.input.UkLayout

/**
 * An invisible view the phone keyboard types into. Nothing is kept here: every character,
 * Backspace and Enter goes straight to the PC through [sink].
 */
class KeyboardCaptureView(context: Context) : View(context) {

    interface Sink {
        /** Type text (UK layout). */
        fun text(text: String)

        /** Press and release a non-text key (HID code), with extra modifier bits. */
        fun key(hidCode: Int, modifiers: Int = 0)
    }

    var sink: Sink? = null
    private val imm = context.getSystemService(InputMethodManager::class.java)

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
    }

    fun showKeyboard() {
        requestFocus()
        // After focus has settled, or some keyboards ignore the request.
        post { imm.showSoftInput(this, 0) }
    }

    /** Takes a real mouse for the PC: the phone's pointer hides and moves come here. */
    fun captureMouse() {
        if (hasPointerCapture()) return
        requestFocus()
        requestPointerCapture()
    }

    fun hideKeyboard() {
        imm.hideSoftInputFromWindow(windowToken, 0)
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        // "Visible password" turns off predictions and autocorrect on most keyboards, so each
        // key press arrives straight away. No full-screen editor in landscape.
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE or
            EditorInfo.IME_FLAG_NO_ENTER_ACTION or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        outAttrs.initialSelStart = 0
        outAttrs.initialSelEnd = 0
        return Connection()
    }

    // Keys from a hardware keyboard, or ones the IME sends as key events to the view.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        handleKey(event) || super.onKeyDown(keyCode, event)

    override fun onKeyMultiple(keyCode: Int, repeatCount: Int, event: KeyEvent): Boolean {
        val chars = event.characters
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN && chars != null) {
            sink?.text(chars)
            return true
        }
        return super.onKeyMultiple(keyCode, repeatCount, event)
    }

    private fun handleKey(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return false
        val sink = sink ?: return false
        val mods = HidKeys.modifiersFromAndroid(event.metaState)
        val hid = HidKeys.fromAndroid(event.keyCode)
        if (hid != null) {
            sink.key(hid, mods)
            return true
        }
        // A character key: let the layout decide (it adds Shift itself where needed).
        val c = event.getUnicodeChar(event.metaState and (KeyEvent.META_CTRL_MASK or KeyEvent.META_META_MASK).inv())
        if (c != 0 && c and KeyCharacterMap.COMBINING_ACCENT == 0) {
            if (mods and (HidKeys.MOD_CTRL or HidKeys.MOD_ALT or HidKeys.MOD_WIN) != 0) {
                // Ctrl+C and friends: send the plain key with the modifiers.
                val stroke = UkLayout.strokeFor(Character.toLowerCase(c.toChar()))
                if (stroke != null) sink.key(stroke.code, mods or stroke.modifiers)
            } else {
                sink.text(String(Character.toChars(c)))
            }
            return true
        }
        return false
    }

    private inner class Connection : BaseInputConnection(this, false) {
        private val composing = ComposingText()

        private fun apply(edit: ComposingText.Edit) {
            val sink = sink ?: return
            repeat(edit.backspaces) { sink.key(HidKeys.BACKSPACE) }
            if (edit.type.isNotEmpty()) sink.text(edit.type)
        }

        override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
            apply(composing.commit(text.toString()))
            return true
        }

        override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
            apply(composing.update(text.toString()))
            return true
        }

        override fun finishComposingText(): Boolean {
            composing.finish()
            return true
        }

        override fun setComposingRegion(start: Int, end: Int): Boolean = true

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            val sink = sink ?: return true
            composing.deleteBefore(beforeLength)
            repeat(beforeLength.coerceAtMost(MAX_DELETE)) { sink.key(HidKeys.BACKSPACE) }
            repeat(afterLength.coerceAtMost(MAX_DELETE)) { sink.key(HidKeys.DELETE) }
            return true
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
            deleteSurroundingText(beforeLength, afterLength)

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            handleKey(event)
            return true
        }

        override fun performEditorAction(actionCode: Int): Boolean {
            sink?.key(HidKeys.ENTER)
            return true
        }

        // The "editor" always looks empty apart from the word being composed, so keyboards
        // send Backspace as a key press rather than trying to edit text we don't keep.
        override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence =
            composing.text.takeLast(length)

        override fun getTextAfterCursor(length: Int, flags: Int): CharSequence = ""
        override fun getSelectedText(flags: Int): CharSequence? = null
        override fun getCursorCapsMode(reqModes: Int): Int = 0
    }

    private companion object {
        const val MAX_DELETE = 64
    }
}
