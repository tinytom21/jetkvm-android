package io.github.tinytom21.jetpad.input

import android.view.KeyEvent

/**
 * USB HID keyboard usage codes (HID Usage Tables, page 0x07) and modifier bits, as the
 * JetKVM's `keyboardReport` expects them.
 */
object HidKeys {
    const val A = 0x04 // A..Z are 0x04..0x1D
    const val DIGIT_1 = 0x1E // 1..9 are 0x1E..0x26
    const val DIGIT_0 = 0x27
    const val ENTER = 0x28
    const val ESCAPE = 0x29
    const val BACKSPACE = 0x2A
    const val TAB = 0x2B
    const val SPACE = 0x2C
    const val MINUS = 0x2D
    const val EQUAL = 0x2E
    const val BRACKET_LEFT = 0x2F
    const val BRACKET_RIGHT = 0x30
    const val HASH = 0x32 // ISO key next to Enter (UK: # and ~)
    const val SEMICOLON = 0x33
    const val QUOTE = 0x34
    const val BACKQUOTE = 0x35
    const val COMMA = 0x36
    const val PERIOD = 0x37
    const val SLASH = 0x38
    const val CAPS_LOCK = 0x39
    const val F1 = 0x3A // F1..F12 are 0x3A..0x45
    const val PRINT_SCREEN = 0x46
    const val SCROLL_LOCK = 0x47
    const val PAUSE = 0x48
    const val INSERT = 0x49
    const val HOME = 0x4A
    const val PAGE_UP = 0x4B
    const val DELETE = 0x4C
    const val END = 0x4D
    const val PAGE_DOWN = 0x4E
    const val RIGHT = 0x4F
    const val LEFT = 0x50
    const val DOWN = 0x51
    const val UP = 0x52
    const val INTL_BACKSLASH = 0x64 // ISO key left of Z (UK: \ and |)
    const val MENU = 0x65

    fun f(n: Int): Int = F1 + (n - 1)

    // Modifier bits in the report's first byte.
    const val MOD_CTRL = 0x01
    const val MOD_SHIFT = 0x02
    const val MOD_ALT = 0x04
    const val MOD_WIN = 0x08
    const val MOD_ALTGR = 0x40 // right Alt

    /** HID code for an Android key code, for keys that aren't text (arrows, Enter, F-keys…). */
    fun fromAndroid(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> ENTER
        KeyEvent.KEYCODE_DEL -> BACKSPACE
        KeyEvent.KEYCODE_FORWARD_DEL -> DELETE
        KeyEvent.KEYCODE_TAB -> TAB
        KeyEvent.KEYCODE_ESCAPE -> ESCAPE
        KeyEvent.KEYCODE_SPACE -> SPACE
        KeyEvent.KEYCODE_DPAD_LEFT -> LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> RIGHT
        KeyEvent.KEYCODE_DPAD_UP -> UP
        KeyEvent.KEYCODE_DPAD_DOWN -> DOWN
        KeyEvent.KEYCODE_MOVE_HOME -> HOME
        KeyEvent.KEYCODE_MOVE_END -> END
        KeyEvent.KEYCODE_PAGE_UP -> PAGE_UP
        KeyEvent.KEYCODE_PAGE_DOWN -> PAGE_DOWN
        KeyEvent.KEYCODE_INSERT -> INSERT
        KeyEvent.KEYCODE_SYSRQ -> PRINT_SCREEN
        KeyEvent.KEYCODE_BREAK -> PAUSE
        KeyEvent.KEYCODE_CAPS_LOCK -> CAPS_LOCK
        KeyEvent.KEYCODE_SCROLL_LOCK -> SCROLL_LOCK
        KeyEvent.KEYCODE_MENU -> MENU
        in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> F1 + (keyCode - KeyEvent.KEYCODE_F1)
        else -> null
    }

    /** Modifier bits held in an Android key event's meta state. */
    fun modifiersFromAndroid(metaState: Int): Int {
        var m = 0
        if (metaState and KeyEvent.META_CTRL_ON != 0) m = m or MOD_CTRL
        if (metaState and KeyEvent.META_SHIFT_ON != 0) m = m or MOD_SHIFT
        if (metaState and KeyEvent.META_ALT_ON != 0) m = m or MOD_ALT
        if (metaState and KeyEvent.META_META_ON != 0) m = m or MOD_WIN
        return m
    }
}
