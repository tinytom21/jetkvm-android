package io.github.tinytom21.jetpad.video

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.view.TextureView
import org.webrtc.EglBase
import org.webrtc.EglRenderer
import org.webrtc.GlRectDrawer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import java.util.concurrent.CountDownLatch

/**
 * Shows the WebRTC video in a TextureView.
 *
 * The texture's buffer is kept at the video's native resolution and the view's transform
 * matrix places it (letterboxed, and later zoomed/panned). That way zooming in shows real
 * remote pixels instead of an upscaled phone-sized copy, and pan/zoom costs no re-render.
 *
 * TextureView sets the buffer back to the view's own size whenever the view is created or
 * resized (the keyboard opening is enough), so [keepNativeBufferSize] puts it back each time.
 */
class VideoTextureView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener, VideoSink {

    private val renderer = EglRenderer("jetpad-video")
    private var videoWidth = 0
    private var videoHeight = 0
    private var viewport = Viewport()

    /** Called on the main thread when the remote screen resolution changes. */
    var onVideoSizeChanged: ((width: Int, height: Int) -> Unit)? = null

    /** Called on the main thread when the first frame of a stream is shown. */
    var onFirstFrame: (() -> Unit)? = null

    fun init(eglContext: EglBase.Context) {
        renderer.init(eglContext, EglBase.CONFIG_PLAIN, GlRectDrawer())
        surfaceTextureListener = this
        if (isAvailable) surfaceTexture?.let { attach(it) }
    }

    fun release() {
        renderer.release()
    }

    fun setViewport(v: Viewport) {
        viewport = v
        updateTransform()
    }

    /** Clears the "first frame" state, e.g. after a reconnect. */
    fun resetFirstFrame() {
        firstFrameSeen = false
    }

    @Volatile private var firstFrameSeen = false

    override fun onFrame(frame: VideoFrame) {
        val w = frame.rotatedWidth
        val h = frame.rotatedHeight
        if (w != videoWidth || h != videoHeight || !firstFrameSeen) {
            val first = !firstFrameSeen
            firstFrameSeen = true
            post {
                if (w != videoWidth || h != videoHeight) {
                    videoWidth = w
                    videoHeight = h
                    keepNativeBufferSize()
                    updateTransform()
                    onVideoSizeChanged?.invoke(w, h)
                }
                if (first) onFirstFrame?.invoke()
            }
        }
        renderer.onFrame(frame)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh) // resets the buffer to the view's size
        keepNativeBufferSize()
        updateTransform()
    }

    /** Sets the texture's buffer to the video's own size (the view's transform does the scaling). */
    private fun keepNativeBufferSize() {
        if (videoWidth > 0 && videoHeight > 0) surfaceTexture?.setDefaultBufferSize(videoWidth, videoHeight)
    }

    private fun updateTransform() {
        val vw = width.toFloat()
        val vh = height.toFloat()
        if (vw <= 0f || vh <= 0f || videoWidth <= 0 || videoHeight <= 0) return
        val r = ViewportMath.displayRect(vw, vh, videoWidth.toFloat(), videoHeight.toFloat(), viewport)
        // By default the buffer is stretched over the whole view; map that onto the display rect.
        val m = Matrix()
        m.setScale(r.width / vw, r.height / vh)
        m.postTranslate(r.left, r.top)
        setTransform(m)
        invalidate()
    }

    private fun attach(texture: SurfaceTexture) {
        keepNativeBufferSize()
        renderer.createEglSurface(texture)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = attach(surface)

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        keepNativeBufferSize()
        updateTransform()
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val latch = CountDownLatch(1)
        renderer.releaseEglSurface(latch::countDown)
        latch.await()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}
