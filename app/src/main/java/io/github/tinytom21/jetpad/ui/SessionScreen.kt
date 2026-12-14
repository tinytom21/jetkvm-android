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
    BackHandler(onBack = exit)

    val videoView = remember {
        VideoTextureView(context).apply {
            keepScreenOn = true
            init(viewModel.eglBase.eglBaseContext)
            setViewport(viewModel.store.viewport)
            onFirstFrame = {
                AppLog.i("SessionScreen", "First video frame")
                hasVideo = true
            }
            onVideoSizeChanged = { w, h -> AppLog.i("SessionScreen", "Remote screen is ${w}x$h") }
        }
    }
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

        ConnectedHint(visible = status is ConnectionStatus.Connected && hasVideo)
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

/** A short-lived tip shown once video appears; it disappears on its own. */
@Composable
private fun ConnectedHint(visible: Boolean) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        show = visible
        if (visible) {
            delay(3000)
            show = false
        }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible = show, enter = fadeIn(), exit = fadeOut()) {
            Text(
                "Press Back to disconnect",
                color = Color.White,
                modifier = Modifier
                    .padding(bottom = 32.dp)
                    .background(Color(0xAA000000), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}
