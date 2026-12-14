package io.github.tinytom21.jetpad.video

/**
 * Where the remote screen is drawn inside the phone's view.
 *
 * [zoom] 1.0 means "fit the whole remote screen, letterboxed". Larger values zoom in.
 * [centerX]/[centerY] are the remote-screen point (0..1) shown at the middle of the view;
 * they are clamped so the view never scrolls past the edge of the remote screen.
 */
data class Viewport(
    val zoom: Float = 1f,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
)

/** A rectangle in view pixels. */
data class DisplayRect(val left: Float, val top: Float, val width: Float, val height: Float)

object ViewportMath {

    /** The scale that fits the whole video inside the view while keeping its aspect ratio. */
    fun fitScale(viewW: Float, viewH: Float, videoW: Float, videoH: Float): Float =
        minOf(viewW / videoW, viewH / videoH)

    /** Where the video is drawn, in view coordinates, for the given viewport. */
    fun displayRect(viewW: Float, viewH: Float, videoW: Float, videoH: Float, viewport: Viewport): DisplayRect {
        if (viewW <= 0f || viewH <= 0f || videoW <= 0f || videoH <= 0f) return DisplayRect(0f, 0f, viewW, viewH)
        val v = clamp(viewW, viewH, videoW, videoH, viewport)
        val scale = fitScale(viewW, viewH, videoW, videoH) * v.zoom
        val w = videoW * scale
        val h = videoH * scale
        // An axis smaller than the view is centred; a larger one follows the viewport centre.
        val left = if (w <= viewW) (viewW - w) / 2f else viewW / 2f - v.centerX * w
        val top = if (h <= viewH) (viewH - h) / 2f else viewH / 2f - v.centerY * h
        return DisplayRect(left, top, w, h)
    }

    /** Keeps zoom within limits and the centre where the view stays inside the video. */
    fun clamp(viewW: Float, viewH: Float, videoW: Float, videoH: Float, viewport: Viewport,
              maxZoom: Float = MAX_ZOOM): Viewport {
        val zoom = viewport.zoom.coerceIn(1f, maxZoom)
        val scale = fitScale(viewW, viewH, videoW, videoH) * zoom
        val halfX = (viewW / (videoW * scale)) / 2f
        val halfY = (viewH / (videoH * scale)) / 2f
        val cx = if (halfX >= 0.5f) 0.5f else viewport.centerX.coerceIn(halfX, 1f - halfX)
        val cy = if (halfY >= 0.5f) 0.5f else viewport.centerY.coerceIn(halfY, 1f - halfY)
        return Viewport(zoom, cx, cy)
    }

    const val MAX_ZOOM = 6f
}
