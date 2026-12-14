package io.github.tinytom21.jetpad.ui

import android.app.Application
import io.github.tinytom21.jetpad.AppLog
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.tinytom21.jetpad.data.DeviceStore
import io.github.tinytom21.jetpad.input.InputController
import io.github.tinytom21.jetpad.input.MouseOutput
import io.github.tinytom21.jetpad.jetkvm.KvmConnection
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.PeerConnectionFactory
import org.webrtc.VideoFrame
import org.webrtc.VideoSink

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

    /** Touch → mouse/zoom handling; the view's zoom and position are saved between sessions. */
    val input = InputController(
        mouse = MouseOutput { method, params -> connection?.sendRpc(method, params) },
        initialViewport = store.viewport,
        onViewportSettled = { store.viewport = it },
    )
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
        input.releaseAll() // don't leave a button held down on the PC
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
                }
            }

            override fun onFailed(reason: String, retry: Boolean) {
                viewModelScope.launch { if (connection === c) handleFailure(reason, retry) }
            }

            override fun onRpcMessage(message: JSONObject) {
                AppLog.d(TAG, "rpc: ${message.toString().take(300)}")
            }
        })
        connection = c
        c.start()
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
        fun backoffSeconds(attempt: Int): Int = when {
            attempt <= 1 -> 1
            attempt == 2 -> 2
            attempt == 3 -> 4
            else -> 8
        }
    }
}
