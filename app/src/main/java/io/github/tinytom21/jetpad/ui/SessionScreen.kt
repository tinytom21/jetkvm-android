package io.github.tinytom21.jetpad.ui

import android.view.Window
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntSize
import io.github.tinytom21.jetpad.input.InputController
import io.github.tinytom21.jetpad.input.TouchPoint
import io.github.tinytom21.jetpad.video.Viewport
import io.github.tinytom21.jetpad.video.ViewportMath
import androidx.compose.material3.TextButton
import io.github.tinytom21.jetpad.AppLog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tinytom21.jetpad.video.VideoTextureView
import kotlinx.coroutines.delay

@Composable
fun SessionScreen(viewModel: SessionViewModel, window: Window, onExit: () -> Unit) {
    val context = LocalContext.current
    val status by viewModel.status.collectAsStateWithLifecycle()
    var hasVideo by remember { mutableStateOf(false) }

    // Full screen: hide status and navigation bars; a swipe from the edge shows them briefly.
    DisposableEffect(Unit) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }

    // Hold the JetKVM session only while the app is on screen, so the browser UI can take
    // over when Jetpad is in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.connect() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.disconnect() }

    val exit = {
        viewModel.disconnect()
        onExit()
    }
    // Edge swipes are Android's Back gesture and are easy to hit while using the trackpad,
    // so Back only disconnects when pressed twice in a row.
    var hint by remember { mutableStateOf<Hint?>(null) }
    var lastBack by remember { mutableStateOf(0L) }
    BackHandler {
        val now = SystemClock.uptimeMillis()
        if (now - lastBack < 2000) {
            exit()
        } else {
            lastBack = now
            hint = Hint("Press Back again to disconnect")
        }
    }

    val input = viewModel.input
    var videoSize by remember { mutableStateOf(IntSize.Zero) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    val videoView = remember {
        VideoTextureView(context).apply {
            keepScreenOn = true
            init(viewModel.eglBase.eglBaseContext)
            onFirstFrame = {
                AppLog.i("SessionScreen", "First video frame")
                hasVideo = true
            }
            onVideoSizeChanged = { w, h ->
                AppLog.i("SessionScreen", "Remote screen is ${w}x$h")
                videoSize = IntSize(w, h)
                input.setVideoSize(w, h)
            }
            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                if (viewSize.width != v.width || viewSize.height != v.height) {
                    viewSize = IntSize(v.width, v.height)
                    input.setViewSize(v.width, v.height)
                }
            }
            setOnTouchListener(TouchForwarder(input))
        }
    }
    val viewport by input.viewport.collectAsStateWithLifecycle()
    val cursor by input.cursor.collectAsStateWithLifecycle()
    LaunchedEffect(viewport) { videoView.setViewport(viewport) }
    DisposableEffect(videoView) {
        viewModel.videoSink = videoView
        onDispose {
            viewModel.videoSink = null
            videoView.release()
        }
    }
    LaunchedEffect(status) {
        if (status !is ConnectionStatus.Connected) {
            hasVideo = false
            videoView.resetFirstFrame()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(factory = { videoView }, modifier = Modifier.fillMaxSize())

        if (hasVideo && status is ConnectionStatus.Connected) {
            CursorOverlay(viewSize, videoSize, viewport, cursor)
        }

        val showStatus = !(status is ConnectionStatus.Connected && hasVideo)
        AnimatedVisibility(
            visible = showStatus,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            StatusCard(
                status,
                onRetry = { viewModel.connect() },
                onChangeDevice = exit,
                onCopyLog = { AppLog.copyToClipboard(context) },
            )
        }

        val live = status is ConnectionStatus.Connected && hasVideo
        LaunchedEffect(live) {
            if (live) hint = Hint("Drag to move · tap to click · 2 fingers zoom · 3 fingers scroll")
        }
        HintBubble(hint)
    }
}

/** Draws the app's own cursor: it moves instantly, ahead of the (slightly delayed) video. */
@Composable
private fun CursorOverlay(viewSize: IntSize, videoSize: IntSize, viewport: Viewport, cursor: Pair<Float, Float>) {
    if (viewSize == IntSize.Zero || videoSize == IntSize.Zero) return
    val arrow = remember { cursorPath() }
    Canvas(modifier = Modifier.fillMaxSize()) {
        val r = ViewportMath.displayRect(
            viewSize.width.toFloat(), viewSize.height.toFloat(),
            videoSize.width.toFloat(), videoSize.height.toFloat(), viewport,
        )
        val (x, y) = ViewportMath.remoteToView(r, cursor.first, cursor.second)
        translate(x, y) {
            scale(density * 1.1f, pivot = Offset.Zero) {
                drawPath(arrow, Color.Black, style = Stroke(width = 2.5f))
                drawPath(arrow, Color.White)
            }
        }
    }
}

/** A classic arrow pointer, tip at (0, 0), about 20 units tall. */
private fun cursorPath() = Path().apply {
    moveTo(0f, 0f)
    lineTo(0f, 18f)
    lineTo(4.5f, 13.8f)
    lineTo(7.6f, 20.5f)
    lineTo(10.4f, 19.3f)
    lineTo(7.4f, 12.8f)
    lineTo(13.2f, 12.8f)
    close()
}

/** Turns Android touch events into [TouchPoint]s for the gesture interpreter. */
private class TouchForwarder(private val input: InputController) : View.OnTouchListener {
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            input.handle(input.interpreter.cancel())
            return true
        }
        // On a finger lifting, the event still lists it; leave it out.
        val lifting = when (event.actionMasked) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> event.actionIndex
            else -> -1
        }
        val points = (0 until event.pointerCount)
            .filter { it != lifting }
            .map { TouchPoint(event.getPointerId(it), event.getX(it), event.getY(it)) }
        input.handle(input.interpreter.onTouch(points, event.eventTime))
        return true
    }
}

@Composable
private fun StatusCard(
    status: ConnectionStatus,
    onRetry: () -> Unit,
    onChangeDevice: () -> Unit,
    onCopyLog: () -> Unit,
) {
    Column(
        modifier = Modifier
            .safeDrawingPadding()
            .background(Color(0xCC1B1F27), RoundedCornerShape(16.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (status) {
            is ConnectionStatus.Idle, is ConnectionStatus.Connecting, ConnectionStatus.Connected -> {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                Text(
                    when (status) {
                        is ConnectionStatus.Connecting ->
                            if (status.attempt > 1) "Reconnecting… (attempt ${status.attempt})" else "Connecting…"
                        ConnectionStatus.Connected -> "Waiting for video…"
                        else -> "Starting…"
                    },
                    color = Color.White,
                )
            }
            is ConnectionStatus.Retrying -> {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                Text(status.reason, color = Color.White)
                Text("Trying again in ${status.seconds}s", color = Color.LightGray)
                OutlinedButton(onClick = onChangeDevice) { Text("Change JetKVM") }
                TextButton(onClick = onCopyLog) { Text("Copy debug log") }
            }
            is ConnectionStatus.Failed -> {
                Text(status.reason, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onRetry) { Text("Try again") }
                    OutlinedButton(onClick = onChangeDevice) { Text("Change JetKVM") }
                }
                TextButton(onClick = onCopyLog) { Text("Copy debug log") }
            }
        }
    }
}

/** A message shown briefly at the bottom of the screen. Each new [Hint] restarts the timer. */
private class Hint(val text: String)

@Composable
private fun HintBubble(hint: Hint?) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(hint) {
        show = hint != null
        if (hint != null) {
            delay(3000)
            show = false
        }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible = show, enter = fadeIn(), exit = fadeOut()) {
            Text(
                hint?.text.orEmpty(),
                color = Color.White,
                modifier = Modifier
                    .padding(bottom = 32.dp)
                    .background(Color(0xAA000000), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}
