package com.joeysretro.joey64.achievements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RaProxyStatusTest {
    @Test fun runningProxyGivesItsAddress() {
        assertEquals("http://127.0.0.1:8080", RaProxyStatus.hostFrom("com.raofflineproxy", 1, "127.0.0.1:8080"))
        assertEquals("http://127.0.0.1:9123", RaProxyStatus.hostFrom("com.raofflineproxy", 1, " 127.0.0.1:9123 "))
    }

    @Test fun notTheProxyOrNotRunningGivesNothing() {
        assertNull(RaProxyStatus.hostFrom(null, 1, "127.0.0.1:8080")) // not installed
        assertNull(RaProxyStatus.hostFrom("com.evil.app", 1, "127.0.0.1:8080")) // wrong owner
        assertNull(RaProxyStatus.hostFrom("com.raofflineproxy", 0, "127.0.0.1:8080")) // stopped
        assertNull(RaProxyStatus.hostFrom("com.raofflineproxy", null, "127.0.0.1:8080"))
        assertNull(RaProxyStatus.hostFrom("com.raofflineproxy", 1, null))
        assertNull(RaProxyStatus.hostFrom("com.raofflineproxy", 1, ""))
    }

    @Test fun onlyAddressesOnThisDevice() {
        assertNull(RaProxyStatus.hostFrom("com.raofflineproxy", 1, "192.168.1.20:8080"))
        assertNull(RaProxyStatus.hostFrom("com.raofflineproxy", 1, "127.0.0.1")) // no port
        assertNull(RaProxyStatus.hostFrom("com.raofflineproxy", 1, "127.0.0.1:8080/x"))
        assertNull(RaProxyStatus.hostFrom("com.raofflineproxy", 1, "user@evil.example:80"))
    }

    @Test fun sameServerMatchesSchemeHostAndPort() {
        assertTrue(RaProxyStatus.sameServer("http://127.0.0.1:8080/dorequest.php", "http://127.0.0.1:8080"))
        assertFalse(RaProxyStatus.sameServer("http://127.0.0.1:8081/dorequest.php", "http://127.0.0.1:8080")) // port mismatch
        assertFalse(RaProxyStatus.sameServer("https://127.0.0.1:8080/dorequest.php", "http://127.0.0.1:8080"))
        assertFalse(RaProxyStatus.sameServer("http://localhost:8080/dorequest.php", "http://127.0.0.1:8080"))
        assertFalse(RaProxyStatus.sameServer("http://127.0.0.1/dorequest.php", "http://127.0.0.1:8080"))
    }

    @Test fun localUrls() {
        assertTrue(RaProxyStatus.isLocalUrl("http://127.0.0.1:8080/dorequest.php"))
        assertTrue(RaProxyStatus.isLocalUrl("http://localhost:8080/dorequest.php"))
        assertTrue(RaProxyStatus.isLocalUrl("https://127.0.0.1:8443/dorequest.php"))
        assertFalse(RaProxyStatus.isLocalUrl("https://retroachievements.org/dorequest.php"))
        assertFalse(RaProxyStatus.isLocalUrl("http://127.0.0.1.evil.example/dorequest.php"))
    }

    @Test fun passwordLogins() {
        assertTrue(RaProxyStatus.isPasswordLogin("r=login2&u=someone&p=secret"))
        assertFalse(RaProxyStatus.isPasswordLogin("r=login2&u=someone&t=token"))
        assertFalse(RaProxyStatus.isPasswordLogin("r=ping&u=someone&t=token&m=p=1"))
        assertFalse(RaProxyStatus.isPasswordLogin(null))
    }
}
