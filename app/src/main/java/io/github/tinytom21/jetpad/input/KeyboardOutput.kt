package io.github.tinytom21.jetpad.input

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The modifier keys on the key strip, with their modifier bit and their own HID key code. */
enum class ModKey(val bit: Int, val code: Int, val label: String) {
    CTRL(HidKeys.MOD_CTRL, 0xE0, "Ctrl"),
    SHIFT(HidKeys.MOD_SHIFT, 0xE1, "Shift"),
    ALT(HidKeys.MOD_ALT, 0xE2, "Alt"),
    WIN(HidKeys.MOD_WIN, 0xE3, "Win"),
}

/** OFF; ONCE = held for the next key or click only; LOCKED = held until tapped again. */
enum class ModState { OFF, ONCE, LOCKED }

/** Where the keyboard goes: single key presses/releases, and (newer firmware) whole text. */
interface KeyTransport {
    /** Press ([down]) or release one key, by HID code; modifiers are keys 0xE0..0xE7. */
    fun key(code: Int, down: Boolean)

    /** True if the JetKVM can type text itself with its own layout (firmware 0.5.12+). */
    val canTypeText: Boolean

    /** Has the JetKVM type [text]. */
    fun typeText(text: String)
}

/**
 * Sends the keyboard to the JetKVM the way JetKVM's own web UI does: one key press or
 * release at a time, each key held for [KEY_HOLD_MS] like a real key press, all in order.
 * Main thread only.
 *
 * Modifiers from the key strip are sticky: tap once and it is held for the next key press or
 * mouse click; double-tap to lock it; tap again to let go. A held modifier really is held
 * down on the PC, so Ctrl-click, Shift-click and Ctrl-scroll work, and tapping Win twice
 * opens the Start menu like a real Win key.
 */
class KeyboardOutput(
    private val transport: KeyTransport,
    private val now: () -> Long = SystemClock::uptimeMillis,
    /** Runs [action] after [delayMs]; tests run it straight away. */
    private val schedule: (delayMs: Long, action: () -> Unit) -> Unit = { delay, action ->
        mainHandler.postDelayed(action, delay)
    },
) {
    private val _modifiers = MutableStateFlow(ModKey.entries.associateWith { ModState.OFF })
    val modifiers: StateFlow<Map<ModKey, ModState>> = _modifiers.asStateFlow()

    private val lastTap = mutableMapOf<ModKey, Long>()

    private sealed interface Step {
        data class Key(val code: Int, val down: Boolean, val waitMs: Long = 0) : Step
        data class Text(val text: String) : Step
    }

    private val queue = ArrayDeque<Step>()
    private var waiting = false

    /** Keys currently held down on the PC (as far as we've sent). */
    private val down = linkedSetOf<Int>()

    /** Modifier bits currently held from the key strip. */
    val heldBits: Int
        get() = _modifiers.value.entries.fold(0) { acc, (m, s) -> if (s != ModState.OFF) acc or m.bit else acc }

    /** A tap on a modifier key in the strip. */
    fun toggle(mod: ModKey) {
        val t = now()
        val before = _modifiers.value.getValue(mod)
        val next = when (before) {
            ModState.OFF -> ModState.ONCE
            ModState.ONCE -> if (t - (lastTap[mod] ?: 0L) <= DOUBLE_TAP_MS) ModState.LOCKED else ModState.OFF
            ModState.LOCKED -> ModState.OFF
        }
        lastTap[mod] = t
        _modifiers.value = _modifiers.value + (mod to next)
        if (before == ModState.OFF) enqueue(Step.Key(mod.code, true))
        if (next == ModState.OFF) enqueue(Step.Key(mod.code, false))
    }

    /** Presses and releases one key, with any held modifiers plus [extraModifiers] (bits). */
    fun tap(code: Int, extraModifiers: Int = 0) {
        val extra = modifierCodes(extraModifiers and heldBits.inv())
        for (m in extra) enqueue(Step.Key(m, true))
        enqueue(Step.Key(code, true, KEY_HOLD_MS))
        enqueue(Step.Key(code, false))
        for (m in extra.asReversed()) enqueue(Step.Key(m, false))
        consumeOnce()
    }

    /** Lets go of one-shot modifiers after they've been used (by a key or a mouse click). */
    fun consumeOnce() {
        val once = _modifiers.value.filterValues { it == ModState.ONCE }.keys
        if (once.isEmpty()) return
        _modifiers.value = _modifiers.value.mapValues { (_, s) -> if (s == ModState.ONCE) ModState.OFF else s }
        for (m in once) enqueue(Step.Key(m.code, false))
    }

    /**
     * Types [text] (UK layout). One-shot modifiers apply to the first character only
     * (so Ctrl then "c" is Ctrl+C). Returns the characters that couldn't be typed.
     */
    fun type(text: String): String {
        val clean = UkLayout.normalize(text)
        if (clean.isEmpty()) return ""
        if (transport.canTypeText) {
            enqueue(Step.Text(clean))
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

    /** Releases every key and modifier at once (e.g. when disconnecting). */
    fun releaseAll() {
        queue.clear()
        _modifiers.value = ModKey.entries.associateWith { ModState.OFF }
        for (code in down.toList().asReversed()) transport.key(code, false)
        down.clear()
    }

    /** Presses the held modifiers again, e.g. after reconnecting (the JetKVM let go of them). */
    fun resync() {
        queue.clear()
        down.clear()
        for ((m, s) in _modifiers.value) if (s != ModState.OFF) enqueue(Step.Key(m.code, true))
    }

    private fun enqueue(step: Step) {
        queue.addLast(step)
        if (!waiting) pump()
    }

    private fun pump() {
        while (true) {
            val step = queue.removeFirstOrNull() ?: return
            when (step) {
                is Step.Text -> transport.typeText(step.text)
                is Step.Key -> {
                    if (step.down) down.add(step.code) else down.remove(step.code)
                    transport.key(step.code, step.down)
                    if (step.waitMs > 0) {
                        waiting = true
                        schedule(step.waitMs) {
                            waiting = false
                            pump()
                        }
                        return
                    }
                }
            }
        }
    }

    companion object {
        const val DOUBLE_TAP_MS = 350L

        /** How long a tapped key is held down, as in JetKVM's web UI. */
        const val KEY_HOLD_MS = 20L

        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

        /** HID key codes (0xE0..0xE7) for modifier bits, in bit order. */
        fun modifierCodes(bits: Int): List<Int> = (0 until 8).filter { bits and (1 shl it) != 0 }.map { 0xE0 + it }
    }
}
