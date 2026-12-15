package io.github.tinytom21.jetpad.input

import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent

/**
 * A real keyboard (Bluetooth or USB) connected to the phone: each key is pressed and released on
 * the PC exactly as on the keyboard, by its position, so the PC's own layout decides the
 * character (set the PC to the keyboard's layout).
 *
 * The JetKVM lets go of a held key after 100 ms unless told it's still held, so while a key
 * is down this sends a keep-alive every [KEEPALIVE_MS], as JetKVM's web UI does; the PC then
 * repeats the key itself.
 */
class PhysicalKeyboard(
    private val send: (code: Int, down: Boolean) -> Unit,
    private val keepAlive: () -> Unit,
    private val schedule: (delayMs: Long, action: () -> Unit) -> Unit = { delay, action ->
        mainHandler.postDelayed(action, delay)
    },
) {
    private val held = linkedSetOf<Int>()
    private var ticking = false

    /** Handles a key event from a real keyboard; false if it isn't a key the PC has. */
    fun onKey(event: KeyEvent): Boolean {
        val code = hidCode(event.scanCode, event.keyCode) ?: return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) press(code)
            KeyEvent.ACTION_UP -> release(code)
        }
        return true
    }

    fun press(code: Int) {
        if (!held.add(code)) return
        send(code, true)
        if (!isModifier(code) && !ticking) {
            ticking = true
            schedule(KEEPALIVE_MS, ::tick)
        }
    }

    fun release(code: Int) {
        if (held.remove(code)) send(code, false)
    }

    /** Lets go of every held key (e.g. when the app loses focus and won't see the key-ups). */
    fun releaseAll() {
        for (code in held.toList().asReversed()) send(code, false)
        held.clear()
    }

    private fun tick() {
        if (held.none { !isModifier(it) }) {
            ticking = false
            return
        }
        keepAlive()
        schedule(KEEPALIVE_MS, ::tick)
    }

    companion object {
        const val KEEPALIVE_MS = 50L

        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

        fun isModifier(code: Int) = code in 0xE0..0xE7

        /** True for an event from a real typing keyboard (not the screen keyboard or phone buttons). */
        fun isFrom(event: KeyEvent): Boolean {
            val device = event.device ?: return false
            return !device.isVirtual &&
                event.isFromSource(InputDevice.SOURCE_KEYBOARD) &&
                device.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
        }

        /**
         * The HID usage for a key: by Linux scan code (the key's position), else by Android key
         * code for keyboards that don't report one.
         */
        fun hidCode(scanCode: Int, keyCode: Int): Int? = SCAN_TO_HID[scanCode] ?: fromKeyCode(keyCode)

        private fun fromKeyCode(keyCode: Int): Int? = when (keyCode) {
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> HidKeys.A + (keyCode - KeyEvent.KEYCODE_A)
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> HidKeys.DIGIT_1 + (keyCode - KeyEvent.KEYCODE_1)
            KeyEvent.KEYCODE_0 -> HidKeys.DIGIT_0
            KeyEvent.KEYCODE_MINUS -> HidKeys.MINUS
            KeyEvent.KEYCODE_EQUALS -> HidKeys.EQUAL
            KeyEvent.KEYCODE_LEFT_BRACKET -> HidKeys.BRACKET_LEFT
            KeyEvent.KEYCODE_RIGHT_BRACKET -> HidKeys.BRACKET_RIGHT
            KeyEvent.KEYCODE_BACKSLASH, KeyEvent.KEYCODE_POUND -> HidKeys.HASH
            KeyEvent.KEYCODE_SEMICOLON -> HidKeys.SEMICOLON
            KeyEvent.KEYCODE_APOSTROPHE -> HidKeys.QUOTE
            KeyEvent.KEYCODE_GRAVE -> HidKeys.BACKQUOTE
            KeyEvent.KEYCODE_COMMA -> HidKeys.COMMA
            KeyEvent.KEYCODE_PERIOD -> HidKeys.PERIOD
            KeyEvent.KEYCODE_SLASH -> HidKeys.SLASH
            KeyEvent.KEYCODE_CTRL_LEFT -> 0xE0
            KeyEvent.KEYCODE_SHIFT_LEFT -> 0xE1
            KeyEvent.KEYCODE_ALT_LEFT -> 0xE2
            KeyEvent.KEYCODE_META_LEFT -> 0xE3
            KeyEvent.KEYCODE_CTRL_RIGHT -> 0xE4
            KeyEvent.KEYCODE_SHIFT_RIGHT -> 0xE5
            KeyEvent.KEYCODE_ALT_RIGHT -> 0xE6
            KeyEvent.KEYCODE_META_RIGHT -> 0xE7
            KeyEvent.KEYCODE_F11 -> 0x44
            KeyEvent.KEYCODE_F12 -> 0x45
            else -> HidKeys.fromAndroid(keyCode)
        }

        /** Linux input key codes (what Android reports as the scan code) to HID usages. */
        private val SCAN_TO_HID: Map<Int, Int> = buildMap {
            put(1, 0x29) // Esc
            for (i in 0..8) put(2 + i, 0x1E + i) // 1..9
            put(11, 0x27) // 0
            put(12, 0x2D); put(13, 0x2E); put(14, 0x2A); put(15, 0x2B) // - = Backspace Tab
            val rows = mapOf(
                16 to "qwertyuiop",
                30 to "asdfghjkl",
                44 to "zxcvbnm",
            )
            for ((start, letters) in rows) {
                letters.forEachIndexed { i, c -> put(start + i, HidKeys.A + (c - 'a')) }
            }
            put(26, 0x2F); put(27, 0x30); put(28, 0x28) // [ ] Enter
            put(29, 0xE0) // left Ctrl
            put(39, 0x33); put(40, 0x34); put(41, 0x35) // ; ' `
            put(42, 0xE1) // left Shift
            put(43, 0x32) // # (UK) / \ (US): the key by Enter
            put(51, 0x36); put(52, 0x37); put(53, 0x38) // , . /
            put(54, 0xE5) // right Shift
            put(55, 0x55) // keypad *
            put(56, 0xE2) // left Alt
            put(57, 0x2C) // Space
            put(58, 0x39) // Caps Lock
            for (i in 0..9) put(59 + i, 0x3A + i) // F1..F10
            put(69, 0x53) // Num Lock
            put(70, 0x47) // Scroll Lock
            put(71, 0x5F); put(72, 0x60); put(73, 0x61); put(74, 0x56) // keypad 7 8 9 -
            put(75, 0x5C); put(76, 0x5D); put(77, 0x5E); put(78, 0x57) // keypad 4 5 6 +
            put(79, 0x59); put(80, 0x5A); put(81, 0x5B) // keypad 1 2 3
            put(82, 0x62); put(83, 0x63) // keypad 0 .
            put(86, 0x64) // \ (UK, left of Z)
            put(87, 0x44); put(88, 0x45) // F11 F12
            put(96, 0x58) // keypad Enter
            put(97, 0xE4) // right Ctrl
            put(98, 0x54) // keypad /
            put(99, 0x46) // Print Screen
            put(100, 0xE6) // right Alt (AltGr)
            put(102, 0x4A); put(103, 0x52); put(104, 0x4B) // Home Up PgUp
            put(105, 0x50); put(106, 0x4F) // Left Right
            put(107, 0x4D); put(108, 0x51); put(109, 0x4E) // End Down PgDn
            put(110, 0x49); put(111, 0x4C) // Insert Delete
            put(117, 0x67) // keypad =
            put(119, 0x48) // Pause
            put(125, 0xE3); put(126, 0xE7) // Windows keys
            put(127, 0x65) // Menu
        }
    }
}
