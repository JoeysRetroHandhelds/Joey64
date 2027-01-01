package com.joeysretro.joey64.sync

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.SaveCheck
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Random

class WebDavPlaceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dav = FakeDav()
    @After fun end() = dav.close()
    private val srm = "Zelda & Link 100% (Europe) é#1.srm"
    private val there = "/dav/Joey64/saves/$srm"
    private fun v(n: Int) = ByteArray(296960).also { b -> Random(n.toLong()).nextBytes(b) }
    private fun sha(b: ByteArray) = FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b))
    private fun place(id: String = "aaaa", password: String = "app pass") =
        WebDavPlace(WebDavPlace.address(dav.url)!!, WebDavPlace.auth("sam", password), "$id.tmp", File(tmp.root, "t-$id"))
    private fun file(b: ByteArray) = tmp.newFile().also { it.writeBytes(b) }
    private fun got(b: ByteArray) = Got(sha(b), SaveCheck.Sum.of(b), 0L)
    private val path = listOf("saves", srm)

    private inner class Dev(val name: String) {
        val root = tmp.newFolder(); val data = DirSpace(root); val book = File(tmp.newFolder(), "b.json"); val had = LinkedHashSet<String>()
        fun games() = place(name).let { p -> SyncGames(data, p, SyncBook(book), File(tmp.root, "t-$name"), DeviceNotes(p, File(tmp.root, "t-$name"), name, name)) }
        fun save(n: Int) { File(root, "saves/$srm").let { it.parentFile!!.mkdirs(); it.writeBytes(v(n)) }; had += sha(v(n)) }
        fun start(a: SyncAsk.Answer = SyncAsk.Answer.Own) = SyncGames.Result().also { r -> try { games().atStart(srm, { _, _ -> a }, r) } catch (e: PlaceOffline) { r.offline = true } catch (e: java.io.IOException) { r.failed++ } }
        fun sent() { try { games().let { g -> g.pass(g.allSaves(), sendOnly = true) } } catch (_: PlaceOffline) { } }
        val now get() = File(root, "saves/$srm").takeIf { it.isFile }?.readBytes()
        fun all() = File(root, "saves").listFiles().orEmpty().filter { it.isFile }.map { sha(it.readBytes()) } + File(root, "backups").listFiles().orEmpty().filter { it.name.endsWith(".srm") }.map { sha(it.readBytes()) }
    }

    @Test fun aSaveGoesAndComesWithANameFullOfMarks() {
        val a = Dev("aaaa"); val b = Dev("bbbb")
        a.save(1); assertEquals(1, a.start().sent); assertArrayEquals(v(1), dav.files[there])
        assertEquals(1, b.start().got); assertArrayEquals(v(1), b.now)
        assertTrue(dav.files.keys.none { it.startsWith("/dav/Joey64/parts/") })
        // Nothing changed: a pass lists and reads no save again.
        b.sent(); dav.log.clear(); b.sent(); assertTrue(dav.log.toString(), dav.log.none { it.startsWith("GET") && it.endsWith(".srm") || it.startsWith("PUT") })
    }

    @Test fun onlyWhatWasThereIsReplaced() {
        val p = place()
        assertTrue(p.put(path, file(v(1)), got(v(1)), null))
        assertFalse(p.put(path, file(v(2)), got(v(2)), null)); assertArrayEquals(v(1), dav.files[there])
        assertFalse(p.put(path, file(v(3)), got(v(3)), got(v(2)))); assertArrayEquals(v(1), dav.files[there])
        assertTrue(p.put(path, file(v(3)), got(v(3)), got(v(1)))); assertArrayEquals(v(3), dav.files[there])
        assertFalse(p.remove(path, got(v(1)))); assertTrue(p.remove(path, got(v(3)))); assertNull(p.fetch(path, tmp.newFile()))
    }

    @Test fun anotherDevicesSaveBetweenLookAndRenameStays() {
        place().put(path, file(v(1)), got(v(1)), null)
        dav.before = { m, _ -> if (m == "MOVE") dav.set(there, v(9)) }
        assertFalse(place().put(path, file(v(2)), got(v(2)), got(v(1)))); assertArrayEquals(v(9), dav.files[there])
    }

    @Test fun aServerThatKnowsItselfByAnotherAddress() { dav.foreign = true; assertTrue(place().put(path, file(v(1)), got(v(1)), null)); assertArrayEquals(v(1), dav.files[there]) }

    @Test fun whatTheServerSaysIsNeverTakenForNoSave() {
        place().put(path, file(v(1)), got(v(1)), null)
        for (c in listOf(403, 429, 500, 502, 503, 301, 200)) {
            dav.say["PROPFIND"] = c; dav.say["GET"] = if (c == 200) 204 else c
            try { place().fetch(path, tmp.newFile()); fail("$c") } catch (e: PlaceOffline) { assertFalse("$c", c == 403 || c == 500) } catch (e: PlaceBroken) { assertTrue("$c", c == 403 || c == 500) }
            try { place().names(listOf("saves")); fail("$c") } catch (e: PlaceOffline) { }
        }
        // Not found, though it's listed.
        dav.say.clear(); dav.say["GET"] = 404
        try { place().fetch(path, tmp.newFile()); fail() } catch (e: PlaceBroken) { }
        // The whole folder is gone: that isn't an empty one.
        dav.say.clear(); dav.folders.clear(); dav.files.clear()
        try { place().fetch(path, tmp.newFile()); fail() } catch (e: PlaceOffline) { }
        try { place().put(path, file(v(1)), got(v(1)), null); fail() } catch (e: PlaceOffline) { }
    }

    @Test fun aFullServerAndAShortFileChangeNothing() {
        place().put(path, file(v(1)), got(v(1)), null)
        dav.say["PUT"] = 507
        try { place().put(path, file(v(2)), got(v(2)), got(v(1))); fail() } catch (e: PlaceBroken) { }
        dav.say.clear(); dav.before = { m, p -> if (m == "GET" && p.endsWith(".tmp")) dav.set(p, v(2).copyOf(1000)) }
        try { place().put(path, file(v(2)), got(v(2)), got(v(1))); fail() } catch (e: PlaceBroken) { }
        assertArrayEquals(v(1), dav.files[there])
        dav.before = { _, _ -> }; dav.set(there, v(1).copyOf(1000))
        val a = Dev("aaaa"); a.save(5)
        val seen = ArrayList<SyncAsk>(); a.games().atStart(srm, { q, _ -> seen += q; SyncAsk.Answer.Own }, SyncGames.Result())
        assertTrue(seen.single() is SyncAsk.Unread); assertArrayEquals(v(5), a.now)
    }

    @Test fun aServerThatTakesNoPartFiles() {
        for (c in listOf(400, 403)) {
            dav.noPart = c
            assertEquals(WebDavPlace.Answer.Fine, WebDavPlace.tryOut(dav.url, "sam", "app pass", "aaaa-try.tmp", tmp.newFolder()).answer)
            assertTrue(dav.files.isEmpty())
            assertTrue(place().put(path, file(v(1)), got(v(1)), null)); assertTrue(place().put(path, file(v(2)), got(v(2)), got(v(1))))
            assertArrayEquals(v(2), dav.files[there]); dav.files.clear()
        }
    }

    @Test fun aServerThatOnlyKnowsLocks() {
        dav.onlyLocks = true
        assertEquals(WebDavPlace.Answer.Fine, WebDavPlace.tryOut(dav.url, "sam", "app pass", "aaaa-try.tmp", tmp.newFolder()).answer)
        val a = Dev("aaaa"); val b = Dev("bbbb")
        a.save(1); a.start(); b.start()
        a.save(2); dav.log.clear(); val r = a.start()
        assertEquals(1, r.sent); assertEquals(0, r.failed); assertArrayEquals(v(2), dav.files[there])
        // The device's note and the save, each once.
        assertEquals(2, dav.log.count { it.startsWith("PUT") && "/parts/" in it })
        b.start(); assertArrayEquals(v(2), b.now)
        // Another device's save that lands between the look and the rename stays.
        var n = 0; dav.before = { m, _ -> if (m == "MOVE" && n++ == 0) dav.set(there, v(9)) }
        assertFalse(place().put(path, file(v(3)), got(v(3)), got(v(2)))); assertArrayEquals(v(9), dav.files[there])
    }

    @Test fun oneThatNeverGoesCounts() {
        val a = Dev("aaaa"); a.save(1); a.start(); a.save(2)
        dav.sayAt = { m, p -> if (m == "MOVE" && "/parts/" in p) 412 else null }
        val r = a.games().let { it.pass(it.allSaves()) }
        assertEquals(1, r.failed); assertFalse(r.whole); assertEquals(0, r.sent); assertArrayEquals(v(1), dav.files[there])
    }

    @Test fun aFileThatIsRefusedHoldsUpNoOther() {
        val a = Dev("aaaa"); a.save(1); a.start(); val b = Dev("bbbb")
        dav.set("/dav/Joey64/saves/A first.srm", v(5))
        for (c in listOf(403, 423, 500)) {
            dav.sayAt = { m, p -> if (m == "GET" && p.endsWith("A first.srm")) c else null }
            val d = Dev("d$c"); val r = d.games().let { it.pass(it.allSaves()) }
            assertEquals(1, r.failed); assertFalse(r.offline); assertEquals(1, r.got); assertArrayEquals(v(1), d.now)
        }
        for (c in listOf(429, 502, 503, 504)) {
            dav.sayAt = { m, p -> if (m == "GET" && p.endsWith("A first.srm")) c else null }
            assertTrue(b.games().let { it.pass(it.allSaves()) }.offline)
        }
    }

    @Test fun aFileThatCantBeReplacedHoldsUpNoOther() {
        for (c in listOf(403, 423, 500)) {
            dav.sayAt = { _, _ -> null }; dav.files.clear(); val a = Dev("a$c")
            File(a.root, "saves/A first.srm").let { it.parentFile!!.mkdirs(); it.writeBytes(v(5)) }; a.save(1); a.games().let { it.pass(it.allSaves()) }
            File(a.root, "saves/A first.srm").let { it.parentFile!!.mkdirs(); it.writeBytes(v(6)) }; a.save(2)
            dav.sayAt = { m, _ -> if (m == "MOVE" && "A first" in dav.to) c else null }
            val r = a.games().let { it.pass(it.allSaves()) }
            assertEquals("$c", 1, r.failed); assertFalse(r.offline); assertEquals(1, r.sent)
            assertArrayEquals(v(2), dav.files[there]); assertArrayEquals(v(5), dav.files["/dav/Joey64/saves/A first.srm"])
            dav.sayAt = { _, _ -> null }; assertEquals(1, a.games().let { it.pass(it.allSaves()) }.sent); assertArrayEquals(v(6), dav.files["/dav/Joey64/saves/A first.srm"])
        }
        // One that refuses whatever goes up is asked for the note and the first save, and that was it.
        dav.files.clear(); val b = Dev("bbbb"); File(b.root, "saves/A first.srm").let { it.parentFile!!.mkdirs(); it.writeBytes(v(7)) }; b.save(3); dav.sayAt = { m, _ -> if (m == "PUT") 403 else null }; dav.log.clear()
        assertTrue(b.games().let { it.pass(it.allSaves()) }.offline); assertTrue(dav.log.toString(), dav.log.count { it.startsWith("PUT") } <= 2)
    }

    @Test fun aSignInTriedDuringAPassLeavesItsFileAlone() {
        place().put(path, file(v(1)), got(v(1)), null)
        var tried = false
        dav.before = { m, _ -> if (m == "MOVE" && !tried) { tried = true; dav.files.keys.filter { "/parts/" in it }.let { assertEquals(listOf("/dav/Joey64/parts/aaaa.tmp"), it) }
            dav.set("/dav/Joey64/parts/aaaa-try.tmp", "Joey64".toByteArray()) } }
        assertTrue(place().put(path, file(v(2)), got(v(2)), got(v(1)))); assertArrayEquals(v(2), dav.files[there])
    }

    @Test fun aWrongPasswordIsToldApart() {
        try { place(password = "old").fetch(path, tmp.newFile()); fail() } catch (e: PlaceDenied) { assertFalse(e.toString().contains("127.0.0.1")) }
        fun t(typed: String, pw: String = "app pass") = WebDavPlace.tryOut(typed, "sam", pw, "aaaa-try.tmp", tmp.newFolder()).answer
        assertEquals(WebDavPlace.Answer.Fine, t(dav.url)); assertTrue(dav.files.isEmpty())
        assertEquals(WebDavPlace.Answer.Denied, t(dav.url, "x")); assertEquals(WebDavPlace.Answer.NotThere, t(dav.url + "nope"))
        assertEquals(WebDavPlace.Answer.NotSecure, t("http://203.0.113.5/dav")); assertEquals(WebDavPlace.Answer.NoAddress, t("https://"))
        dav.say["PUT"] = 403; assertEquals(WebDavPlace.Answer.CantWrite, t(dav.url)); dav.say.clear()
        dav.say["MOVE"] = 405; assertEquals(WebDavPlace.Answer.CantWrite, t(dav.url)); dav.say.clear()
        dav.say["PROPFIND"] = 405; assertEquals(WebDavPlace.Answer.NotThere, t(dav.url)); dav.say.clear()
        dav.gone = true; assertEquals(WebDavPlace.Answer.Unreachable, t(dav.url))
        assertEquals("https://cloud.example.com/dav", WebDavPlace.address(" cloud.example.com/dav?x=1#y ").toString())
    }

    /** The connection goes at every single request there is, in each way it can, and comes back. No save of either device is gone, and both end up with the last. */
    @Test fun cutOffAtEveryRequest() {
        for (plain in listOf(false, true)) for (cut in FakeServer.Cut.entries) {
            var at = 0
            while (true) {
                dav.files.clear(); dav.folders.retainAll { it == "/dav" }; dav.back(); dav.plain = plain
                val a = Dev("aaaa"); val b = Dev("bbbb")
                a.save(1); a.start(); b.start(); assertArrayEquals(v(1), b.now)
                b.save(2); dav.back(); dav.cut = cut; dav.cutAt = at
                b.sent(); a.start(SyncAsk.Answer.Other); a.save(3); a.sent()
                val cutOff = dav.gone; dav.back()
                fun kept(where: String) { val all = a.all() + b.all() + dav.files.values.map { sha(it) }; for (s in a.had + b.had) if (s != sha(v(1))) assertTrue("$where: $cut at $at, plain $plain", s in all) }
                kept("right after")
                repeat(3) { a.start(); b.start() }
                kept("at the end")
                assertArrayEquals("$cut at $at, plain $plain", a.now, b.now); assertArrayEquals(a.now, dav.files[there])
                assertTrue(dav.files.keys.none { it.startsWith("/dav/Joey64/saves/") && it != there })
                if (!cutOff) break
                at++
            }
            assertTrue("$at", at > 15)
        }
    }

    @Test fun stoppedFromOutside() {
        val p = place(); p.stop()
        try { p.names(listOf("saves")); fail() } catch (e: PlaceOffline) { }
        assertTrue(dav.log.isEmpty())
    }
}
