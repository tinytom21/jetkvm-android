package io.github.tinytom21.jetpad.input

import io.github.tinytom21.jetpad.input.HidKeys.MOD_ALTGR
import io.github.tinytom21.jetpad.input.HidKeys.MOD_SHIFT

/** One key press: a HID key code and the modifier bits held with it. */
data class Stroke(val code: Int, val modifiers: Int = 0)

/**
 * Which key to press for each character on a UK keyboard. The PC must also be set to a UK
 * layout. Only characters that are in the same place on Windows ("United Kingdom") and Linux
 * (xkb "gb") are included: the plain and Shift layers, plus € (AltGr+4).
 *
 * Based on the JetKVM firmware's en-UK layout tables (GPL-2.0).
 */
object UkLayout {
    // Key code → (plain, shifted) character.
    private val keyChars: List<Triple<Int, Char, Char>> = buildList {
        for (i in 0 until 26) add(Triple(HidKeys.A + i, 'a' + i, 'A' + i))
        val digits = "1234567890"
        val shifted = "!\"£$%^&*()"
        for (i in 0 until 10) add(Triple(HidKeys.DIGIT_1 + i, digits[i], shifted[i]))
        add(Triple(HidKeys.BACKQUOTE, '`', '¬'))
        add(Triple(HidKeys.MINUS, '-', '_'))
        add(Triple(HidKeys.EQUAL, '=', '+'))
        add(Triple(HidKeys.BRACKET_LEFT, '[', '{'))
        add(Triple(HidKeys.BRACKET_RIGHT, ']', '}'))
        add(Triple(HidKeys.HASH, '#', '~'))
        add(Triple(HidKeys.SEMICOLON, ';', ':'))
        add(Triple(HidKeys.QUOTE, '\'', '@'))
        add(Triple(HidKeys.INTL_BACKSLASH, '\\', '|'))
        add(Triple(HidKeys.COMMA, ',', '<'))
        add(Triple(HidKeys.PERIOD, '.', '>'))
        add(Triple(HidKeys.SLASH, '/', '?'))
    }

    private val table: Map<Char, Stroke> = buildMap {
        for ((code, plain, shifted) in keyChars) {
            put(plain, Stroke(code))
            put(shifted, Stroke(code, MOD_SHIFT))
        }
        put(' ', Stroke(HidKeys.SPACE))
        put('\n', Stroke(HidKeys.ENTER))
        put('\t', Stroke(HidKeys.TAB))
        put('€', Stroke(HidKeys.DIGIT_1 + 3, MOD_ALTGR))
    }

    /** The key for [c], or null if a UK keyboard can't type it. */
    fun strokeFor(c: Char): Stroke? = table[c]

    /**
     * Swaps characters phone keyboards like to insert (curly quotes, dashes, ellipsis,
     * non-breaking spaces) for ones a keyboard can type, and Windows line endings for '\n'.
     */
    fun normalize(text: String): String {
        if (text.all { it.code < 0x80 && it != '\r' }) return text
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when (c) {
                '\r' -> if (i + 1 >= text.length || text[i + 1] != '\n') sb.append('\n')
                '‘', '’', '‚', '‛', '′' -> sb.append('\'')
                '“', '”', '„', '‟', '″' -> sb.append('"')
                '–', '—', '−' -> sb.append('-')
                '…' -> sb.append("...")
                ' ', ' ', ' ' -> sb.append(' ')
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }
}
