package io.github.tinytom21.jetpad.jetkvm

import io.github.tinytom21.jetpad.jetkvm.SignalingProtocol.Incoming
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class SignalingProtocolTest {

    @Test
    fun offerIsBase64EncodedSessionDescription() {
        val json = JSONObject(SignalingProtocol.encodeOffer("v=0\r\nm=video 9\r\n"))
        assertEquals("offer", json.getString("type"))
        val sd = json.getJSONObject("data").getString("sd")
        val description = JSONObject(String(Base64.getDecoder().decode(sd)))
        assertEquals("offer", description.getString("type"))
        assertEquals("v=0\r\nm=video 9\r\n", description.getString("sdp"))
    }

    @Test
    fun answerIsDecodedFromBase64() {
        val payload = Base64.getEncoder().encodeToString(
            JSONObject().put("type", "answer").put("sdp", "v=0\r\nanswer").toString().toByteArray()
        )
        val message = JSONObject().put("type", "answer").put("data", payload).toString()
        assertEquals(Incoming.Answer("v=0\r\nanswer"), SignalingProtocol.decode(message))
    }

    @Test
    fun deviceMetadataCarriesVersion() {
        val message = """{"type":"device-metadata","data":{"deviceVersion":"0.5.12"}}"""
        assertEquals(Incoming.DeviceMetadata("0.5.12"), SignalingProtocol.decode(message))
    }

    @Test
    fun iceCandidateRoundTrips() {
        val candidate = SignalingProtocol.Candidate("candidate:1 1 udp 2130706431 100.64.0.2 5000 typ host", "0", 0)
        val decoded = SignalingProtocol.decode(SignalingProtocol.encodeCandidate(candidate))
        assertEquals(Incoming.IceCandidate(candidate), decoded)
    }

    @Test
    fun iceCandidateWithNullMid() {
        val message = """{"type":"new-ice-candidate","data":{"candidate":"c","sdpMid":null,"sdpMLineIndex":1}}"""
        val decoded = SignalingProtocol.decode(message) as Incoming.IceCandidate
        assertNull(decoded.candidate.sdpMid)
        assertEquals(1, decoded.candidate.sdpMLineIndex)
    }

    @Test
    fun pongAndJunkAreHandled() {
        assertEquals(Incoming.Pong, SignalingProtocol.decode("pong"))
        assertTrue(SignalingProtocol.decode("not json") is Incoming.Unknown)
        assertTrue(SignalingProtocol.decode("""{"type":"something-new"}""") is Incoming.Unknown)
    }

    @Test
    fun signalingUrlFromUserInput() {
        assertEquals("ws://jetkvm/webrtc/signaling/client", SignalingProtocol.signalingUrl("jetkvm"))
        assertEquals("ws://100.64.1.2/webrtc/signaling/client", SignalingProtocol.signalingUrl(" 100.64.1.2 "))
        assertEquals("ws://jetkvm.tail1234.ts.net/webrtc/signaling/client",
            SignalingProtocol.signalingUrl("http://jetkvm.tail1234.ts.net/"))
        assertEquals("wss://jetkvm.tail1234.ts.net/webrtc/signaling/client",
            SignalingProtocol.signalingUrl("https://jetkvm.tail1234.ts.net/devices"))
        assertEquals("ws://[fd7a::1]:8080/webrtc/signaling/client", SignalingProtocol.signalingUrl("[fd7a::1]:8080"))
    }

    @Test
    fun originMatchesTheDeviceLikeABrowserWould() {
        assertEquals("http://jetkvm", SignalingProtocol.originFor("ws://jetkvm/webrtc/signaling/client"))
        assertEquals("https://jetkvm.tail1234.ts.net",
            SignalingProtocol.originFor("wss://jetkvm.tail1234.ts.net/webrtc/signaling/client"))
        assertEquals("http://[fd7a::1]:8080", SignalingProtocol.originFor("ws://[fd7a::1]:8080/webrtc/signaling/client"))
    }
}
