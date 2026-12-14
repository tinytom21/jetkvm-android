package io.github.tinytom21.jetpad.jetkvm

import org.json.JSONObject
import java.util.Base64

/**
 * The JetKVM WebRTC signaling messages, sent as JSON text over the WebSocket at
 * [SIGNALING_PATH]. Mirrors `handleWebRTCSignalWsMessages` in jetkvm/kvm `web.go`.
 *
 * - Device → app: `{"type":"device-metadata","data":{"deviceVersion":"…"}}` on connect.
 * - App → device: `{"type":"offer","data":{"sd":"<base64 of {"type":"offer","sdp":"…"}>"}}`.
 * - Device → app: `{"type":"answer","data":"<base64 of {"type":"answer","sdp":"…"}>"}`.
 * - Both ways:    `{"type":"new-ice-candidate","data":{"candidate":"…","sdpMid":"0","sdpMLineIndex":0}}`.
 * - Plain text `ping` / `pong` keep-alives.
 */
object SignalingProtocol {
    const val SIGNALING_PATH = "/webrtc/signaling/client"

    data class Candidate(val candidate: String, val sdpMid: String?, val sdpMLineIndex: Int)

    sealed interface Incoming {
        data class DeviceMetadata(val deviceVersion: String?) : Incoming
        data class Answer(val sdp: String) : Incoming
        data class IceCandidate(val candidate: Candidate) : Incoming
        data object Pong : Incoming
        data class Unknown(val raw: String) : Incoming
    }

    fun encodeOffer(sdp: String): String {
        val description = JSONObject().put("type", "offer").put("sdp", sdp).toString()
        val sd = Base64.getEncoder().encodeToString(description.toByteArray(Charsets.UTF_8))
        return JSONObject()
            .put("type", "offer")
            .put("data", JSONObject().put("sd", sd))
            .toString()
    }

    fun encodeCandidate(candidate: Candidate): String {
        val data = JSONObject()
            .put("candidate", candidate.candidate)
            .put("sdpMLineIndex", candidate.sdpMLineIndex)
        if (candidate.sdpMid != null) data.put("sdpMid", candidate.sdpMid)
        return JSONObject().put("type", "new-ice-candidate").put("data", data).toString()
    }

    fun decode(text: String): Incoming {
        if (text == "pong") return Incoming.Pong
        val message = try {
            JSONObject(text)
        } catch (e: Exception) {
            return Incoming.Unknown(text)
        }
        return when (message.optString("type")) {
            "device-metadata" -> Incoming.DeviceMetadata(
                message.optJSONObject("data")?.optString("deviceVersion")?.takeIf { it.isNotEmpty() }
            )
            "answer" -> {
                val decoded = String(Base64.getDecoder().decode(message.getString("data")), Charsets.UTF_8)
                Incoming.Answer(JSONObject(decoded).getString("sdp"))
            }
            "new-ice-candidate" -> {
                val data = message.getJSONObject("data")
                Incoming.IceCandidate(
                    Candidate(
                        candidate = data.getString("candidate"),
                        sdpMid = if (data.isNull("sdpMid")) null else data.optString("sdpMid"),
                        sdpMLineIndex = data.optInt("sdpMLineIndex", 0),
                    )
                )
            }
            else -> Incoming.Unknown(text)
        }
    }

    /**
     * Turns what the user typed ("jetkvm", "100.64.1.2", "http://jetkvm.tail1234.ts.net",
     * "[fd7a::1]:8080") into the signaling WebSocket URL.
     */
    fun signalingUrl(address: String): String {
        var a = address.trim().trimEnd('/')
        val secure = a.startsWith("https://", ignoreCase = true)
        a = a.removePrefix("https://").removePrefix("http://")
            .removePrefix("HTTPS://").removePrefix("HTTP://")
        a = a.substringBefore('/')
        require(a.isNotEmpty()) { "Address is empty" }
        return (if (secure) "wss://" else "ws://") + a + SIGNALING_PATH
    }

    /** The Origin a browser would send for a page on the same device: ws://h/x -> http://h. */
    fun originFor(signalingUrl: String): String {
        val secure = signalingUrl.startsWith("wss://")
        val host = signalingUrl.substringAfter("://").substringBefore('/')
        return (if (secure) "https://" else "http://") + host
    }
}
