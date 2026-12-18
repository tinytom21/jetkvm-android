package io.github.tinytom21.jetpad.jetkvm

import org.junit.Assert.assertEquals
import org.junit.Test

class LinkStatsTest {
    @Test
    fun addressKinds() {
        assertEquals("tailscale", LinkStats.addressKind("100.101.102.103"))
        assertEquals("public", LinkStats.addressKind("100.200.1.1"))
        assertEquals("lan", LinkStats.addressKind("192.168.1.201"))
        assertEquals("lan", LinkStats.addressKind("10.0.0.5"))
        assertEquals("lan", LinkStats.addressKind("172.20.1.1"))
        assertEquals("public", LinkStats.addressKind("8.8.8.8"))
        assertEquals("tailscale-v6", LinkStats.addressKind("fd7a:115c:a1e0::1"))
        assertEquals("public-v6", LinkStats.addressKind("2a00:1450::1"))
        assertEquals("mdns", LinkStats.addressKind("abc-123.local"))
        assertEquals("?", LinkStats.addressKind(null))
    }

    @Test
    fun offeredCodecs() {
        val sdp = "v=0\r\nm=audio 9 UDP 111\r\na=rtpmap:111 opus/48000/2\r\n" +
            "m=video 9 UDP 96 97 98 99\r\na=rtpmap:96 VP8/90000\r\na=rtpmap:97 rtx/90000\r\n" +
            "a=rtpmap:98 H264/90000\r\na=rtpmap:99 H265/90000\r\nm=application 9 UDP\r\n"
        assertEquals("VP8, H264, H265", LinkStats.offeredVideoCodecs(sdp))
    }
}
