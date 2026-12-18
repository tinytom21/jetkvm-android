package io.github.tinytom21.jetpad.jetkvm

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import io.github.tinytom21.jetpad.AppLog
import io.github.tinytom21.jetpad.jetkvm.SignalingProtocol.Incoming
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.webrtc.AudioTrack
import org.webrtc.CandidatePairChangeEvent
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoSink
import org.webrtc.VideoTrack
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/**
 * One connection attempt to a JetKVM: signaling WebSocket + WebRTC peer connection.
 *
 * All work happens on a private handler thread. Results are reported through [Listener]
 * (called on that thread). A connection is single-use: after [close] or a failure the
 * owner creates a new one to reconnect.
 */
class KvmConnection(
    private val address: String,
    private val factory: PeerConnectionFactory,
    private val httpClient: OkHttpClient,
    private val videoSink: VideoSink,
    private val listener: Listener,
    /** The login cookie ("authToken=…") when the JetKVM has a password; null otherwise. */
    private val authCookie: String? = null,
    /** Extra words for each link-health log line (the phone's Wi-Fi signal). */
    private val healthExtra: () -> String? = { null },
) {
    interface Listener {
        fun onDeviceVersion(version: String?)
        fun onConnected()
        fun onFailed(reason: String, retry: Boolean)
        fun onRpcMessage(message: JSONObject)

        /** The JetKVM wants a (fresh) login: it has a password, or the login expired. */
        fun onAuthRequired()
    }

    private val thread = HandlerThread("jetpad-kvm").apply { start() }
    private val handler = Handler(thread.looper)

    private var webSocket: WebSocket? = null
    private var peer: PeerConnection? = null
    @Volatile private var rpcChannel: DataChannel? = null
    @Volatile private var hidChannel: DataChannel? = null
    /** True once the JetKVM has answered our handshake on the "hidrpc" channel. */
    @Volatile private var hidReady = false
    /** Method of each RPC request still waiting for its answer, to name failures in the log. */
    private val pendingMethods = java.util.concurrent.ConcurrentHashMap<Int, String>()
    private val rpcCallbacks = java.util.concurrent.ConcurrentHashMap<Int, (JSONObject) -> Unit>()
    private var offerSent = false
    private var remoteDescriptionSet = false
    private val pendingRemoteCandidates = mutableListOf<IceCandidate>()
    private var finished = false
    private var authRequired = false
    private var connected = false

    // Heartbeat: once connected, a cheap RPC every second. If nothing at all comes back on the
    // rpc channel for STALL_MS, the link has frozen (seen on the JetKVM's Wi-Fi), so start over
    // rather than wait for WebRTC to notice, which takes 10 s or more.
    @Volatile private var lastHeardMs = 0L
    private var lastBeatMs = 0L
    private val heartbeatSent = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    // For the link-health log line: since the last line, the slowest heartbeat answer and how
    // many networkState events the JetKVM sent.
    private var slowestBeatMs = 0L
    private var networkStateEvents = 0
    private var lastNetworkState: String? = null
    private var connectedAtMs = 0L
    private var lastPath: String? = null
    private var lastVideo: String? = null
    private var totals = LinkStats.Totals()
    /**
     * The JetKVM dropped signaling while connected. When the whole link goes with it (the rpc
     * channel goes quiet too), reconnect straight away rather than wait for the heartbeat.
     */
    private fun checkAfterSignalingLost() {
        handler.postDelayed({
            if (finished) return@postDelayed
            val silent = SystemClock.elapsedRealtime() - lastHeardMs
            if (silent > SIGNALING_LOST_QUIET_MS) {
                AppLog.w(TAG, "Signaling dropped and nothing from the JetKVM for $silent ms; reconnecting")
                finish("The JetKVM dropped the connection", retry = true)
            }
        }, SIGNALING_LOST_QUIET_MS)
    }

    /** ", 90.1 s after connecting" once connected, else "". */
    private fun connectedFor(): String =
        if (connectedAtMs == 0L) "" else
            ", %.1f s after connecting".format((SystemClock.elapsedRealtime() - connectedAtMs) / 1000.0)

    /** Every STATS_MS once connected: the network path when it changes, and the link's health. */
    private val linkStats = object : Runnable {
        override fun run() {
            if (finished) return
            val pc = peer ?: return
            pc.getStats { report ->
                handler.post {
                    if (finished) return@post
                    val path = LinkStats.path(report)
                    if (path != null && path != lastPath) {
                        lastPath = path
                        AppLog.i(TAG, "Link path: $path")
                    }
                    val video = LinkStats.video(report)
                    if (video != null && video != lastVideo) {
                        lastVideo = video
                        AppLog.i(TAG, "Video: $video")
                    }
                    val (line, next) = LinkStats.health(report, totals)
                    totals = next
                    val extra = healthExtra()?.let { ", $it" } ?: ""
                    AppLog.i(TAG, "Link: $line, slowest heartbeat ${slowestBeatMs} ms, " +
                        "networkState x$networkStateEvents$extra${connectedFor()}")
                    slowestBeatMs = 0
                    networkStateEvents = 0
                }
            }
            handler.postDelayed(this, STATS_MS)
        }
    }

    private fun logVideoSettings() {
        callRpc("getVideoCodecPreference") { answer ->
            AppLog.i(TAG, "JetKVM video codec setting: ${answer.opt("result") ?: answer.opt("error")}")
        }
        callRpc("getStreamQualityFactor") { answer ->
            AppLog.i(TAG, "JetKVM quality setting: ${answer.opt("result") ?: answer.opt("error")}")
        }
    }

    private fun logTailscaleStatus() {
        callRpc("getTailscaleStatus") { answer ->
            val r = answer.optJSONObject("result")
            if (r == null) {
                AppLog.i(TAG, "JetKVM Tailscale: ${answer.opt("error") ?: "no answer"}")
                return@callRpc
            }
            AppLog.i(TAG, "JetKVM Tailscale: enabled=${r.optBoolean("enabled")} running=${r.optBoolean("running")} " +
                "builtin=${r.optBoolean("builtin")} state=${r.optString("backendState")} " +
                "health=${r.optJSONArray("health") ?: "[]"}" +
                (r.optString("error").takeIf { it.isNotEmpty() }?.let { " error=$it" } ?: ""))
        }
    }

    /** A text "ping" on signaling every 25 s, as JetKVM's web UI sends; the JetKVM answers "pong". */
    private val signalingPing = object : Runnable {
        override fun run() {
            if (finished) return
            webSocket?.send("ping")
            handler.postDelayed(this, SIGNALING_PING_MS)
        }
    }

    private val heartbeat = object : Runnable {
        override fun run() {
            if (finished) return
            val now = SystemClock.elapsedRealtime()
            // If this thread was held up (phone asleep), answers may still be queued: don't judge.
            if (now - lastBeatMs > BEAT_MS * 2) lastHeardMs = now
            lastBeatMs = now
            val silent = now - lastHeardMs
            if (silent > STALL_MS) {
                AppLog.w(TAG, "Nothing from the JetKVM for $silent ms; reconnecting")
                finish("The link to the JetKVM froze", retry = true)
                return
            }
            if (heartbeatSent.size > 100) heartbeatSent.clear()
            val id = nextRpcId.getAndIncrement()
            heartbeatSent[id] = now
            if (!sendRpc("getDeviceID", JSONObject(), id)) heartbeatSent.remove(id)
            handler.postDelayed(this, BEAT_MS)
        }
    }

    fun start() = handler.post { openSignaling() }

    fun close() = handler.post { finish(null, retry = false) }

    /** Sends a JSON-RPC request on the "rpc" data channel. Returns false if it isn't open. */
    fun sendRpc(method: String, params: JSONObject = JSONObject(), id: Int = nextRpcId.getAndIncrement()): Boolean {
        val channel = rpcChannel ?: return false
        if (channel.state() != DataChannel.State.OPEN) return false
        val body = JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params).put("id", id)
        if (pendingMethods.size > 1000) pendingMethods.clear()
        pendingMethods[id] = method
        return channel.send(DataChannel.Buffer(ByteBuffer.wrap(body.toString().toByteArray()), false))
    }

    /** Sends a JSON-RPC request and calls [onAnswer] (on the connection's thread) with the reply. */
    fun callRpc(method: String, params: JSONObject = JSONObject(), onAnswer: (JSONObject) -> Unit) {
        val id = nextRpcId.getAndIncrement()
        rpcCallbacks[id] = onAnswer
        if (!sendRpc(method, params, id)) rpcCallbacks.remove(id)
    }

    /** True when the device's binary HID channel is ready (needed for [typeText]). */
    val canTypeText: Boolean
        get() = hidReady && hidChannel?.state() == DataChannel.State.OPEN

    private var pasteRun = 0

    /**
     * Has the JetKVM type [text] itself, using its own keyboard layout (firmware 0.5.12+).
     * Short text is typed straight away; with [paste], long text is sent in pieces and the
     * device types it at its own pace. Returns false if it couldn't be sent.
     */
    fun typeText(text: String, paste: Boolean): Boolean {
        val hid = hidChannel ?: return false
        if (!canTypeText) return false
        if (!paste) return hid.sendBytes(HidRpc.typeText(0, 0, text))
        pasteRun = pasteRun % 255 + 1
        return HidRpc.pasteMessages(pasteRun, text).all { hid.sendBytes(it) }
    }

    /** Stops text the device is still typing. */
    fun cancelTyping() {
        if (canTypeText) hidChannel?.sendBytes(HidRpc.cancelMacro())
    }

    /**
     * Presses or releases one key. Uses the binary "hidrpc" channel like JetKVM's own web UI,
     * or JSON-RPC until it's ready.
     */
    fun sendKeypress(code: Int, down: Boolean) {
        val hid = hidChannel
        if (hidReady && hid != null && hid.state() == DataChannel.State.OPEN) {
            if (hid.sendBytes(HidRpc.keypress(code, down))) {
                logKeyboardPath("hidrpc")
                return
            }
        }
        logKeyboardPath("JSON-RPC")
        sendRpc("keypressReport", JSONObject().put("key", code).put("press", down))
    }

    /** Tells the JetKVM held keys are still held (only over the binary HID channel). */
    fun sendKeepAlive() {
        val hid = hidChannel ?: return
        if (hidReady && hid.state() == DataChannel.State.OPEN) hid.sendBytes(HidRpc.keepAlive())
    }

    @Volatile private var keyboardPath: String? = null

    private fun logKeyboardPath(path: String) {
        if (keyboardPath != path) {
            keyboardPath = path
            AppLog.i(TAG, "Keyboard reports go over $path")
        }
    }

    private fun DataChannel.sendBytes(bytes: ByteArray): Boolean =
        send(DataChannel.Buffer(ByteBuffer.wrap(bytes), true))

    private fun sendHidHandshake(channel: DataChannel, attempt: Int) {
        if (finished || hidReady || channel.state() != DataChannel.State.OPEN) return
        AppLog.i(TAG, "hidrpc handshake (attempt $attempt)")
        channel.sendBytes(HidRpc.handshake())
        if (attempt < 5) handler.postDelayed({ sendHidHandshake(channel, attempt + 1) }, 1000)
    }

    private val nextRpcId = java.util.concurrent.atomic.AtomicInteger(1)

    // --- Signaling ------------------------------------------------------------------

    private fun openSignaling() {
        val url = try {
            SignalingProtocol.signalingUrl(address)
        } catch (e: IllegalArgumentException) {
            finish("Invalid address", retry = false)
            return
        }
        AppLog.i(TAG, "Connecting to $url")
        // Send the same Origin a browser on the JetKVM's own page would send.
        val request = Request.Builder()
            .url(url)
            .header("Origin", SignalingProtocol.originFor(url))
            .apply { authCookie?.let { header("Cookie", it) } }
            .build()
        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                AppLog.i(TAG, "Signaling connected (HTTP ${response.code})")
                handler.post {
                    createPeerAndOffer()
                    handler.postDelayed(signalingPing, SIGNALING_PING_MS)
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handler.post { onSignalingMessage(text) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                AppLog.i(TAG, "Signaling closing: $code $reason${connectedFor()}")
                webSocket.close(1000, null)
                handler.post {
                    // The device closes signaling with "session expired" when a password is set.
                    if (reason.contains("expired", ignoreCase = true)) {
                        authRequired = true
                        finish("The JetKVM's login expired", retry = false)
                    } else if (!connected) {
                        finish("The JetKVM closed the connection ($code ${reason.ifEmpty { "no reason" }})", retry = true)
                    }
                    // Once WebRTC is up, signaling closing on its own is harmless, unless the
                    // JetKVM went quiet with it.
                    else checkAfterSignalingLost()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                // The device's error page usually says why it refused, so keep it.
                val code = response?.code
                val body = try {
                    response?.peekBody(2048)?.string()?.trim()?.take(300)
                } catch (_: Exception) {
                    null
                }
                AppLog.w(TAG, "Signaling failed: ${t.message}; HTTP $code; " +
                    "headers=${response?.headers?.toMultimap()}; body=$body${connectedFor()}", t)
                handler.post {
                    if (connected) {
                        checkAfterSignalingLost()
                        return@post
                    }
                    if (code == 401) {
                        authRequired = true
                        finish("The JetKVM needs its password", retry = false)
                    } else if (code == 403) {
                        val why = body?.takeIf { it.isNotEmpty() }?.let { ": $it" } ?: ""
                        finish("The JetKVM refused the connection (HTTP $code)$why", retry = false)
                    } else {
                        finish("Can't reach the JetKVM: ${t.message ?: t.javaClass.simpleName}", retry = true)
                    }
                }
            }
        })
    }

    private fun onSignalingMessage(text: String) {
        if (finished) return
        when (val message = try {
            SignalingProtocol.decode(text)
        } catch (e: Exception) {
            AppLog.w(TAG, "Bad signaling message: ${text.take(200)}", e)
            return
        }) {
            is Incoming.DeviceMetadata -> {
                AppLog.i(TAG, "JetKVM version ${message.deviceVersion}")
                listener.onDeviceVersion(message.deviceVersion)
            }
            is Incoming.Answer -> {
                AppLog.i(TAG, "Got answer (${message.sdp.length} bytes)")
                peer?.setRemoteDescription(
                    sdpObserver("setRemoteDescription") {
                        handler.post {
                            remoteDescriptionSet = true
                            pendingRemoteCandidates.forEach { peer?.addIceCandidate(it) }
                            pendingRemoteCandidates.clear()
                        }
                    },
                    SessionDescription(SessionDescription.Type.ANSWER, message.sdp),
                )
            }
            is Incoming.IceCandidate -> {
                AppLog.d(TAG, "Remote candidate: ${message.candidate.candidate}")
                val c = IceCandidate(message.candidate.sdpMid ?: "", message.candidate.sdpMLineIndex, message.candidate.candidate)
                if (remoteDescriptionSet) peer?.addIceCandidate(c) else pendingRemoteCandidates += c
            }
            Incoming.Pong -> Unit
            is Incoming.Unknown -> AppLog.d(TAG, "Ignoring signaling message: ${message.raw.take(200)}")
        }
    }

    // --- WebRTC -----------------------------------------------------------------------

    private fun createPeerAndOffer() {
        if (finished) return
        val config = PeerConnection.RTCConfiguration(emptyList()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
        }
        val pc = factory.createPeerConnection(config, peerObserver)
        if (pc == null) {
            finish("Couldn't start WebRTC", retry = false)
            return
        }
        peer = pc

        // We receive video and the PC's sound (when the JetKVM's audio is on), and talk
        // JSON-RPC over the "rpc" channel.
        pc.addTransceiver(
            MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO,
            RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.RECV_ONLY),
        )
        pc.addTransceiver(
            MediaStreamTrack.MediaType.MEDIA_TYPE_AUDIO,
            RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.RECV_ONLY),
        )
        rpcChannel = pc.createDataChannel("rpc", DataChannel.Init()).also { it.registerObserver(rpcObserver(it)) }
        // Keyboard goes over the binary HID channel, as in JetKVM's own web UI.
        hidChannel = pc.createDataChannel("hidrpc", DataChannel.Init()).also { it.registerObserver(hidObserver(it)) }

        pc.createOffer(sdpObserver("createOffer") { sdp ->
            handler.post {
                pc.setLocalDescription(sdpObserver("setLocalDescription") {
                    // Give ICE a moment to gather so the offer already carries our candidates;
                    // later ones are trickled.
                    handler.postDelayed({ sendOffer() }, ICE_GATHER_WAIT_MS)
                }, sdp)
            }
        }, MediaConstraints())
    }

    private fun sendOffer() {
        if (finished || offerSent) return
        val description = peer?.localDescription ?: return
        offerSent = true
        AppLog.i(TAG, "Sending offer (${description.description.length} bytes, " +
            "${description.description.lines().count { it.startsWith("a=candidate") }} candidates; " +
            "video codecs ${LinkStats.offeredVideoCodecs(description.description)})")
        webSocket?.send(SignalingProtocol.encodeOffer(description.description))
        // If WebRTC hasn't connected in a while, start over.
        handler.postDelayed({ if (!connected) finish("Timed out setting up video", retry = true) }, CONNECT_TIMEOUT_MS)
    }

    private val peerObserver = object : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) {
            handler.post {
                if (offerSent) {
                    webSocket?.send(
                        SignalingProtocol.encodeCandidate(
                            SignalingProtocol.Candidate(candidate.sdp, candidate.sdpMid, candidate.sdpMLineIndex)
                        )
                    )
                }
            }
        }

        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
            if (state == PeerConnection.IceGatheringState.COMPLETE) handler.post { sendOffer() }
        }

        override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
            handler.post {
                AppLog.i(TAG, "Peer connection: $state")
                when (state) {
                    PeerConnection.PeerConnectionState.CONNECTED -> {
                        if (!connected) {
                            connected = true
                            lastHeardMs = SystemClock.elapsedRealtime()
                            lastBeatMs = lastHeardMs
                            connectedAtMs = lastHeardMs
                            handler.postDelayed(heartbeat, BEAT_MS)
                            handler.postDelayed(linkStats, FIRST_STATS_MS)
                            handler.postDelayed({ logTailscaleStatus() }, FIRST_STATS_MS)
                            handler.postDelayed({ logVideoSettings() }, FIRST_STATS_MS)
                            listener.onConnected()
                        }
                    }
                    PeerConnection.PeerConnectionState.DISCONNECTED -> handler.postDelayed({
                        if (peer?.connectionState() == PeerConnection.PeerConnectionState.DISCONNECTED) {
                            finish("Connection lost", retry = true)
                        }
                    }, DISCONNECT_GRACE_MS)
                    PeerConnection.PeerConnectionState.FAILED -> finish("Connection lost", retry = true)
                    else -> Unit
                }
            }
        }

        override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {
            when (val track = receiver.track()) {
                is VideoTrack -> track.addSink(videoSink)
                is AudioTrack -> AppLog.i(TAG, "Sound track from the JetKVM")
                else -> Unit
            }
        }

        override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            AppLog.i(TAG, "ICE: $state${connectedFor()}")
        }

        override fun onIceConnectionReceivingChange(receiving: Boolean) {
            AppLog.i(TAG, "ICE receiving: $receiving${connectedFor()}")
        }

        override fun onSelectedCandidatePairChanged(event: CandidatePairChangeEvent) {
            AppLog.i(TAG, "ICE path changed: ${event.reason}${connectedFor()}")
        }
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
        override fun onAddStream(stream: MediaStream) = Unit
        override fun onRemoveStream(stream: MediaStream) = Unit
        override fun onDataChannel(channel: DataChannel) = Unit
        override fun onRenegotiationNeeded() = Unit
    }

    private fun rpcObserver(channel: DataChannel) = object : DataChannel.Observer {
        override fun onBufferedAmountChange(previousAmount: Long) = Unit
        override fun onStateChange() {
            AppLog.i(TAG, "rpc channel: ${channel.state()}")
        }

        override fun onMessage(buffer: DataChannel.Buffer) {
            lastHeardMs = SystemClock.elapsedRealtime()
            val bytes = ByteArray(buffer.data.remaining()).also { buffer.data.get(it) }
            val text = String(bytes, Charsets.UTF_8)
            handler.post {
                val message = try {
                    JSONObject(text)
                } catch (e: Exception) {
                    AppLog.w(TAG, "Bad RPC message: ${text.take(200)}")
                    return@post
                }
                if (message.has("id")) {
                    val id = message.optInt("id", -1)
                    val beatSent = heartbeatSent.remove(id)
                    if (beatSent != null) {
                        pendingMethods.remove(id)
                        slowestBeatMs = maxOf(slowestBeatMs, SystemClock.elapsedRealtime() - beatSent)
                        return@post
                    }
                    rpcCallbacks.remove(id)?.invoke(message)
                    val method = pendingMethods.remove(id)
                    if (message.has("error")) {
                        AppLog.w(TAG, "RPC ${method ?: "?"} failed: ${message.opt("error").toString().take(300)}")
                    }
                    // Answers to mouse/keyboard reports are many and say nothing; skip them.
                    if (method != null && method in QUIET_METHODS) return@post
                }
                if (message.optString("method") == "networkState") {
                    // Sent about once a second; log it only when something other than its
                    // timestamp changes, and count the rest in the link-health line.
                    networkStateEvents++
                    val params = message.optJSONObject("params")
                    if (params != null) {
                        val same = JSONObject(params.toString()).apply {
                            remove("last_updated")
                            remove("mac_address")
                        }.toString()
                        if (same != lastNetworkState) {
                            lastNetworkState = same
                            AppLog.i(TAG, "JetKVM network: ${same.take(400)}")
                        }
                    }
                    return@post
                }
                listener.onRpcMessage(message)
            }
        }
    }

    private fun hidObserver(channel: DataChannel) = object : DataChannel.Observer {
        override fun onBufferedAmountChange(previousAmount: Long) = Unit
        override fun onStateChange() {
            val state = channel.state()
            AppLog.i(TAG, "hidrpc channel: $state")
            if (state == DataChannel.State.OPEN) handler.post { sendHidHandshake(channel, 1) }
            if (state != DataChannel.State.OPEN) hidReady = false
        }

        override fun onMessage(buffer: DataChannel.Buffer) {
            if (!buffer.data.hasRemaining()) return
            val type = buffer.data.get(buffer.data.position())
            when (type) {
                HidRpc.HANDSHAKE -> if (!hidReady) {
                    hidReady = true
                    AppLog.i(TAG, "hidrpc ready")
                }
                HidRpc.KEYBOARD_LED, HidRpc.KEYS_DOWN -> Unit
                else -> AppLog.d(TAG, "hidrpc message type $type")
            }
        }
    }

    private fun sdpObserver(what: String, onSuccess: (SessionDescription) -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription) = onSuccess(sdp)
        override fun onSetSuccess() = onSuccess(SessionDescription(SessionDescription.Type.OFFER, ""))
        override fun onCreateFailure(error: String?) = fail(error)
        override fun onSetFailure(error: String?) = fail(error)
        private fun fail(error: String?) {
            AppLog.w(TAG, "$what failed: $error")
            handler.post { finish("Video setup failed ($what: $error)", retry = true) }
        }
    }

    // --- Teardown ---------------------------------------------------------------------

    private fun finish(reason: String?, retry: Boolean) {
        if (finished) return
        finished = true
        AppLog.i(TAG, "Closing: ${reason ?: "requested"}${connectedFor()}")
        handler.removeCallbacksAndMessages(null)
        try {
            rpcChannel?.unregisterObserver()
            rpcChannel?.close()
            rpcChannel?.dispose()
        } catch (_: Exception) {
        }
        rpcChannel = null
        hidReady = false
        try {
            hidChannel?.unregisterObserver()
            hidChannel?.close()
            hidChannel?.dispose()
        } catch (_: Exception) {
        }
        hidChannel = null
        try {
            peer?.dispose()
        } catch (_: Exception) {
        }
        peer = null
        webSocket?.close(1000, null)
        webSocket = null
        if (authRequired) listener.onAuthRequired() else if (reason != null) listener.onFailed(reason, retry)
        thread.quitSafely()
    }

    companion object {
        private const val TAG = "KvmConnection"
        private const val ICE_GATHER_WAIT_MS = 1500L
        private const val CONNECT_TIMEOUT_MS = 15_000L
        private const val DISCONNECT_GRACE_MS = 4_000L
        private const val BEAT_MS = 1_000L
        private const val STALL_MS = 3_500L
        private const val SIGNALING_LOST_QUIET_MS = 1_200L
        private const val FIRST_STATS_MS = 2_000L
        private const val STATS_MS = 10_000L
        private const val SIGNALING_PING_MS = 25_000L

        private val QUIET_METHODS = setOf("absMouseReport", "wheelReport", "keyboardReport", "keypressReport")

        fun httpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            // No WebSocket ping frames: a browser can't send them, and with them the JetKVM
            // (firmware 0.5.25/0.5.26) ended every session 90 s in, around the 6th ping. Text
            // "ping" messages every 25 s instead, as JetKVM's web UI sends (signalingPing).
            .build()
    }
}
