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

    var directTouch: Boolean
        get() = prefs.getBoolean("directTouch", false)
        set(value) = prefs.edit { putBoolean("directTouch", value) }
}
