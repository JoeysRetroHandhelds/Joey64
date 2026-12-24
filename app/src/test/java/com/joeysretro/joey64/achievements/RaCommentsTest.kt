package com.joeysretro.joey64.achievements

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class RaCommentsTest {
    private val body = """{"Count":1,"Total":2,"Results":[{"User":"Player","Submitted":"2026-12-14T00:00:00Z","CommentText":"<b>plain text</b>"}]}"""
    private class Response(url: URL, val code: Int, val data: String) : HttpsURLConnection(url) {
        var closed = false
        override fun connect() {}
        override fun usingProxy() = false
        override fun disconnect() { closed = true }
        override fun getResponseCode() = code
        override fun getInputStream() = data.byteInputStream()
        override fun getCipherSuite() = ""
        override fun getLocalCertificates() = null
        override fun getServerCertificates() = emptyArray<java.security.cert.Certificate>()
    }
    @After fun clear() { RaComments.clear() }

    @Test fun pageBoundariesAndLiteralText() {
        val p = RaComments.parse(body, 0)
        assertEquals(1, p.next)
        assertEquals("<b>plain text</b>", p.comments.single().body)
        assertNull(RaComments.parse(body, 1).next)
        assertNull(RaComments.parse("""{"Total":5,"Results":[]}""", 0).next)
        assertTrue(runCatching { RaComments.parse("{}", 0) }.isFailure)
    }

    @Test fun verifyCreditIdentity() {
        val json = """{"Achievement":{"ID":5,"Author":"Dev","DateCreated":"2026-12-13 12:31:01"}}"""
        assertEquals(RaCredit("Dev", "2026-12-13"), RaComments.credit(json, 5))
        assertTrue(runCatching { RaComments.credit(json, 6) }.isFailure)
    }

    @Test fun privateRequestsAndCache() = runBlocking {
        val opened = mutableListOf<Response>()
        val s = RaComments.connect("test", "test&key=") { Response(it, 200, body).also(opened::add) }
        val first = async { RaComments.page(s, 8, 0) }
        assertEquals(RaComments.page(s, 8, 0), first.await())
        val response = opened.single()
        assertEquals("https://retroachievements.org/API/API_GetComments.php?t=2&i=8&c=100&o=0&sort=-submitted&y=test%26key%3D", response.url.toString())
        assertFalse(response.instanceFollowRedirects)
        assertFalse(response.useCaches)
        assertTrue(response.closed)
        RaComments.page(s, 8, 1)
        RaComments.page(s, 9, 0)
        assertEquals(3, opened.size)
        assertNull(RaComments.session("other"))
        RaComments.clear()
        assertTrue(runCatching { RaComments.page(s, 8, 0) }.isFailure)
        assertEquals(3, opened.size)
    }

    @Test fun rejectsRedirectAndRetriesWithoutCachingFailure() = runBlocking {
        var calls = 0
        val s = RaComments.connect("test", "dummy-key") { Response(it, if (++calls == 1) 302 else 200, body) }
        assertEquals(302, (runCatching { RaComments.page(s, 1, 0) }.exceptionOrNull() as RaComments.Failure).status)
        assertEquals(2, RaComments.page(s, 1, 0).total)
        assertEquals(2, calls)
    }

    @Test fun signOutDuringRequestRejectsPublication() = runBlocking {
        val s = RaComments.connect("test", "dummy-key") { RaComments.clear(); Response(it, 200, body) }
        assertTrue(runCatching { RaComments.page(s, 1, 0) }.isFailure)
        assertTrue(s.pages.isEmpty())
    }

    private fun wall(total: Int, offset: Int, size: Int, byServer: (Int) -> Boolean) = """{"Count":$size,"Total":$total,"Results":[""" +
        (offset until minOf(total, offset + size)).joinToString(",") { """{"User":"${if (byServer(it)) "Server" else "P$it"}","Submitted":"d$it","CommentText":"c$it"}""" } + "]}"
    private fun offsetOf(url: URL) = Regex("&o=(\\d+)").find(url.toString())!!.groupValues[1].toInt()

    @Test fun serverCommentsAreLeftOutButCountForTheNextPage() {
        val p = RaComments.parse(wall(5, 0, 3) { it != 1 }, 0)
        assertEquals(listOf("P1"), p.comments.map { it.user })
        assertEquals(3, p.next)
        // A page of nothing else still leads on, and the last one ends.
        val none = RaComments.parse(wall(5, 0, 3) { true }, 0)
        assertTrue(none.comments.isEmpty())
        assertEquals(3, none.next)
        assertNull(RaComments.parse(wall(5, 3, 3) { true }, 3).next)
        assertEquals(1, RaComments.parse("""{"Total":1,"Results":[{"User":"Serverus","Submitted":"","CommentText":"x"}]}""", 0).comments.size)
    }

    @Test fun allPagesInOrderAndGoesOnAfterARefusal() = runBlocking {
        val asked = mutableListOf<Int>()
        var refuse = 200
        val s = RaComments.connect("test", "dummy-key") { url ->
            val at = offsetOf(url); asked += at
            Response(url, if (at == refuse) 500 else 200, wall(250, at, 100) { it < 120 })
        }
        val got = mutableListOf<RaComment>()
        var next = 0
        assertTrue(runCatching { RaComments.all(s, 7, gapMs = 0) { got += it.comments; it.next?.let { n -> next = n } } }.isFailure)
        assertEquals(200, next)
        refuse = -1
        RaComments.all(s, 7, next, gapMs = 0) { got += it.comments }
        assertEquals(listOf(0, 100, 200, 200), asked)
        assertEquals((120 until 250).map { "P$it" }, got.map { it.user })
    }

    @Test fun stateFollowsTheKey() {
        assertNull(RaComments.state.value)
        RaComments.connect("test", "dummy-key")
        assertEquals("test", RaComments.state.value?.owner)
        RaComments.clear()
        assertNull(RaComments.state.value)
    }

    @Test fun signInFileIsInNoBackupOrSettingsCopy() {
        for (f in listOf("datastore/signin.preferences_pb", "signin.preferences_pb"))
            assertFalse(com.joeysretro.joey64.saves.AppBackup.settingsFile(f))
    }
}
