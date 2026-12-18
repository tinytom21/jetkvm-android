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
}
