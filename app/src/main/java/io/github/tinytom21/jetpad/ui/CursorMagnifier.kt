package io.github.tinytom21.jetpad.ui

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.Magnifier
import io.github.tinytom21.jetpad.input.InputController
import kotlin.math.hypot

/**
 * The hold-still magnifier: rest one finger for a moment and a loupe shows the area around
 * the cursor, enlarged, so you can line up on something small. It follows the cursor while
 * your finger stays down and goes away when you lift it.
 */
class CursorMagnifier(private val view: View, private val input: InputController) {
    var enabled = true

    private val handler = Handler(Looper.getMainLooper())
    private val density = view.resources.displayMetrics.density
    private var magnifier: Magnifier? = null
    private var oneFinger = false
    private var anchorX = 0f
    private var anchorY = 0f
    private val showSoon = Runnable { show() }

    /** Call after the touch has been handled (so the cursor is already up to date). */
    fun onTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                oneFinger = true
                restartWait(event)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                oneFinger = false
                hide()
            }
            MotionEvent.ACTION_MOVE -> if (oneFinger) {
                if (magnifier != null) {
                    update()
                } else if (hypot(event.x - anchorX, event.y - anchorY) > STILL_SLOP_DP * density) {
                    restartWait(event)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                oneFinger = false
                hide()
            }
        }
    }

    private fun restartWait(event: MotionEvent) {
        anchorX = event.x
        anchorY = event.y
        handler.removeCallbacks(showSoon)
        if (enabled) handler.postDelayed(showSoon, HOLD_MS)
    }

    private fun show() {
        if (!enabled || !oneFinger || magnifier != null) return
        magnifier = build()
        update()
    }

    private fun build(): Magnifier =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Magnifier.Builder(view)
                .setSize((WIDTH_DP * density).toInt(), (HEIGHT_DP * density).toInt())
                .setInitialZoom(ZOOM)
                .setCornerRadius(16 * density)
                .setElevation(8 * density)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Magnifier(view)
        }

    private fun update() {
        val m = magnifier ?: return
        val (cx, cy) = input.cursorInView() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Above the cursor, or below it near the top of the screen; never under the finger.
            val gap = (HEIGHT_DP / 2 + 40) * density
            val above = cy - gap
            val y = if (above > HEIGHT_DP / 2 * density) above else cy + gap
            m.show(cx, cy, cx.coerceIn(WIDTH_DP / 2 * density, view.width - WIDTH_DP / 2 * density), y)
        } else {
            m.show(cx, cy)
        }
    }

    fun hide() {
        handler.removeCallbacks(showSoon)
        magnifier?.dismiss()
        magnifier = null
    }

    private companion object {
        const val HOLD_MS = 450L
        const val STILL_SLOP_DP = 6f
        const val WIDTH_DP = 200f
        const val HEIGHT_DP = 120f
        const val ZOOM = 2.5f
    }
}
