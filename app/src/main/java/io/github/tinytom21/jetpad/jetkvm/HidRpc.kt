package io.github.tinytom21.jetpad.jetkvm

/**
 * Messages on the JetKVM's binary "hidrpc" data channel (jetkvm/kvm internal/hidrpc and
 * ui/src/hooks/hidRpc.ts). The first byte is the message type.
 */
object HidRpc {
    const val HANDSHAKE: Byte = 0x01
    const val KEYBOARD_REPORT: Byte = 0x02
    const val KEYPRESS_REPORT: Byte = 0x05
    const val CANCEL_MACRO: Byte = 0x08
    const val KEEPALIVE: Byte = 0x09
    const val TYPE_TEXT: Byte = 0x0A
    const val KEYBOARD_LED: Byte = 0x32
    const val KEYS_DOWN: Byte = 0x33
    const val VERSION: Byte = 0x01

    const val TYPE_TEXT_PASTE = 1
    const val TYPE_TEXT_FIRST = 2
    const val TYPE_TEXT_LAST = 4

    /** Pause between key presses when the device types text, as in JetKVM's web UI. */
    const val TYPE_DELAY_MS = 20

    /** Pause between key presses for pastes: quicker, still slow enough for PCs to keep up. */
    const val PASTE_DELAY_MS = 10

    /** Longest piece of a paste per message, as in JetKVM's web UI. */
    const val TEXT_CHUNK_CHARS = 512

    fun handshake() = byteArrayOf(HANDSHAKE, VERSION)

    fun cancelMacro() = byteArrayOf(CANCEL_MACRO)

    /** Press or release one key (HID code; modifiers are 0xE0..0xE7). */
    /** "Keys still held": without it the JetKVM lets go of a key after 100 ms. */
    fun keepAlive() = byteArrayOf(KEEPALIVE)

    fun keypress(code: Int, down: Boolean) = byteArrayOf(KEYPRESS_REPORT, code.toByte(), if (down) 1 else 0)

    /** The whole keyboard state: modifier bits and held keys (HID codes). */
    fun keyboardReport(modifier: Int, keys: IntArray): ByteArray {
        val msg = ByteArray(2 + keys.size)
        msg[0] = KEYBOARD_REPORT
        msg[1] = modifier.toByte()
        for (i in keys.indices) msg[2 + i] = keys[i].toByte()
        return msg
    }

    /** Text for the device to type with its own keyboard layout: type, flags, run, delay (big-endian), UTF-8. */
    fun typeText(flags: Int, run: Int, text: String, delayMs: Int = TYPE_DELAY_MS): ByteArray {
        val utf8 = text.toByteArray(Charsets.UTF_8)
        val msg = ByteArray(5 + utf8.size)
        msg[0] = TYPE_TEXT
        msg[1] = flags.toByte()
        msg[2] = run.toByte()
        msg[3] = (delayMs shr 8).toByte()
        msg[4] = (delayMs and 0xFF).toByte()
        utf8.copyInto(msg, 5)
        return msg
    }

    /** A paste as messages: pieces of at most [max] characters, first and last marked. */
    fun pasteMessages(run: Int, text: String, max: Int = TEXT_CHUNK_CHARS): List<ByteArray> {
        val pieces = chunkByCodePoints(text, max)
        return pieces.mapIndexed { i, piece ->
            var flags = TYPE_TEXT_PASTE
            if (i == 0) flags = flags or TYPE_TEXT_FIRST
            if (i == pieces.lastIndex) flags = flags or TYPE_TEXT_LAST
            typeText(flags, run, piece, PASTE_DELAY_MS)
        }
    }

    /** Splits [text] into pieces of at most [max] characters, never splitting an emoji. */
    fun chunkByCodePoints(text: String, max: Int): List<String> {
        val out = mutableListOf<String>()
        var start = 0
        var count = 0
        var i = 0
        while (i < text.length) {
            val next = text.offsetByCodePoints(i, 1)
            count++
            if (count == max) {
                out += text.substring(start, next)
                start = next
                count = 0
            }
            i = next
        }
        if (start < text.length) out += text.substring(start)
        return out
    }
}
