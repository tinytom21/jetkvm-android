package io.github.tinytom21.jetpad.input

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The modifier keys on the key strip. */
enum class ModKey(val bit: Int, val label: String) {
    CTRL(HidKeys.MOD_CTRL, "Ctrl"),
    SHIFT(HidKeys.MOD_SHIFT, "Shift"),
    ALT(HidKeys.MOD_ALT, "Alt"),
    WIN(HidKeys.MOD_WIN, "Win"),
}

/** OFF; ONCE = held for the next key or click only; LOCKED = held until tapped again. */
enum class ModState { OFF, ONCE, LOCKED }

/**
 * Sends the keyboard to the JetKVM: through [send], the whole keyboard state each time
 * (modifier bits and held key codes). Main thread only.
 *
 * Modifiers from the key strip are sticky: tap once and it is held for the next key press or
 * mouse click; double-tap to lock it; tap again to let go. A held modifier really is held
 * down on the PC, so Ctrl-click, Shift-click and Ctrl-scroll work, and tapping Win twice
 * opens the Start menu like a real Win key.
 */
class KeyboardOutput(
    private val send: (modifier: Int, keys: IntArray) -> Unit,
    private val now: () -> Long = SystemClock::uptimeMillis,
    /**
     * Has the JetKVM type text itself with its own keyboard layout (newer firmware). Returns
     * false if it can't, and the text is typed key by key with [UkLayout] instead.
     */
    private val deviceTyping: ((String) -> Boolean)? = null,
) {
    private val _modifiers = MutableStateFlow(ModKey.entries.associateWith { ModState.OFF })
    val modifiers: StateFlow<Map<ModKey, ModState>> = _modifiers.asStateFlow()

    private val lastTap = mutableMapOf<ModKey, Long>()

    /** Modifier bits currently held from the key strip. */
    val heldBits: Int
        get() = _modifiers.value.entries.fold(0) { acc, (m, s) -> if (s != ModState.OFF) acc or m.bit else acc }

    /** A tap on a modifier key in the strip. */
    fun toggle(mod: ModKey) {
        val t = now()
        val next = when (_modifiers.value.getValue(mod)) {
            ModState.OFF -> ModState.ONCE
            ModState.ONCE -> if (t - (lastTap[mod] ?: 0L) <= DOUBLE_TAP_MS) ModState.LOCKED else ModState.OFF
            ModState.LOCKED -> ModState.OFF
        }
        lastTap[mod] = t
        _modifiers.value = _modifiers.value + (mod to next)
        report(heldBits)
    }

    /** Presses and releases one key, with any held modifiers plus [extraModifiers]. */
    fun tap(code: Int, extraModifiers: Int = 0) {
        report(heldBits or extraModifiers, code)
        report(heldBits)
        consumeOnce()
    }

    /** Lets go of one-shot modifiers after they've been used (by a key or a mouse click). */
    fun consumeOnce() {
        if (_modifiers.value.values.none { it == ModState.ONCE }) return
        _modifiers.value = _modifiers.value.mapValues { (_, s) -> if (s == ModState.ONCE) ModState.OFF else s }
        report(heldBits)
    }

    /**
     * Types [text] (UK layout). One-shot modifiers apply to the first character only
     * (so Ctrl then "c" is Ctrl+C). Returns the characters that couldn't be typed.
     */
    fun type(text: String): String {
        val clean = UkLayout.normalize(text)
        if (deviceTyping?.invoke(clean) == true) {
            consumeOnce()
            return ""
        }
        val skipped = StringBuilder()
        for (c in clean) {
            val stroke = UkLayout.strokeFor(c)
            if (stroke == null) {
                skipped.append(c)
                continue
            }
            tap(stroke.code, stroke.modifiers)
        }
        return skipped.toString()
    }

    /** Releases every key and modifier (e.g. when disconnecting). */
    fun releaseAll() {
        _modifiers.value = ModKey.entries.associateWith { ModState.OFF }
        report(0)
    }

    /** Re-sends the held modifiers, e.g. after reconnecting. */
    fun resync() = report(heldBits)

    private fun report(modifiers: Int, key: Int? = null) {
        send(modifiers, if (key != null) intArrayOf(key) else IntArray(0))
    }

    companion object {
        const val DOUBLE_TAP_MS = 350L
    }
}
