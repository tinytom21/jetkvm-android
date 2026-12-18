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

    /** Remote-screen point (0..1) to view pixels. */
    fun remoteToView(r: DisplayRect, nx: Float, ny: Float): Pair<Float, Float> =
        Pair(r.left + nx * r.width, r.top + ny * r.height)

    /** View pixels to remote-screen point (0..1, not clamped). */
    fun viewToRemote(r: DisplayRect, x: Float, y: Float): Pair<Float, Float> =
        Pair((x - r.left) / r.width, (y - r.top) / r.height)

    /**
     * Zooms by [factor] keeping the remote point under the view point ([focusX], [focusY])
     * where it is (like pinch-zoom on a photo), then moves the view by ([panX], [panY]) pixels.
     */
    fun zoomAndPan(
        viewW: Float, viewH: Float, videoW: Float, videoH: Float, viewport: Viewport,
        factor: Float, focusX: Float, focusY: Float, panX: Float = 0f, panY: Float = 0f,
    ): Viewport {
        val before = displayRect(viewW, viewH, videoW, videoH, viewport)
        val (fx, fy) = viewToRemote(before, focusX, focusY)
        val zoom = (viewport.zoom * factor).coerceIn(1f, MAX_ZOOM)
        val scale = fitScale(viewW, viewH, videoW, videoH) * zoom
        val w = videoW * scale
        val h = videoH * scale
        // Choose the centre so (fx, fy) lands at (focus + pan).
        val targetX = focusX + panX
        val targetY = focusY + panY
        val cx = fx - (targetX - viewW / 2f) / w
        val cy = fy - (targetY - viewH / 2f) / h
        return clamp(viewW, viewH, videoW, videoH, Viewport(zoom, cx, cy))
    }

    /**
     * Moves the view the least amount needed to keep the remote point ([nx], [ny]) at least
     * [margin] pixels inside the view. Used to follow the cursor when zoomed in.
     */
    fun follow(
        viewW: Float, viewH: Float, videoW: Float, videoH: Float, viewport: Viewport,
        nx: Float, ny: Float, margin: Float,
    ): Viewport {
        val r = displayRect(viewW, viewH, videoW, videoH, viewport)
        val (x, y) = remoteToView(r, nx, ny)
        val m = minOf(margin, viewW / 3f, viewH / 3f)
        var dx = 0f
        var dy = 0f
        if (x < m) dx = m - x else if (x > viewW - m) dx = (viewW - m) - x
        if (y < m) dy = m - y else if (y > viewH - m) dy = (viewH - m) - y
        if (dx == 0f && dy == 0f) return viewport
        // Moving the picture by (dx, dy) pixels shifts the centre the other way.
        val v = Viewport(viewport.zoom, viewport.centerX - dx / r.width, viewport.centerY - dy / r.height)
        return clamp(viewW, viewH, videoW, videoH, v)
    }

    /** The viewport where one video pixel is one view pixel, centred on ([nx], [ny]). */
    fun actualSize(viewW: Float, viewH: Float, videoW: Float, videoH: Float, nx: Float, ny: Float): Viewport {
        val fit = fitScale(viewW, viewH, videoW, videoH)
        val zoom = if (fit > 0f) (1f / fit).coerceAtLeast(1f) else 1f
        return clamp(viewW, viewH, videoW, videoH, Viewport(zoom, nx, ny))
    }

    const val MAX_ZOOM = 6f
}
