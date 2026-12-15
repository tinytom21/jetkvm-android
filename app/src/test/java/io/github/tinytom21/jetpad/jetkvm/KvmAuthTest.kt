package io.github.tinytom21.jetpad.jetkvm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KvmAuthTest {
    @Test
    fun picksTheLoginCookie() {
        assertEquals(
            "authToken=abc-123",
            KvmAuth.authCookie(listOf("other=1; Path=/", "authToken=abc-123; Path=/; Max-Age=604800; HttpOnly; SameSite=Strict")),
        )
        assertEquals("__Secure-authToken=x", KvmAuth.authCookie(listOf("__Secure-authToken=x; Path=/; Secure")))
    }

    @Test
    fun ignoresAClearedCookie() {
        assertNull(KvmAuth.authCookie(listOf("authToken=; Path=/; Max-Age=0")))
        assertNull(KvmAuth.authCookie(emptyList()))
    }
}
