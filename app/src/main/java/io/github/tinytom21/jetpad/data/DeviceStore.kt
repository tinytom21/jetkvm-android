package io.github.tinytom21.jetpad.data

import android.content.Context
import androidx.core.content.edit
import io.github.tinytom21.jetpad.video.Viewport

/** Remembers the JetKVM address, the last zoom/position and display choices. One device for now. */
class DeviceStore(context: Context) {
    private val prefs = context.getSharedPreferences("device", Context.MODE_PRIVATE)

    var address: String?
        get() = prefs.getString("address", null)
        set(value) = prefs.edit { putString("address", value) }

    var viewport: Viewport
        get() = Viewport(
            prefs.getFloat("zoom", 1f),
            prefs.getFloat("centerX", 0.5f),
            prefs.getFloat("centerY", 0.5f),
        )
        set(value) = prefs.edit {
            putFloat("zoom", value.zoom)
            putFloat("centerX", value.centerX)
            putFloat("centerY", value.centerY)
        }

    var stripVisible: Boolean
        get() = prefs.getBoolean("stripVisible", true)
        set(value) = prefs.edit { putBoolean("stripVisible", value) }

    var doubleTapDrags: Boolean
        get() = prefs.getBoolean("doubleTapDrags", true)
        set(value) = prefs.edit { putBoolean("doubleTapDrags", value) }

    var directTouch: Boolean
        get() = prefs.getBoolean("directTouch", false)
        set(value) = prefs.edit { putBoolean("directTouch", value) }

    var magnifier: Boolean
        get() = prefs.getBoolean("magnifier", true)
        set(value) = prefs.edit { putBoolean("magnifier", value) }

    /** How many times to press Down from the top of the boot menu to reach each system. */
    var bootLinuxDowns: Int
        get() = prefs.getInt("bootLinuxDowns", 0)
        set(value) = prefs.edit { putInt("bootLinuxDowns", value) }

    var bootWindowsDowns: Int
        get() = prefs.getInt("bootWindowsDowns", 2)
        set(value) = prefs.edit { putInt("bootWindowsDowns", value) }

    /** Trackpad speed (1 = finger and cursor move the same distance at medium speed). */
    var cursorSpeed: Float
        get() = prefs.getFloat("cursorSpeed", 0.6f)
        set(value) = prefs.edit { putFloat("cursorSpeed", value) }

    /** How much faster flicks move the cursor (0 = none). */
    var cursorAcceleration: Float
        get() = prefs.getFloat("cursorAcceleration", 0.8f)
        set(value) = prefs.edit { putFloat("cursorAcceleration", value) }

    /** The JetKVM keyboard layout the app sets on connect. */
    var keyboardLayout: String
        get() = prefs.getString("keyboardLayout", null) ?: "en-UK"
        set(value) = prefs.edit { putString("keyboardLayout", value) }

    /** Remote-screen pixels per count from a real (Bluetooth) mouse. */
    var mouseSpeed: Float
        get() = prefs.getFloat("mouseSpeed", 1f)
        set(value) = prefs.edit { putFloat("mouseSpeed", value) }
}
