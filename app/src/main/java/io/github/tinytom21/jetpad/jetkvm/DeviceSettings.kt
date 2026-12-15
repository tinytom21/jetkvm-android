package io.github.tinytom21.jetpad.jetkvm

import io.github.tinytom21.jetpad.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** What's mounted as virtual media: [name] is the file name or URL. */
data class MediaState(val source: String, val mode: String, val name: String)

data class StorageFile(val name: String, val size: Long)

data class WolDevice(val name: String, val mac: String, val broadcastIp: String? = null)

/** An entry from a JetKVM list: a keyboard layout or a macro. */
data class Named(val id: String, val name: String)

data class UpdateInfo(
    val appUpdate: Boolean,
    val systemUpdate: Boolean,
    val remoteApp: String?,
    val remoteSystem: String?,
    val error: String?,
) {
    val available: Boolean get() = appUpdate || systemUpdate
}

/** Menu → Settings: the JetKVM's own settings, as last read. Nulls aren't known yet. */
data class SettingsInfo(
    val appVersion: String? = null,
    val systemVersion: String? = null,
    val autoUpdate: Boolean? = null,
    val update: UpdateInfo? = null,
    val checkingUpdate: Boolean = false,
    val jiggler: Boolean? = null,
    val layout: String? = null,
    val layouts: List<Named> = emptyList(),
    val macros: List<Named> = emptyList(),
    val media: MediaState? = null,
    val files: List<StorageFile> = emptyList(),
    val wol: List<WolDevice> = emptyList(),
    /** Something slow is running, e.g. "Mounting…". */
    val busy: String? = null,
)

/**
 * Reads and changes the JetKVM's settings over JSON-RPC. [rpc] returns the whole answer
 * (with "result" or "error"), or null if none came.
 */
class DeviceSettings(
    private val scope: CoroutineScope,
    private val rpc: suspend (method: String, params: JSONObject, timeoutMs: Long) -> JSONObject?,
    private val hint: (String) -> Unit,
    private val onLayoutChanged: (String) -> Unit,
) {
    private val _state = MutableStateFlow(SettingsInfo())
    val state: StateFlow<SettingsInfo> = _state.asStateFlow()

    private fun update(change: (SettingsInfo) -> SettingsInfo) {
        _state.value = change(_state.value)
    }

    private suspend fun call(method: String, params: JSONObject = JSONObject(), timeoutMs: Long = 10_000): JSONObject? {
        val answer = rpc(method, params, timeoutMs)
        if (answer == null) AppLog.w(TAG, "$method: no answer")
        else if (answer.has("error")) AppLog.w(TAG, "$method failed: ${answer.opt("error")}")
        return answer
    }

    /** Runs [method]; on failure shows [failure] plus the JetKVM's reason. Returns success. */
    private suspend fun act(method: String, params: JSONObject = JSONObject(), failure: String): Boolean {
        val answer = call(method, params)
        if (answer == null || answer.has("error")) {
            hint(failure + (answer?.let { errorText(it) }?.let { ": $it" } ?: ""))
            return false
        }
        return true
    }

    fun refresh() {
        scope.launch {
            call("getLocalVersion")?.optJSONObject("result")?.let { r ->
                update { it.copy(appVersion = r.optString("appVersion"), systemVersion = r.optString("systemVersion")) }
            }
            call("getAutoUpdateState")?.takeIf { it.has("result") }?.let { a ->
                update { it.copy(autoUpdate = a.optBoolean("result")) }
            }
            call("getJigglerState")?.takeIf { it.has("result") }?.let { a ->
                update { it.copy(jiggler = a.optBoolean("result")) }
            }
            call("getKeyboardLayout")?.optString("result")?.ifEmpty { null }?.let { l -> update { it.copy(layout = l) } }
            call("getKeyboardLayouts")?.let { a -> update { it.copy(layouts = parseNamed(a.optJSONArray("result"))) } }
            call("getKeyboardMacros")?.let { a -> update { it.copy(macros = parseNamed(a.optJSONArray("result"))) } }
            refreshMedia()
            call("getWakeOnLanDevices")?.let { a -> update { it.copy(wol = parseWol(a.optJSONArray("result"))) } }
        }
    }

    private suspend fun refreshMedia() {
        call("getVirtualMediaState")?.let { a -> update { it.copy(media = parseMedia(a.optJSONObject("result"))) } }
        call("listStorageFiles")?.let { a -> update { it.copy(files = parseFiles(a.optJSONObject("result"))) } }
    }

    fun setJiggler(on: Boolean) = scope.launch {
        if (act("setJigglerState", JSONObject().put("enabled", on), "Couldn't change the jiggler")) {
            update { it.copy(jiggler = on) }
        }
    }

    fun setAutoUpdate(on: Boolean) = scope.launch {
        if (act("setAutoUpdateState", JSONObject().put("enabled", on), "Couldn't change automatic updates")) {
            update { it.copy(autoUpdate = on) }
        }
    }

    fun setLayout(id: String) = scope.launch {
        if (act("setKeyboardLayout", JSONObject().put("layout", id), "Couldn't change the keyboard layout")) {
            update { it.copy(layout = id) }
            onLayoutChanged(id)
        }
    }

    fun runMacro(macro: Named) = scope.launch {
        if (act("runKeyboardMacro", JSONObject().put("macro", macro.id), "Couldn't run ${macro.name}")) {
            hint("Ran ${macro.name}")
        }
    }

    fun mountUrl(url: String, mode: String) = mount("Mounting…") {
        act("mountWithHTTP", JSONObject().put("url", url.trim()).put("mode", mode), "Couldn't mount the URL")
    }

    fun mountFile(file: StorageFile, mode: String) = mount("Mounting…") {
        act("mountWithStorage", JSONObject().put("filename", file.name).put("mode", mode), "Couldn't mount ${file.name}")
    }

    fun mountInstaller() = mount("Mounting the installer…") {
        act("mountBuiltinInstaller", failure = "Couldn't mount the OS Services installer")
    }

    fun unmount() = scope.launch {
        update { it.copy(busy = "Ejecting…") }
        act("unmountImage", failure = "Couldn't eject")
        refreshMedia()
        update { it.copy(busy = null) }
    }

    /** Mounts with [run], ejecting what's mounted first (the JetKVM holds one image at a time). */
    private fun mount(busy: String, run: suspend () -> Boolean) = scope.launch {
        update { it.copy(busy = busy) }
        if (_state.value.media != null) call("unmountImage")
        if (run()) hint("Mounted: the PC sees it as a USB drive")
        refreshMedia()
        update { it.copy(busy = null) }
    }

    fun wake(device: WolDevice) = scope.launch {
        val params = JSONObject().put("macAddress", device.mac)
        device.broadcastIp?.let { params.put("broadcastIP", it) }
        if (act("sendWOLMagicPacket", params, "Couldn't send the wake-up packet")) hint("Sent wake-up to ${device.name}")
    }

    fun addWol(device: WolDevice) = scope.launch {
        val list = _state.value.wol + device
        val params = JSONObject().put("params", JSONObject().put("devices", wolJson(list)))
        if (act("setWakeOnLanDevices", params, "Couldn't save the PC")) update { it.copy(wol = list) }
    }

    fun removeWol(device: WolDevice) = scope.launch {
        val list = _state.value.wol - device
        val params = JSONObject().put("params", JSONObject().put("devices", wolJson(list)))
        if (act("setWakeOnLanDevices", params, "Couldn't remove the PC")) update { it.copy(wol = list) }
    }

    fun checkUpdate() = scope.launch {
        update { it.copy(checkingUpdate = true) }
        val answer = call("getUpdateStatus", timeoutMs = 60_000)
        val info = answer?.optJSONObject("result")?.let(::parseUpdate)
        update { it.copy(checkingUpdate = false, update = info) }
        if (info == null) hint("Couldn't check for updates" + (answer?.let { errorText(it) }?.let { ": $it" } ?: ""))
    }

    /** Starts the JetKVM's update; it restarts when done and the app reconnects. */
    fun installUpdate() = scope.launch {
        if (act("tryUpdate", failure = "Couldn't start the update")) {
            hint("Updating the JetKVM. It restarts when done; the app reconnects by itself.")
        }
    }

    fun rebootJetKvm() = scope.launch {
        hint("Restarting the JetKVM; the app reconnects by itself")
        call("reboot", JSONObject().put("force", false))
    }

    companion object {
        private const val TAG = "Settings"

        fun errorText(answer: JSONObject): String? {
            val e = answer.optJSONObject("error") ?: return null
            return e.optString("data").ifEmpty { e.optString("message") }.ifEmpty { null }
        }

        fun parseNamed(array: JSONArray?): List<Named> {
            array ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id")
                if (id.isEmpty()) null else Named(id, o.optString("name").ifEmpty { id })
            }
        }

        fun parseMedia(o: JSONObject?): MediaState? {
            val source = o?.optString("source").orEmpty()
            if (source.isEmpty()) return null
            val name = o!!.optString("filename").ifEmpty { o.optString("url") }
                .ifEmpty { if (source == "Builtin") "OS Services installer" else source }
            return MediaState(source, o.optString("mode"), name)
        }

        fun parseFiles(o: JSONObject?): List<StorageFile> {
            val files = o?.optJSONArray("files") ?: return emptyList()
            return (0 until files.length()).mapNotNull { i ->
                files.optJSONObject(i)?.let { StorageFile(it.optString("filename"), it.optLong("size")) }
            }.filter { it.name.isNotEmpty() }
        }

        fun parseWol(array: JSONArray?): List<WolDevice> {
            array ?: return emptyList()
            return (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val mac = o.optString("macAddress")
                if (mac.isEmpty()) null
                else WolDevice(o.optString("name").ifEmpty { mac }, mac, o.optString("broadcastIP").ifEmpty { null })
            }
        }

        fun wolJson(list: List<WolDevice>): JSONArray = JSONArray().apply {
            for (d in list) {
                val o = JSONObject().put("name", d.name).put("macAddress", d.mac)
                d.broadcastIp?.let { o.put("broadcastIP", it) }
                put(o)
            }
        }

        fun parseUpdate(o: JSONObject): UpdateInfo {
            val remote = o.optJSONObject("remote")
            return UpdateInfo(
                appUpdate = o.optBoolean("appUpdateAvailable"),
                systemUpdate = o.optBoolean("systemUpdateAvailable"),
                remoteApp = remote?.optString("appVersion")?.ifEmpty { null },
                remoteSystem = remote?.optString("systemVersion")?.ifEmpty { null },
                error = o.optString("error").ifEmpty { null },
            )
        }

        /** A MAC address as the JetKVM accepts it (six hex pairs, : or - between). */
        fun validMac(mac: String): Boolean =
            Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$").matches(mac.trim())

        fun formatSize(bytes: Long): String = when {
            bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
            bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
            else -> "${bytes / 1024} KB"
        }
    }
}
