package io.github.tinytom21.jetpad.ui

import android.content.ClipboardManager
import android.view.Window
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.InputDevice
import android.view.View
import androidx.compose.ui.unit.IntSize
import io.github.tinytom21.jetpad.input.InputController
import io.github.tinytom21.jetpad.input.MouseButton
import io.github.tinytom21.jetpad.input.TouchPoint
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
import androidx.compose.ui.text.style.TextAlign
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

@OptIn(ExperimentalLayoutApi::class)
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
        }
    }
    // Set once the capture view exists (below): a real mouse showed up over the picture.
    var mouseSeen by remember { mutableStateOf({}) }
    val magnifierOn by viewModel.magnifier.collectAsStateWithLifecycle()
    val magnifier = remember { CursorMagnifier(videoView, input) }
    LaunchedEffect(magnifierOn) {
        magnifier.enabled = magnifierOn
        if (!magnifierOn) magnifier.hide()
    }
    val screenDensity = androidx.compose.ui.platform.LocalDensity.current.density
    val holdPill = remember { HoldPill(input, screenDensity) }
    DisposableEffect(videoView) {
        videoView.setOnTouchListener(TouchForwarder(input, magnifier, holdPill) { mouseSeen() })
        onDispose {
            magnifier.hide()
            holdPill.reset()
        }
    }
    val viewport by input.viewport.collectAsStateWithLifecycle()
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

    // Keyboard, key strip and menu.
    val captureView = remember {
        KeyboardCaptureView(context).apply { sink = viewModel.keySink }
    }
    val imeVisible = WindowInsets.isImeVisible
    val stripVisible by viewModel.stripVisible.collectAsStateWithLifecycle()
    val directTouch by viewModel.directTouch.collectAsStateWithLifecycle()
    val modifierStates by viewModel.keyboard.modifiers.collectAsStateWithLifecycle()
    val deviceVersion by viewModel.deviceVersion.collectAsStateWithLifecycle()
    // The menu and the pages under it; back goes up one level, empty = closed.
    var pages by remember { mutableStateOf(emptyList<MenuPage>()) }
    val menuOpen = pages.isNotEmpty()
    val openPage = { page: MenuPage -> pages = pages + page }
    val back = { pages = pages.dropLast(1) }
    val closeMenu = { pages = emptyList() }
    var bootOpen by remember { mutableStateOf(false) }
    var restartAsk by remember { mutableStateOf(false) }
    val videoInfo by viewModel.video.collectAsStateWithLifecycle()
    val sound by viewModel.sound.collectAsStateWithLifecycle()
    val settingsInfo by viewModel.settings.state.collectAsStateWithLifecycle()
    val cursorSpeed by viewModel.cursorSpeed.collectAsStateWithLifecycle()
    val mouseSpeed by viewModel.mouseSpeed.collectAsStateWithLifecycle()
    val doubleTapDrags by viewModel.doubleTapDrags.collectAsStateWithLifecycle()
    val bootDowns by viewModel.bootDowns.collectAsStateWithLifecycle()
    val passwordSaved by viewModel.passwordSaved.collectAsStateWithLifecycle()
    // Saving a just-typed password needs a fingerprint (its key only works after one).
    val saveRequest by viewModel.saveRequest.collectAsStateWithLifecycle()
    LaunchedEffect(saveRequest) {
        if (saveRequest) {
            val cipher = viewModel.saveCipher()
            if (cipher != null) {
                askFingerprint(context, "Remember the JetKVM password", "Your fingerprint will unlock it next time",
                    cipher, onSuccess = viewModel::finishSave, onCancel = viewModel::cancelSave)
            }
        }
    }
    val toggleKeyboard = {
        if (imeVisible) captureView.hideKeyboard() else captureView.showKeyboard()
    }
    val latestToggleKeyboard by rememberUpdatedState(toggleKeyboard)
    val latestImeVisible by rememberUpdatedState(imeVisible)
    DisposableEffect(Unit) {
        viewModel.volumeKeys = { up ->
            when {
                !up -> latestToggleKeyboard()
                pages.isNotEmpty() -> pages = emptyList()
                else -> {
                    // The menu needs the room, and the keyboard would cover it.
                    if (latestImeVisible) captureView.hideKeyboard()
                    pages = listOf(MenuPage.Main)
                }
            }
        }
        onDispose { viewModel.volumeKeys = null }
    }
    // A real mouse drives the PC (captured, so the phone shows no pointer) except while a menu
    // or page is open, when it works the app's buttons instead.
    val askingPassword = status is ConnectionStatus.NeedsPassword || status == ConnectionStatus.LoggingIn
    val mouseToPc = !(menuOpen || restartAsk || askingPassword)
    val latestMouseToPc by rememberUpdatedState(mouseToPc)
    val mouseForwarder = remember { MouseForwarder(input) }
    DisposableEffect(captureView) {
        mouseSeen = { if (latestMouseToPc) captureView.captureMouse() }
        captureView.setOnCapturedPointerListener { _, event -> mouseForwarder.onEvent(event) }
        videoView.setOnGenericMotionListener { _, event ->
            if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                mouseSeen()
                true
            } else {
                false
            }
        }
        onDispose {
            captureView.setOnCapturedPointerListener(null)
            videoView.setOnGenericMotionListener(null)
        }
    }
    LaunchedEffect(mouseToPc) {
        if (!mouseToPc) {
            mouseForwarder.releaseAll()
            captureView.releasePointerCapture()
        }
    }
    // A real keyboard types on the PC, except while Settings (with its text boxes) is open.
    val inSettings = pages.lastOrNull() is MenuPage.Settings || askingPassword
    DisposableEffect(inSettings) {
        viewModel.physicalKeys = if (inSettings) null else viewModel::onPhysicalKey
        onDispose { viewModel.physicalKeys = null }
    }
    BackHandler(enabled = bootOpen && !menuOpen) { bootOpen = false }
    BackHandler(enabled = menuOpen) { back() }
    LaunchedEffect(Unit) {
        viewModel.hints.collect { hint = Hint(it) }
    }

    val live = status is ConnectionStatus.Connected && hasVideo
    // Don't leave the left button held down behind the menu or across a reconnect.
    LaunchedEffect(live, menuOpen) {
        if (!live || menuOpen) holdPill.reset()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // The desktop shrinks to sit above the key strip and the phone keyboard.
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(factory = { videoView }, modifier = Modifier.fillMaxSize())
                if (live) HoldPillView(holdPill, viewSize)

                androidx.compose.animation.AnimatedVisibility(
                    visible = !live,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    if (status is ConnectionStatus.NeedsPassword || status == ConnectionStatus.LoggingIn) {
                        PasswordCard(
                            status = status,
                            biometricAvailable = remember { viewModel.biometricAvailable },
                            onSubmit = viewModel::submitPassword,
                            unlockCipher = viewModel::unlockCipher,
                            onUnlocked = viewModel::unlocked,
                            onTypeInstead = viewModel::typePasswordInstead,
                            onChangeDevice = exit,
                        )
                    } else StatusCard(
                        status,
                        video = videoInfo,
                        onWake = viewModel::wakePc,
                        onRetry = { viewModel.connect() },
                        onChangeDevice = exit,
                        onCopyLog = { AppLog.save(context) },
                    )
                }

                LaunchedEffect(live) {
                    if (live) hint = Hint("Drag to move · tap to click · volume up for the menu")
                }
                HintBubble(hint)
            }
            if (bootOpen) {
                BootPanel(
                    downs = bootDowns,
                    onBoot = viewModel::bootEntry,
                    onKey = { viewModel.keyboard.tap(it) },
                    onChangeDowns = viewModel::setBootDowns,
                    onRestart = { restartAsk = true },
                    onClose = { bootOpen = false },
                )
            } else if (live && (stripVisible || imeVisible)) {
                KeyStrip(
                    modifierStates = modifierStates,
                    keyboardOpen = imeVisible,
                    onModifier = viewModel.keyboard::toggle,
                    onKey = viewModel.keyboard::tap,
                    onToggleKeyboard = toggleKeyboard,
                )
            }
        }
        // Invisible: receives the phone keyboard's typing.
        AndroidView(factory = { captureView }, modifier = Modifier.size(1.dp))

        if (restartAsk) {
            RestartDialog(
                detectedOs = videoInfo.pcOs,
                onRestart = { os ->
                    restartAsk = false
                    viewModel.restartPc(os)
                    // Ready to pick a system when the boot menu appears.
                    bootOpen = true
                },
                onDismiss = { restartAsk = false },
            )
        }
        when (val page = pages.lastOrNull()) {
            is MenuPage.Settings -> SettingsPanel(
                section = page.section,
                info = settingsInfo,
                settings = viewModel.settings,
                cursorSpeed = cursorSpeed,
                onCursorSpeed = viewModel::setCursorSpeed,
                mouseSpeed = mouseSpeed,
                onMouseSpeed = viewModel::setMouseSpeed,
                doubleTapDrags = doubleTapDrags,
                onDoubleTapDrags = viewModel::setDoubleTapDrags,
                passwordSaved = passwordSaved,
                onForgetPassword = viewModel::forgetPassword,
                onOpen = { openPage(MenuPage.Settings(it)) },
                onBack = back,
                onDismiss = closeMenu,
            )
            MenuPage.Video -> VideoPanel(
                info = videoInfo,
                onQuality = viewModel::setQuality,
                onOsVideo = { viewModel.setOsServicesVideo(enabled = it) },
                onOsResolution = { viewModel.setOsServicesVideo(resolution = it) },
                onOsDisplayMode = { viewModel.setOsServicesVideo(displayMode = it) },
                sound = sound,
                onSound = viewModel::setSound,
                onVolume = viewModel::setVolume,
                onBack = back,
                onDismiss = closeMenu,
            )
            else -> {}
        }
        if (pages.lastOrNull() == MenuPage.Main) {
            val close = closeMenu
            SessionMenu(
                title = "JetKVM" + (deviceVersion?.let { " $it" } ?: ""),
                subtitle = when {
                    status !is ConnectionStatus.Connected -> "Not connected"
                    videoInfo.width > 0 -> "Connected · ${videoInfo.width} × ${videoInfo.height}"
                    else -> "Connected"
                },
                content = MenuContent(
                    quick = listOf(
                        MenuItem(
                            if (imeVisible) "Hide keyboard" else "Keyboard",
                            if (imeVisible) Icons.Filled.KeyboardHide else Icons.Filled.Keyboard,
                        ) {
                            close()
                            toggleKeyboard()
                        },
                        if (input.isFit) {
                            MenuItem("Actual size", Icons.Filled.ZoomIn) {
                                input.zoomToActualSize()
                                close()
                            }
                        } else {
                            MenuItem("Zoom to fit", Icons.Filled.FitScreen) {
                                input.resetZoom()
                                close()
                            }
                        },
                        MenuItem("Paste from phone", Icons.Filled.ContentPaste) {
                            close()
                            val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)
                            viewModel.paste(text?.toString().orEmpty())
                        },
                        MenuItem("Copy from PC", Icons.Filled.ContentCopy) {
                            close()
                            viewModel.copyFromPc()
                        },
                    ),
                    pc = listOf(
                        MenuItem("Boot menu", Icons.AutoMirrored.Filled.ListAlt) {
                            bootOpen = true
                            if (imeVisible) captureView.hideKeyboard()
                            close()
                        },
                        MenuItem("Restart PC", Icons.Filled.RestartAlt) {
                            close()
                            restartAsk = true
                        },
                        MenuItem("Ctrl+Alt+Del", Icons.Filled.LockOpen) {
                            viewModel.ctrlAltDel()
                            close()
                        },
                        MenuItem("Release all keys", Icons.Filled.PanTool) {
                            viewModel.keyboard.releaseAll()
                            viewModel.physicalKeyboard.releaseAll()
                            input.releaseAll()
                            close()
                        },
                    ),
                    switches = listOf(
                        MenuItem(
                            "Sound",
                            if (sound.on == true) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            on = sound.on == true,
                        ) { viewModel.setSound(sound.on != true) },
                        MenuItem("Magnifier", Icons.Filled.ZoomIn, on = magnifierOn) { viewModel.setMagnifier(!magnifierOn) },
                        MenuItem("Key strip", Icons.Filled.SpaceBar, on = stripVisible) {
                            viewModel.setStripVisible(!stripVisible)
                        },
                        MenuItem("Direct touch", Icons.Filled.TouchApp, on = directTouch) {
                            viewModel.setDirectTouch(!directTouch)
                        },
                    ),
                    pages = listOf(
                        MenuItem("Video & sound", Icons.Filled.Videocam) {
                            viewModel.refreshVideo()
                            viewModel.refreshSound()
                            openPage(MenuPage.Video)
                        },
                        MenuItem("Settings", Icons.Filled.Settings) {
                            viewModel.settings.refresh()
                            openPage(MenuPage.Settings())
                        },
                    ),
                    onShareLog = {
                        close()
                        AppLog.save(context)
                    },
                    onDisconnect = { exit() },
                ),
                onClose = close,
            )
        }
    }
}

/** Puts clicks and button changes in the debug log, to help track down touch problems. */
private fun logButtons(actions: List<io.github.tinytom21.jetpad.input.GestureAction>) {
    for (a in actions) when (a) {
        is io.github.tinytom21.jetpad.input.GestureAction.Click,
        is io.github.tinytom21.jetpad.input.GestureAction.ButtonDown,
        is io.github.tinytom21.jetpad.input.GestureAction.ButtonUp -> AppLog.d("Touch", a.toString())
        else -> Unit
    }
}

/** Turns Android touch events into [TouchPoint]s for the gesture interpreter. */
private class TouchForwarder(
    private val input: InputController,
    private val magnifier: CursorMagnifier,
    private val holdPill: HoldPill,
    /** A real mouse clicked on the picture (before it was captured). */
    private val onMouse: () -> Unit,
) : View.OnTouchListener {
    // A tap's click that waited to see whether a drag followed.
    private val flushClick = Runnable {
        val actions = input.interpreter.flushPendingClick(SystemClock.uptimeMillis())
        logButtons(actions)
        input.handle(actions)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            onMouse()
            return true
        }
        holdPill.beforeTouch(event)
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            val actions = input.interpreter.cancel()
            logButtons(actions)
            input.handle(actions)
            magnifier.onTouch(event)
            holdPill.afterTouch(event)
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
        val actions = input.interpreter.onTouch(points, event.eventTime)
        logButtons(actions)
        input.handle(actions)
        magnifier.onTouch(event)
        holdPill.afterTouch(event)
        if (input.interpreter.clickPending) v.postDelayed(flushClick, input.interpreter.clickDelayMs + 10)
        return true
    }
}

@Composable
private fun StatusCard(
    status: ConnectionStatus,
    video: VideoInfo,
    onWake: () -> Unit,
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
            is ConnectionStatus.NeedsPassword, ConnectionStatus.LoggingIn -> {}
            is ConnectionStatus.Idle, is ConnectionStatus.Connecting, ConnectionStatus.Connected -> {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                Text(
                    when (status) {
                        is ConnectionStatus.Connecting ->
                            if (status.attempt > 1) "Reconnecting… (attempt ${status.attempt})" else "Connecting…"
                        ConnectionStatus.Connected -> when (video.error) {
                            "no_signal" -> "No picture from the PC. It may be asleep, off, or not sending to this display yet."
                            "no_lock", "out_of_range" -> "The JetKVM can't read the PC's picture (${video.error}). Try a lower resolution on the PC."
                            else -> "Waiting for video…"
                        }
                        else -> "Starting…"
                    },
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                if (status == ConnectionStatus.Connected) {
                    // Give the picture a few seconds before offering help.
                    var slow by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        delay(4000)
                        slow = true
                    }
                    if (slow || video.error != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = onWake) { Text("Wake PC") }
                            OutlinedButton(onClick = onRetry) { Text("Reconnect") }
                        }
                        TextButton(onClick = onCopyLog) { Text("Save debug log") }
                    }
                }
            }
            is ConnectionStatus.Retrying -> {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                Text(status.reason, color = Color.White)
                Text("Trying again in ${status.seconds}s", color = Color.LightGray)
                OutlinedButton(onClick = onChangeDevice) { Text("Change JetKVM") }
                TextButton(onClick = onCopyLog) { Text("Save debug log") }
            }
            is ConnectionStatus.Failed -> {
                Text(status.reason, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onRetry) { Text("Try again") }
                    OutlinedButton(onClick = onChangeDevice) { Text("Change JetKVM") }
                }
                TextButton(onClick = onCopyLog) { Text("Save debug log") }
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

/** A real mouse, captured: moves, buttons and wheel go to the PC. */
private class MouseForwarder(private val input: InputController) {
    private var held = 0

    fun onEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_SCROLL -> input.mouseWheel(
                event.getAxisValue(MotionEvent.AXIS_VSCROLL),
                event.getAxisValue(MotionEvent.AXIS_HSCROLL),
            )
            else -> {
                var dx = event.x
                var dy = event.y
                for (h in 0 until event.historySize) {
                    dx += event.getHistoricalX(h)
                    dy += event.getHistoricalY(h)
                }
                input.mouseMove(dx, dy)
            }
        }
        // Buttons by what's held now (works whichever button events this Android sends).
        setHeld(bits(event.buttonState))
        return true
    }

    /** Lets go of held buttons (capture can end mid-drag). */
    fun releaseAll() = setHeld(0)

    private fun setHeld(now: Int) {
        for (b in MouseButton.entries) {
            val was = held and b.bit != 0
            val isDown = now and b.bit != 0
            if (was != isDown) input.mouseButton(b, isDown)
        }
        held = now
    }

    private fun bits(state: Int): Int {
        var b = 0
        if (state and MotionEvent.BUTTON_PRIMARY != 0) b = b or MouseButton.LEFT.bit
        if (state and MotionEvent.BUTTON_SECONDARY != 0) b = b or MouseButton.RIGHT.bit
        if (state and MotionEvent.BUTTON_TERTIARY != 0) b = b or MouseButton.MIDDLE.bit
        return b
    }
}
