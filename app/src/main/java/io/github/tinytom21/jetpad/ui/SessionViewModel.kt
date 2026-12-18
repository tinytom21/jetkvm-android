package io.github.tinytom21.jetpad.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.view.KeyEvent
import io.github.tinytom21.jetpad.AppLog
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.tinytom21.jetpad.data.DeviceStore
import io.github.tinytom21.jetpad.data.PasswordVault
import io.github.tinytom21.jetpad.input.GuestClipboard
import io.github.tinytom21.jetpad.input.HidKeys
import io.github.tinytom21.jetpad.input.InputController
import io.github.tinytom21.jetpad.input.KeyTransport
import io.github.tinytom21.jetpad.input.KeyboardOutput
import io.github.tinytom21.jetpad.input.UkLayout
import io.github.tinytom21.jetpad.input.MouseOutput
import io.github.tinytom21.jetpad.input.PhysicalKeyboard
import io.github.tinytom21.jetpad.input.RestartCommand
import io.github.tinytom21.jetpad.jetkvm.DeviceSettings
import io.github.tinytom21.jetpad.jetkvm.KvmAuth
import io.github.tinytom21.jetpad.jetkvm.KvmConnection
import io.github.tinytom21.jetpad.jetkvm.PhoneNetworkLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import org.json.JSONObject
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.PeerConnectionFactory
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.audio.JavaAudioDeviceModule
import kotlin.math.roundToInt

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
    /** OS Services display mode: "extend" (an extra screen) or "mirror"; null on older firmware. */
    val osDisplayMode: String? = null,
    val osVideoError: String? = null,
    /** The JetKVM has a picture to send. */
    val ready: Boolean? = null,
    /** Why not: "no_signal", "no_lock" or "out_of_range". */
    val error: String? = null,
    /** The PC's OS Services clipboard, when it has one. */
    val guestClipboard: GuestClipboard? = null,
    /** OS Services on the PC is waiting to be approved. */
    val osApprovalPending: Boolean = false,
) {
    /** "windows" or "linux" when OS Services says which system the PC is running. */
    val pcOs: String? get() = osServicesOs ?: guestClipboard?.os?.ifEmpty { null }
}

/** Position of each system in the boot menu, as presses of Down from the top. */
/** The PC's sound: [on] = the JetKVM sends it, [usbAudio] = its USB sound card is on. */
data class SoundInfo(val on: Boolean? = null, val usbAudio: Boolean? = null, val volume: Float = 0.5f)

data class BootDowns(val linux: Int, val windows: Int)

sealed interface ConnectionStatus {
    data object Idle : ConnectionStatus
    data class Connecting(val attempt: Int) : ConnectionStatus
    data object Connected : ConnectionStatus
    data class Retrying(val reason: String, val seconds: Int) : ConnectionStatus
    data class Failed(val reason: String) : ConnectionStatus

    /**
     * The JetKVM has a password. [message] says what went wrong, if anything; with [unlock],
     * a saved password can be opened with the phone's fingerprint.
     */
    data class NeedsPassword(val message: String? = null, val unlock: Boolean = false) : ConnectionStatus

    /** Logging in. */
    data object LoggingIn : ConnectionStatus
}

class SessionViewModel(app: Application) : AndroidViewModel(app) {

    val store = DeviceStore(app)
    val eglBase: EglBase = EglBase.create()

    /** Plays the PC's sound as media (speaker or headphones, media volume). */
    private val audioModule by lazy {
        JavaAudioDeviceModule.builder(app)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .createAudioDeviceModule()
    }

    private val factory: PeerConnectionFactory by lazy {
        // WebRTC itself is initialised in JetpadApp.
        PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioModule)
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
    ).apply {
        directTouch = store.directTouch
        interpreter.doubleTapDrags = store.doubleTapDrags
        interpreter.log = { AppLog.d("Touch", it) }
        setCursorSpeed(store.cursorSpeed, store.cursorAcceleration)
        mouseSpeed = store.mouseSpeed
    }

    /** Short messages for the user ("Can't type …"). */
    private val _hints = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val hints: SharedFlow<String> = _hints.asSharedFlow()

    private val _stripVisible = MutableStateFlow(store.stripVisible)
    val stripVisible: StateFlow<Boolean> = _stripVisible.asStateFlow()

    private val _directTouch = MutableStateFlow(store.directTouch)
    val directTouch: StateFlow<Boolean> = _directTouch.asStateFlow()

    /** Set by the session screen: what the volume keys do while it is showing. */
    var volumeKeys: ((up: Boolean) -> Unit)? = null

    /** Set by the session screen: where a real keyboard's keys go while it is showing. */
    var physicalKeys: ((KeyEvent) -> Boolean)? = null

    /** A Bluetooth (or USB) keyboard connected to the phone. */
    val physicalKeyboard = PhysicalKeyboard(
        send = { code, down -> connection?.sendKeypress(code, down) },
        keepAlive = { connection?.sendKeepAlive() },
    )
    private var physicalKeyboardNoted = false

    fun onPhysicalKey(event: KeyEvent): Boolean {
        if (connection == null) return false
        if (!physicalKeyboardNoted) {
            physicalKeyboardNoted = true
            hint("Keyboard connected: its keys go to the PC (set the PC to the keyboard's layout)")
            AppLog.i(TAG, "Physical keyboard: ${event.device?.name}")
        }
        return physicalKeyboard.onKey(event)
    }

    private var pasteJob: Job? = null
    private var clipboardJob: Job? = null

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

    private val _doubleTapDrags = MutableStateFlow(store.doubleTapDrags)
    val doubleTapDrags: StateFlow<Boolean> = _doubleTapDrags.asStateFlow()

    fun setDoubleTapDrags(on: Boolean) {
        _doubleTapDrags.value = on
        store.doubleTapDrags = on
        input.interpreter.doubleTapDrags = on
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
                it.copy(
                        osVideoEnabled = r.optBoolean("video_enabled"),
                        osResolution = r.optString("resolution"),
                        osDisplayMode = r.optString("display_mode").ifEmpty { null },
                    )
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
                osApprovalPending = os?.optBoolean("approvalPending") == true,
                guestClipboard = GuestClipboard.parse(state.optJSONObject("guestClipboard")),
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
    fun setOsServicesVideo(enabled: Boolean? = null, resolution: String? = null, displayMode: String? = null) {
        val settings = JSONObject()
        if (displayMode != null) settings.put("display_mode", displayMode)
        if (enabled != null) settings.put("video_enabled", enabled)
        if (resolution != null) settings.put("resolution", resolution)
        connection?.callRpc("setOsServicesSettings", JSONObject().put("settings", settings)) { answer ->
            val r = answer.optJSONObject("result")
            if (r == null) {
                hint("Couldn't change OS Services video")
                AppLog.w(TAG, "setOsServicesSettings: ${answer.opt("error")}")
            } else {
                updateVideo {
                    it.copy(
                        osVideoEnabled = r.optBoolean("video_enabled"),
                        osResolution = r.optString("resolution"),
                        osDisplayMode = r.optString("display_mode").ifEmpty { null },
                    )
                }
            }
        }
    }

    private val audio = app.getSystemService(AudioManager::class.java)

    private val _sound = MutableStateFlow(SoundInfo())
    val sound: StateFlow<SoundInfo> = _sound.asStateFlow()

    /** Asks the JetKVM whether it sends the PC's sound, and reads the phone's media volume. */
    fun refreshSound() {
        viewModelScope.launch {
            val config = rpc("getAudioConfig")?.optJSONObject("result")
            val usb = rpc("getUsbDevices")?.optJSONObject("result")
            _sound.value = _sound.value.copy(
                on = config?.optBoolean("enabled"),
                usbAudio = usb?.let { it.optBoolean("audio", true) },
            )
            readVolume()
        }
    }

    /** Turns the PC's sound on or off on the JetKVM (a JetKVM setting, kept for next time). */
    fun setSound(on: Boolean) {
        viewModelScope.launch {
            val answer = rpc("setAudioConfig", JSONObject().put("params", JSONObject().put("enabled", on)))
            if (answer == null || answer.has("error")) {
                hint("Couldn't change the sound" + (answer?.let(DeviceSettings::errorText)?.let { ": $it" } ?: ""))
            }
            val enabled = rpc("getAudioConfig")?.optJSONObject("result")?.optBoolean("enabled")
            _sound.value = _sound.value.copy(on = enabled)
            if (on && enabled == false) hint("The JetKVM's USB sound card is off: turn on Audio in its USB devices settings")
        }
    }

    private fun readVolume() {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        _sound.value = _sound.value.copy(
            volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max.coerceAtLeast(1),
        )
    }

    /** The phone's media volume, 0..1 (the volume buttons are the menu and keyboard here). */
    fun setVolume(level: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max).roundToInt().coerceIn(0, max), 0)
        readVolume()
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

    /**
     * Pastes [text] on the PC: through its own clipboard when OS Services offers it (fast, any
     * characters), else by typing it out.
     */
    fun paste(text: String) {
        val guest = _video.value.guestClipboard
        if (guest?.write != true || text.isEmpty()) return typeOut(text)
        if (!GuestClipboard.fits(text)) {
            hint("Too much text for the PC's clipboard (64 KB at most)")
            return
        }
        clipboardJob?.cancel()
        clipboardJob = viewModelScope.launch {
            val answer = rpc("guestClipboardSet", JSONObject().put("text", text))
            val status = answer?.optJSONObject("result")?.optString("status")
            when {
                answer == null -> hint("The PC's clipboard didn't answer")
                status == "ok" -> {
                    keyboard.releaseAll()
                    val (key, mods) = guest.pasteShortcut
                    keyboard.tap(key, mods)
                }
                status == "unsupported" || answer.has("error") -> {
                    AppLog.w(TAG, "guestClipboardSet: ${answer.opt("error") ?: status}; typing instead")
                    typeOut(text)
                }
                else -> hint(GuestClipboard.statusMessage(status.orEmpty()))
            }
        }
    }

    /** Copies what's selected on the PC to the phone's clipboard (needs OS Services). */
    fun copyFromPc() {
        val guest = _video.value.guestClipboard
        if (guest?.read != true) {
            hint("Copying from the PC needs OS Services running on the PC")
            return
        }
        clipboardJob?.cancel()
        clipboardJob = viewModelScope.launch {
            keyboard.releaseAll()
            val (key, mods) = guest.copyShortcut
            keyboard.tap(key, mods)
            // Give the PC time to take the copy before reading its clipboard.
            delay(GUEST_COPY_SETTLE_MS)
            val answer = rpc("guestClipboardGet")
            val result = answer?.optJSONObject("result")
            val status = result?.optString("status")
            when {
                answer == null -> hint("The PC's clipboard didn't answer")
                result == null -> {
                    AppLog.w(TAG, "guestClipboardGet: ${answer.opt("error")}")
                    hint("Couldn't read the PC's clipboard")
                }
                status != "ok" -> hint(GuestClipboard.statusMessage(status.orEmpty()))
                else -> {
                    val text = result.optString("text")
                    val app = getApplication<Application>()
                    app.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("From the PC", text))
                    when {
                        result.optBoolean("truncated") -> hint("Copied, but the PC's text was cut short")
                        // Android 13+ shows its own "Copied" message.
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> hint("Copied ${text.length} characters")
                    }
                }
            }
        }
    }

    /**
     * Restarts the PC by typing its restart command (Win+R on Windows, a terminal on Linux).
     * Needs the PC unlocked at its desktop.
     */
    fun restartPc(os: String) {
        clipboardJob?.cancel()
        clipboardJob = viewModelScope.launch {
            keyboard.releaseAll()
            if (os == "windows") {
                keyboard.tap(HidKeys.A + ('r' - 'a'), HidKeys.MOD_WIN)
                delay(RESTART_OPEN_MS)
                keyboard.type(RestartCommand.WINDOWS)
            } else {
                keyboard.tap(HidKeys.A + ('t' - 'a'), HidKeys.MOD_CTRL or HidKeys.MOD_ALT)
                delay(RESTART_OPEN_MS * 2)
                keyboard.type(RestartCommand.LINUX)
            }
            AppLog.i(TAG, "Typed the $os restart command")
            hint("Restarting the PC…")
        }
    }

    /** One JSON-RPC call; null if there's no answer in time (or no connection). */
    private suspend fun rpc(
        method: String,
        params: JSONObject = JSONObject(),
        timeoutMs: Long = GUEST_RPC_TIMEOUT_MS,
    ): JSONObject? {
        val c = connection ?: return null
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                c.callRpc(method, params) { answer -> if (cont.isActive) cont.resume(answer) }
            }
        }
    }

    /** Types [text] out on the PC at a steady pace (UK layout). */
    private fun typeOut(text: String) {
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

    /** Logs the phone's own network changes while connecting or connected. */
    private val phoneNetwork = PhoneNetworkLog(app)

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
        clipboardJob?.cancel()
        connection?.cancelTyping()
        // Don't leave a button or key held down on the PC.
        input.releaseAll()
        physicalKeyboard.releaseAll()
        keyboard.releaseAll()
        connection?.close()
        connection = null
        phoneNetwork.stop()
        _status.value = ConnectionStatus.Idle
    }

    private fun open() {
        val address = store.address ?: return
        connection?.close()
        phoneNetwork.start()
        attempt++
        _status.value = ConnectionStatus.Connecting(attempt)
        lateinit var c: KvmConnection
        // Callbacks arrive on the connection's thread; hop to the main thread and ignore
        // anything from a connection that has since been replaced.
        c = KvmConnection(address, factory, httpClient, sinkProxy, authCookie = authCookie,
            healthExtra = { phoneNetwork.signalDbm?.let { "phone Wi-Fi $it dBm" } }, listener = object : KvmConnection.Listener {
            override fun onDeviceVersion(version: String?) {
                _deviceVersion.value = version
            }

            override fun onConnected() {
                viewModelScope.launch {
                    if (connection !== c) return@launch
                    attempt = 0
                    _status.value = ConnectionStatus.Connected
                    keyboard.resync()
                    useChosenLayout(c)
                    refreshVideo()
                    refreshSound()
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

            override fun onAuthRequired() {
                viewModelScope.launch { if (connection === c) authRequired() }
            }
        })
        connection = c
        c.start()
    }

    /**
     * The JetKVM types text with its own keyboard layout setting; make sure it's UK, to match
     * the PCs.
     */
    // --- Password (only when the JetKVM has one) ----------------------------------------

    /** The login for this app run; kept in memory only, so reconnects don't ask again. */
    private var authCookie: String? = null
    private val vault = PasswordVault(app)
    private val _passwordSaved = MutableStateFlow(vault.saved)
    val passwordSaved: StateFlow<Boolean> = _passwordSaved.asStateFlow()

    /** A password to keep once the fingerprint confirms it (the key needs it to encrypt). */
    private var passwordToSave: String? = null
    private val _saveRequest = MutableStateFlow(false)

    /** True while a just-entered password waits for a fingerprint to be saved. */
    val saveRequest: StateFlow<Boolean> = _saveRequest.asStateFlow()

    val biometricAvailable: Boolean get() = vault.biometricAvailable()

    private fun authRequired() {
        AppLog.i(TAG, "The JetKVM wants a password" + if (authCookie != null) " (login expired)" else "")
        connection = null
        val expired = authCookie != null
        authCookie = null
        if (!wanted) return
        when {
            vault.saved && !vault.biometric -> {
                // Saved without a fingerprint lock (the phone has none): log in straight away.
                val password = vault.decryptCipher()?.let(vault::open)
                if (password != null) login(password, remember = false, fromVault = true)
                else askPassword(null)
            }
            else -> askPassword(if (expired) "The JetKVM's login expired" else null)
        }
    }

    private fun askPassword(message: String?) {
        _passwordSaved.value = vault.saved
        _status.value = ConnectionStatus.NeedsPassword(message, unlock = vault.saved && vault.biometric)
    }

    /** The typed password; [remember] keeps it on this phone (behind the fingerprint if there is one). */
    fun submitPassword(password: String, remember: Boolean) {
        if (password.isEmpty()) return
        wanted = true
        login(password, remember, fromVault = false)
    }

    /** A cipher for the fingerprint prompt to unlock the saved password (null: type it instead). */
    fun unlockCipher(): Cipher? = vault.decryptCipher().also {
        if (it == null) askPassword("The saved password can't be opened any more: type it once more")
    }

    /** The fingerprint unlocked [cipher]: log in with the saved password. */
    fun unlocked(cipher: Cipher) {
        val password = vault.open(cipher)
        if (password == null) {
            vault.forget()
            askPassword("The saved password can't be opened any more: type it once more")
            return
        }
        wanted = true
        login(password, remember = false, fromVault = true)
    }

    /** Type the password instead of using the fingerprint (keeps the saved one). */
    fun typePasswordInstead() {
        _status.value = ConnectionStatus.NeedsPassword(null, unlock = false)
    }

    /** A cipher for the fingerprint prompt that saves the password just used. */
    fun saveCipher(): Cipher? = try {
        vault.encryptCipher(biometric = true)
    } catch (e: Exception) {
        AppLog.w(TAG, "Can't make a fingerprint key: ${e.javaClass.simpleName}")
        cancelSave()
        null
    }

    fun finishSave(cipher: Cipher) {
        passwordToSave?.let { vault.save(cipher, it, biometric = true) }
        hint("Password saved: your fingerprint unlocks it next time")
        cancelSave()
    }

    fun cancelSave() {
        passwordToSave = null
        _saveRequest.value = false
        _passwordSaved.value = vault.saved
    }

    fun forgetPassword() {
        vault.forget()
        authCookie = null
        _passwordSaved.value = false
    }

    private fun login(password: String, remember: Boolean, fromVault: Boolean) {
        val address = store.address ?: return
        _status.value = ConnectionStatus.LoggingIn
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { KvmAuth.login(httpClient, address, password) }
            when (result) {
                is KvmAuth.Result.Ok -> {
                    authCookie = result.cookie
                    if (remember) remember(password)
                    attempt = 0
                    open()
                }
                KvmAuth.Result.NoPassword -> {
                    authCookie = null
                    open()
                }
                KvmAuth.Result.WrongPassword -> if (fromVault) {
                    vault.forget()
                    askPassword("The saved password is no longer right: type the new one")
                } else {
                    askPassword("Wrong password")
                }
                is KvmAuth.Result.TooManyAttempts ->
                    askPassword("Too many wrong tries: wait ${result.seconds} seconds, then try again")
                is KvmAuth.Result.Failed -> askPassword(result.reason)
            }
        }
    }

    private fun remember(password: String) {
        if (vault.biometricAvailable()) {
            passwordToSave = password
            _saveRequest.value = true
        } else {
            try {
                vault.save(vault.encryptCipher(biometric = false), password, biometric = false)
                _passwordSaved.value = true
            } catch (e: Exception) {
                AppLog.w(TAG, "Couldn't save the password: ${e.javaClass.simpleName}")
            }
        }
    }

    /** JetKVM settings (Menu → Settings). */
    val settings = DeviceSettings(
        scope = viewModelScope,
        rpc = { method, params, timeout -> rpc(method, params, timeout) },
        hint = ::hint,
        onLayoutChanged = { store.keyboardLayout = it },
    )

    private val _cursorSpeed = MutableStateFlow(store.cursorSpeed to store.cursorAcceleration)

    /** Trackpad speed and acceleration. */
    val cursorSpeed: StateFlow<Pair<Float, Float>> = _cursorSpeed.asStateFlow()

    private val _mouseSpeed = MutableStateFlow(store.mouseSpeed)

    /** Bluetooth mouse speed. */
    val mouseSpeed: StateFlow<Float> = _mouseSpeed.asStateFlow()

    fun setMouseSpeed(speed: Float) {
        _mouseSpeed.value = speed
        store.mouseSpeed = speed
        input.mouseSpeed = speed
    }

    fun setCursorSpeed(speed: Float, acceleration: Float) {
        _cursorSpeed.value = speed to acceleration
        store.cursorSpeed = speed
        store.cursorAcceleration = acceleration
        input.setCursorSpeed(speed, acceleration)
    }

    /** Sets the JetKVM's keyboard layout to the one chosen (UK unless changed in Settings). */
    private fun useChosenLayout(c: KvmConnection) {
        val layout = store.keyboardLayout
        c.callRpc("getKeyboardLayout") { answer ->
            val current = answer.optString("result")
            AppLog.i(TAG, "JetKVM keyboard layout: ${if (answer.has("error")) answer.opt("error") else current}")
            if (answer.has("error") || current == layout) return@callRpc
            AppLog.i(TAG, "JetKVM keyboard layout is '$current'; switching to $layout")
            c.callRpc("setKeyboardLayout", JSONObject().put("layout", layout)) { set ->
                if (set.has("error")) AppLog.w(TAG, "Couldn't set keyboard layout: ${set.opt("error")}")
                else AppLog.i(TAG, "JetKVM keyboard layout set to $layout")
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
        phoneNetwork.stop()
        eglBase.release()
        audioModule.release()
    }

    companion object {
        private const val TAG = "SessionViewModel"
        private const val MAX_PASTE = 20_000
        private const val PASTE_CHAR_MS = 15L

        /** The JetKVM answers a clipboard request within about 9 s (as its web UI allows). */
        private const val GUEST_RPC_TIMEOUT_MS = 10_000L

        /** Time for the PC to take a copy before its clipboard is read. */
        private const val GUEST_COPY_SETTLE_MS = 250L

        /** Time for Windows' Run box to open (Linux's terminal gets twice this). */
        private const val RESTART_OPEN_MS = 900L
        fun backoffSeconds(attempt: Int): Int = when {
            attempt <= 1 -> 1
            attempt == 2 -> 2
            attempt == 3 -> 4
            else -> 8
        }
    }
}
