package io.github.tinytom21.jetpad.input

import org.json.JSONObject

/**
 * The PC's clipboard as OS Services offers it (the JetKVM's "guestClipboard"):
 * [read] = we can get the PC's clipboard, [write] = we can set it, [primary] = setting it on
 * Linux also sets the primary selection, [os] = "windows", "linux" or "macos".
 */
data class GuestClipboard(val read: Boolean, val write: Boolean, val primary: Boolean, val os: String) {

    /**
     * The shortcut that pastes on the PC (key, modifier bits), as JetKVM's web UI uses: a Linux
     * terminal takes Ctrl+V as a control character, so with the primary selection set,
     * Shift+Insert pastes everywhere.
     */
    val pasteShortcut: Pair<Int, Int>
        get() = when {
            os == "macos" -> letter('v') to HidKeys.MOD_WIN
            primary -> HidKeys.INSERT to HidKeys.MOD_SHIFT
            else -> letter('v') to HidKeys.MOD_CTRL
        }

    /** The shortcut that copies on the PC; Ctrl+C would stop a program in a Linux terminal. */
    val copyShortcut: Pair<Int, Int>
        get() = when (os) {
            "macos" -> letter('c') to HidKeys.MOD_WIN
            "linux" -> HidKeys.INSERT to HidKeys.MOD_CTRL
            else -> letter('c') to HidKeys.MOD_CTRL
        }

    companion object {
        /** The most text (UTF-8 bytes) OS Services moves in one go. */
        const val MAX_BYTES = 65528

        fun fits(text: String): Boolean = text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES

        /** From the "guestClipboard" object of the JetKVM's video state; null when there's none. */
        fun parse(json: JSONObject?): GuestClipboard? {
            json ?: return null
            return GuestClipboard(
                read = json.optBoolean("read"),
                write = json.optBoolean("write"),
                primary = json.optBoolean("primary"),
                os = json.optString("os"),
            )
        }

        /** Why a clipboard request didn't work, from its status. */
        fun statusMessage(status: String): String = when (status) {
            "empty" -> "The PC's clipboard is empty"
            "denied" -> "The PC refused clipboard access"
            "unsupported" -> "The PC's clipboard isn't available"
            else -> "The PC's clipboard didn't work"
        }

        private fun letter(c: Char) = HidKeys.A + (c - 'a')
    }
}

/** Keys that restart the PC from its desktop. */
object RestartCommand {
    /** Windows: Win+R opens Run, then this. */
    const val WINDOWS = "shutdown /r /t 0\n"

    /** Linux Mint: Ctrl+Alt+T opens a terminal, then this. */
    const val LINUX = "systemctl reboot\n"
}
