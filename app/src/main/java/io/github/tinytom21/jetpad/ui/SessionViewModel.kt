package io.github.tinytom21.jetpad.ui

import android.app.Application
import io.github.tinytom21.jetpad.AppLog
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.tinytom21.jetpad.data.DeviceStore
import io.github.tinytom21.jetpad.input.HidKeys
import io.github.tinytom21.jetpad.input.InputController
import io.github.tinytom21.jetpad.input.KeyTransport
import io.github.tinytom21.jetpad.input.KeyboardOutput
import io.github.tinytom21.jetpad.input.UkLayout
import io.github.tinytom21.jetpad.input.MouseOutput
import io.github.tinytom21.jetpad.jetkvm.KvmConnection
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.PeerConnectionFactory
import org.webrtc.VideoFrame
import org.webrtc.VideoSink

/** What the Video page shows; null fields aren't known (yet). */
data class VideoInfo(
    val width: Int = 0,
    val height: Int = 0,
    val fps: Double = 0.0,
    /** "physical" (HDMI capture) or "guest" (OS Services), as the JetKVM names them. */
    val source: String? = null,
    val quality: Double? = null,
    val osServicesConnected: Boolean = false,
    val osServicesOs: String? = null,
    val osVideoEnabled: Boolean? = null,
    val osResolution: String? = null,
    val osVideoError: String? = null,
    /** The JetKVM has a picture to send. */
    val ready: Boolean? = null,
    /** Why not: "no_signal", "no_lock" or "out_of_range". */
    val error: String? = null,
)

/** Position of each system in the boot menu, as presses of Down from the top. */
data class BootDowns(val linux: Int, val windows: Int)

sealed interface ConnectionStatus {
    data object Idle : ConnectionStatus
    data class Connecting(val attempt: Int) : ConnectionStatus
    data object Connected : ConnectionStatus
    data class Retrying(val reason: String, val seconds: Int) : ConnectionStatus
    data class Failed(val reason: String) : ConnectionStatus
}

class SessionViewModel(app: Application) : AndroidViewModel(app) {

    val store = DeviceStore(app)
    val eglBase: EglBase = EglBase.create()

    private val factory: PeerConnectionFactory by lazy {
        // WebRTC itself is initialised in JetpadApp.
        PeerConnectionFactory.builder()
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .createPeerConnectionFactory()
    }
    private val httpClient = KvmConnection.httpClient()

    private val _status = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Idle)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _deviceVersion = MutableStateFlow<String?>(null)
    val deviceVersion: StateFlow<String?> = _deviceVersion.asStateFlow()

    /** The video view registers itself here; frames go wherever it currently is. */
    @Volatile var videoSink: VideoSink? = null
    private val sinkProxy = VideoSink { frame: VideoFrame -> videoSink?.onFrame(frame) }

    private var connection: KvmConnection? = null

    /** Keyboard: phone keyboard typing, the key strip and its sticky modifiers. */
    val keyboard = KeyboardOutput(object : KeyTransport {
        override fun key(code: Int, down: Boolean) {
            connection?.sendKeypress(code, down)
        }

        override val canTypeText: Boolean
            get() = connection?.canTypeText == true

        override fun typeText(text: String) {
            connection?.typeText(text, paste = false)
        }
    })

    /** Touch → mouse/zoom handling; the view's zoom and position are saved between sessions. */
    val input = InputController(
        mouse = MouseOutput { method, params -> connection?.sendRpc(method, params) },
        initialViewport = store.viewport,
        onViewportSettled = { store.viewport = it },
        onPointerUsed = { keyboard.consumeOnce() },
    ).apply { directTouch = store.directTouch }

    /** Short messages for the user ("Can't type …"). */
    private val _hints = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val hints: SharedFlow<String> = _hints.asSharedFlow()

    private val _stripVisible = MutableStateFlow(store.stripVisible)
    val stripVisible: StateFlow<Boolean> = _stripVisible.asStateFlow()

    private val _directTouch = MutableStateFlow(store.directTouch)
    val directTouch: StateFlow<Boolean> = _directTouch.asStateFlow()

    /** Set by the session screen: what the volume keys do while it is showing. */
    var volumeKeys: ((up: Boolean) -> Unit)? = null

    private var pasteJob: Job? = null

    /** Where the phone keyboard's typing goes. */
    val keySink = object : KeyboardCaptureView.Sink {
        override fun text(text: String) {
            val skipped = keyboard.type(text)
            if (skipped.isNotEmpty()) cantType(skipped)
        }

        override fun key(hidCode: Int, modifiers: Int) = keyboard.tap(hidCode, modifiers)
    }

    fun setStripVisible(visible: Boolean) {
        _stripVisible.value = visible
        store.stripVisible = visible
    }

    fun setDirectTouch(on: Boolean) {
        _directTouch.value = on
        store.directTouch = on
        input.directTouch = on
    }

    private val _magnifier = MutableStateFlow(store.magnifier)
    val magnifier: StateFlow<Boolean> = _magnifier.asStateFlow()

    fun setMagnifier(on: Boolean) {
        _magnifier.value = on
        store.magnifier = on
    }

    private val _bootDowns = MutableStateFlow(BootDowns(store.bootLinuxDowns, store.bootWindowsDowns))
    val bootDowns: StateFlow<BootDowns> = _bootDowns.asStateFlow()

    fun setBootDowns(downs: BootDowns) {
        _bootDowns.value = downs
        store.bootLinuxDowns = downs.linux
        store.bootWindowsDowns = downs.windows
    }

    /**
     * Picks an entry in the boot menu (GRUB): Home jumps to the top (and stops the countdown),
     * then Down [downs] times, then Enter.
     */
    fun bootEntry(downs: Int) {
        keyboard.tap(HidKeys.HOME)
        repeat(downs) { keyboard.tap(HidKeys.DOWN) }
        keyboard.tap(HidKeys.ENTER)
    }

    private val _video = MutableStateFlow(VideoInfo())
    val video: StateFlow<VideoInfo> = _video.asStateFlow()

    private fun updateVideo(change: (VideoInfo) -> VideoInfo) {
        viewModelScope.launch { _video.value = change(_video.value) }
    }

    /** Asks the JetKVM for the picture size, quality and OS Services video settings. */
    fun refreshVideo() {
        val c = connection ?: return
        c.callRpc("getVideoState") { answer -> answer.optJSONObject("result")?.let(::applyVideoState) }
        c.callRpc("getStreamQualityFactor") { answer ->
            if (answer.has("result")) updateVideo { it.copy(quality = answer.optDouble("result")) }
        }
        c.callRpc("getOsServicesSettings") { answer ->
            val r = answer.optJSONObject("result") ?: return@callRpc
            updateVideo {
                it.copy(osVideoEnabled = r.optBoolean("video_enabled"), osResolution = r.optString("resolution"))
            }
        }
    }

    private fun applyVideoState(state: JSONObject) {
        AppLog.i(TAG, "Video state: ${state.toString().take(400)}")
        val os = state.optJSONObject("osServices")
        updateVideo {
            it.copy(
                ready = state.optBoolean("ready"),
                error = state.optString("error").ifEmpty { null },
                width = state.optInt("width"),
                height = state.optInt("height"),
                fps = state.optDouble("fps", 0.0),
                source = state.optString("source").ifEmpty { null },
                osServicesConnected = os?.optBoolean("connected") == true,
                osServicesOs = os?.optString("os")?.ifEmpty { null },
                osVideoError = os?.optString("videoError")?.ifEmpty { null },
            )
        }
    }

    /** Stream quality: 1 high, 0.5 medium, 0.1 low (as in JetKVM's web UI). */
    fun setQuality(factor: Double) {
        connection?.callRpc("setStreamQualityFactor", JSONObject().put("factor", factor)) { answer ->
            if (answer.has("error")) hint("Couldn't change the quality") else updateVideo { it.copy(quality = factor) }
        }
    }

    /** OS Services video settings (only the fields given are changed). */
    fun setOsServicesVideo(enabled: Boolean? = null, resolution: String? = null) {
        val settings = JSONObject()
        if (enabled != null) settings.put("video_enabled", enabled)
        if (resolution != null) settings.put("resolution", resolution)
        connection?.callRpc("setOsServicesSettings", JSONObject().put("settings", settings)) { answer ->
            val r = answer.optJSONObject("result")
            if (r == null) {
                hint("Couldn't change OS Services video")
                AppLog.w(TAG, "setOsServicesSettings: ${answer.opt("error")}")
            } else {
                updateVideo {
                    it.copy(osVideoEnabled = r.optBoolean("video_enabled"), osResolution = r.optString("resolution"))
                }
            }
        }
    }

    /** Tries to wake a sleeping PC: a USB wake-up signal, then a tap of Shift. */
    fun wakePc() {
        connection?.callRpc("wakeHost") { answer ->
            if (answer.has("error")) AppLog.w(TAG, "wakeHost: ${answer.opt("error")}")
        }
        keyboard.tap(0xE1)
        hint("Woke the PC (if it was asleep)")
    }

    fun ctrlAltDel() = keyboard.tap(HidKeys.DELETE, HidKeys.MOD_CTRL or HidKeys.MOD_ALT)

    /** Types [text] out on the PC at a steady pace (UK layout). */
    fun paste(text: String) {
        pasteJob?.cancel()
        val clean = UkLayout.normalize(text).take(MAX_PASTE)
        if (clean.isEmpty()) {
            hint("Nothing to paste: the phone's clipboard has no text")
            return
        }
        if (clean.length > 40) hint("Typing ${clean.length} characters…")
        // Newer firmware types it itself, at its own pace.
        if (connection?.typeText(clean, paste = true) == true) return
        pasteJob = viewModelScope.launch {
            val skipped = StringBuilder()
            for (c in clean) {
                if (connection == null) return@launch
                skipped.append(keyboard.type(c.toString()))
                delay(PASTE_CHAR_MS)
            }
            if (skipped.isNotEmpty()) cantType(skipped.toString())
        }
    }

    private fun cantType(chars: String) {
        // Whole characters (emoji are two chars), each once.
        val shown = chars.codePoints().distinct().limit(5).toArray().joinToString("") { String(Character.toChars(it)) }
        hint("Can't type “$shown” with a UK keyboard")
    }

    fun hint(text: String) {
        _hints.tryEmit(text)
    }
    private var retryJob: Job? = null
    private var attempt = 0
    private var wanted = false

    /** Start (or restart) connecting to the saved device, retrying until [disconnect]. */
    fun connect() {
        AppLog.i(TAG, "Connect requested")
        wanted = true
        attempt = 0
        retryJob?.cancel()
        open()
    }

    fun disconnect() {
        if (wanted) AppLog.i(TAG, "Disconnect requested")
        wanted = false
        retryJob?.cancel()
        pasteJob?.cancel()
        connection?.cancelTyping()
        // Don't leave a button or key held down on the PC.
        input.releaseAll()
        keyboard.releaseAll()
        connection?.close()
        connection = null
        _status.value = ConnectionStatus.Idle
    }

    private fun open() {
        val address = store.address ?: return
        connection?.close()
        attempt++
        _status.value = ConnectionStatus.Connecting(attempt)
        lateinit var c: KvmConnection
        // Callbacks arrive on the connection's thread; hop to the main thread and ignore
        // anything from a connection that has since been replaced.
        c = KvmConnection(address, factory, httpClient, sinkProxy, object : KvmConnection.Listener {
            override fun onDeviceVersion(version: String?) {
                _deviceVersion.value = version
            }

            override fun onConnected() {
                viewModelScope.launch {
                    if (connection !== c) return@launch
                    attempt = 0
                    _status.value = ConnectionStatus.Connected
                    keyboard.resync()
                    useUkLayout(c)
                    refreshVideo()
                }
            }

            override fun onFailed(reason: String, retry: Boolean) {
                viewModelScope.launch { if (connection === c) handleFailure(reason, retry) }
            }

            override fun onRpcMessage(message: JSONObject) {
                AppLog.d(TAG, "rpc: ${message.toString().take(300)}")
                if (message.optString("method") == "videoInputState") {
                    message.optJSONObject("params")?.let(::applyVideoState)
                }
            }
        })
        connection = c
        c.start()
    }

    /**
     * The JetKVM types text with its own keyboard layout setting; make sure it's UK, to match
     * the PCs.
     */
    private fun useUkLayout(c: KvmConnection) {
        c.callRpc("getKeyboardLayout") { answer ->
            val current = answer.optString("result")
            AppLog.i(TAG, "JetKVM keyboard layout: ${if (answer.has("error")) answer.opt("error") else current}")
            if (answer.has("error") || current == UK_LAYOUT) return@callRpc
            AppLog.i(TAG, "JetKVM keyboard layout is '$current'; switching to $UK_LAYOUT")
            c.callRpc("setKeyboardLayout", JSONObject().put("layout", UK_LAYOUT)) { set ->
                if (set.has("error")) AppLog.w(TAG, "Couldn't set keyboard layout: ${set.opt("error")}")
                else AppLog.i(TAG, "JetKVM keyboard layout set to $UK_LAYOUT")
            }
        }
    }

    private fun handleFailure(reason: String, retry: Boolean) {
        AppLog.w(TAG, "Connection failed: $reason (retry=$retry)")
        connection = null
        if (!wanted) return
        if (!retry) {
            wanted = false
            _status.value = ConnectionStatus.Failed(reason)
            return
        }
        val seconds = backoffSeconds(attempt)
        _status.value = ConnectionStatus.Retrying(reason, seconds)
        retryJob?.cancel()
        retryJob = viewModelScope.launch {
            delay(seconds * 1000L)
            if (wanted) open()
        }
    }

    override fun onCleared() {
        disconnect()
        eglBase.release()
    }

    companion object {
        private const val TAG = "SessionViewModel"
        private const val MAX_PASTE = 20_000
        private const val UK_LAYOUT = "en-UK"
        private const val PASTE_CHAR_MS = 15L
        fun backoffSeconds(attempt: Int): Int = when {
            attempt <= 1 -> 1
            attempt == 2 -> 2
            attempt == 3 -> 4
            else -> 8
        }
    }
}
