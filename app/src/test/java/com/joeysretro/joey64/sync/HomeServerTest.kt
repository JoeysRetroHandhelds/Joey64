package com.joeysretro.joey64.sync

import com.joeysretro.joey64.launcher.storage.SaveCheck
import com.joeysretro.joey64.sync.WebDavPlace.Answer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.security.KeyStore
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/** A server in the home network without https, or with a certificate of its own. 127.0.0.2 stands in for its address. */
class HomeServerTest {
    @get:Rule val dir = TemporaryFolder()
    private val near: (InetAddress) -> Boolean = { it.hostAddress == "127.0.0.2" }
    private fun tmp() = dir.newFolder()
    private fun tryOut(s: FakeDav, plain: Boolean = false, cert: String? = null, password: String = "app pass", inHome: (InetAddress) -> Boolean = near) = WebDavPlace.tryOut(s.url, "sam", password, "a.part", tmp(), plain, cert, inHome)
    private fun place(s: FakeDav, home: HomeServer) = WebDavPlace(WebDavPlace.address(s.url)!!, WebDavPlace.auth("sam", "app pass"), "a.part", tmp(), home = home)

    private fun tls(name: String): SSLContext {
        val f = File(dir.newFolder(), "k.p12")
        val p = ProcessBuilder(File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-alias", "k", "-keyalg", "RSA", "-keysize", "2048", "-validity", "3000", "-dname", "CN=$name", "-storetype", "PKCS12", "-storepass", "testing", "-keystore", f.path).redirectErrorStream(true).start()
        val said = p.inputStream.readBytes(); assertEquals(String(said), 0, p.waitFor())
        val k = KeyStore.getInstance("PKCS12").apply { f.inputStream().use { load(it, "testing".toCharArray()) } }
        return SSLContext.getInstance("TLS").apply { init(KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(k, "testing".toCharArray()) }.keyManagers, null, null) }
    }

    @Test fun `the addresses of a home network, and only those`() {
        fun a(s: String) = HomeServer.inHome(InetAddress.getByName(s))
        for (s in listOf("10.0.0.1", "10.255.1.1", "172.16.0.1", "172.31.255.1", "192.168.1.20", "fd12::1", "fe80::1")) assertTrue(s, a(s))
        for (s in listOf("8.8.8.8", "172.15.0.1", "172.32.0.1", "192.169.1.1", "100.64.0.1", "169.254.1.1", "127.0.0.1", "2001:db8::1", "ff02::1")) assertFalse(s, a(s))
    }

    @Test fun `http at home is asked about before anything is sent`() = FakeDav(at = "127.0.0.2").use { s ->
        assertEquals(Answer.AskPlain, tryOut(s).answer)
        assertEquals(0, s.count)
        val t = tryOut(s, plain = true)
        assertEquals(Answer.Fine, t.answer)
        assertFalse("the first one has no sign-in", s.signed.first())
        assertEquals("the server sees its own address", setOf("127.0.0.2:${s.port}"), s.hosts.toSet())
        assertEquals("401|nas|dav", t.home.plain)
    }

    @Test fun `http anywhere else is refused, agreed to or not`() = FakeDav(at = "127.0.0.2").use { s ->
        for (p in listOf(false, true)) assertEquals(Answer.NotSecure, tryOut(s, plain = p, inHome = { false }).answer)
        try { place(s, HomeServer(plain = "401|nas|dav", home = { false })).names(listOf("saves")); fail() } catch (_: PlaceOffline) { }
        assertEquals(0, s.count)
    }

    @Test fun `another server at the address never gets the password`() = FakeDav(at = "127.0.0.2").use { s ->
        val agreed = tryOut(s, plain = true).home.plain
        assertEquals(emptyList<String>(), place(s, HomeServer(plain = agreed, home = near)).names(listOf("saves")))
        s.realm = "router"; s.signed.clear()
        try { place(s, HomeServer(plain = agreed, home = near)).names(listOf("saves")); fail() } catch (_: PlaceOffline) { }
        try { place(s, HomeServer(home = near)).names(listOf("saves")); fail() } catch (_: PlaceOffline) { }
        assertFalse(s.signed.toString(), true in s.signed)
    }

    @Test fun `a saved file goes and comes without https`() = FakeDav(at = "127.0.0.2").use { s ->
        val p = place(s, HomeServer(plain = "401|nas|dav", home = near))
        val f = dir.newFile().apply { writeBytes(ByteArray(296960) { it.toByte() }) }; val b = f.readBytes()
        assertTrue(p.put(listOf("saves", "a b.srm"), f, Got(FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b)), SaveCheck.Sum.of(b), 0L), null))
        val back = dir.newFile(); assertNotNull(p.fetch(listOf("saves", "a b.srm"), back)); assertTrue(b.contentEquals(back.readBytes()))
    }

    @Test fun `a certificate of its own is asked about, then only that one is taken`() {
        val one = tls("nas.local"); val sha: String
        FakeDav(at = "127.0.0.2", tls = one).use { s ->
            val t = tryOut(s)
            assertEquals(Answer.AskCert, t.answer)
            assertEquals("nas.local", t.cert!!.name); assertTrue(t.cert!!.short.matches(Regex("([0-9A-F]{2} ){3}[0-9A-F]{2}")))
            assertEquals("nothing was sent", 0, s.count)
            sha = t.cert!!.sha
            assertEquals(Answer.Fine, tryOut(s, cert = sha).answer)
            assertEquals(Answer.Denied, tryOut(s, cert = sha, password = "wrong").answer)
        }
        FakeDav(at = "127.0.0.2", tls = tls("nas.local")).use { s ->
            val home = HomeServer(cert = sha, home = near)
            try { place(s, home).names(listOf("saves")); fail() } catch (e: PlaceOffline) { assertTrue(e.untrusted) }
            assertNotNull(home.shown); assertTrue(home.shown!!.sha != sha)
            assertEquals(0, s.count)
        }
    }

    @Test fun `a certificate of its own outside the home network is refused`() = FakeDav(at = "127.0.0.2", tls = tls("nas.local")).use { s ->
        val t = tryOut(s, inHome = { false })
        assertEquals(Answer.Untrusted, t.answer); assertNull(t.cert)
        assertEquals(0, s.count)
    }
}
