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

/** What holds for a save at any online service. */
internal abstract class OnlinePlaceTest<F : FakeOnline>(protected val s: F) {
    @get:Rule val tmp = TemporaryFolder()
    @After fun end() { s.hangs = false; s.close() }
    protected val srm = "Zelda & Link 100% (Europe) é#1's + b.srm"
    protected val there = "saves/$srm"
    protected val path = listOf("saves", srm)
    protected fun v(n: Int, size: Int = 296960) = ByteArray(size).also { b -> Random(n.toLong()).nextBytes(b) }
    private fun sha(b: ByteArray) = FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b))
    protected var kept = "refresh-0"; protected var clock = 1_000_000L
    protected fun account() = OnlineAccount(s.service, kept, { clock }) { kept = it }
    protected open fun place(account: OnlineAccount = account(), quick: Boolean = false, id: String = "aaaa") = s.place(account, ServerCalls(quick), File(tmp.root, "t-$id"))
    protected fun file(b: ByteArray) = tmp.newFile().also { it.writeBytes(b) }
    protected fun got(b: ByteArray) = Got(sha(b), SaveCheck.Sum.of(b), 0L)
    protected fun offline(what: String = "", run: () -> Unit) { try { run(); fail("$what: an answer") } catch (e: PlaceOffline) { assertFalse(what, e is PlaceDenied) } }
    protected fun broken(run: () -> Unit) { try { run(); fail() } catch (e: PlaceBroken) { } }

    protected inner class Dev(val name: String) {
        val root = tmp.newFolder(); val data = DirSpace(root); val book = File(tmp.newFolder(), "b.json"); val had = LinkedHashSet<String>(); val account = account()
        fun games(quick: Boolean = false) = place(account, quick, name).let { p -> SyncGames(data, p, SyncBook(book), File(tmp.root, "t-$name"), DeviceNotes(p, File(tmp.root, "t-$name"), name, name)) }
        fun save(n: Int) { File(root, "saves/$srm").let { it.parentFile!!.mkdirs(); it.writeBytes(v(n)) }; had += sha(v(n)) }
        fun start(a: SyncAsk.Answer = SyncAsk.Answer.Own) = SyncGames.Result().also { r -> try { games().atStart(srm, { _, _ -> a }, r) } catch (e: PlaceOffline) { r.offline = true } catch (e: java.io.IOException) { r.failed++ } }
        fun sent() { try { games().let { g -> g.pass(g.allSaves(), sendOnly = true) } } catch (_: PlaceOffline) { } }
        val now get() = File(root, "saves/$srm").takeIf { it.isFile }?.readBytes()
        fun all() = File(root, "saves").listFiles().orEmpty().filter { it.isFile }.map { sha(it.readBytes()) } + File(root, "backups").listFiles().orEmpty().filter { it.name.endsWith(".srm") }.map { sha(it.readBytes()) }
    }

    @Test fun aSaveGoesAndComesWithANameFullOfMarks() {
        val a = Dev("aaaa"); val b = Dev("bbbb")
        a.save(1); assertEquals(1, a.start().sent); assertArrayEquals(v(1), s.files()[there])
        assertEquals(1, b.start().got); assertArrayEquals(v(1), b.now)
        // Nothing changed: a pass lists and moves no save again.
        b.sent(); s.log.clear(); b.sent(); assertTrue(s.log.toString(), s.log.none { it.contains(".srm") || it.startsWith(s.sends) || it.startsWith(s.gets) })
    }

    @Test fun onlyWhatWasThereIsReplaced() {
        val p = place()
        assertNull(p.fetch(path, tmp.newFile())); assertTrue(p.names(listOf("saves")).isEmpty())
        assertTrue(p.put(path, file(v(1)), got(v(1)), null))
        assertFalse(p.put(path, file(v(2)), got(v(2)), null)); assertArrayEquals(v(1), s.files()[there])
        assertFalse(p.put(path, file(v(3)), got(v(3)), got(v(2)))); assertArrayEquals(v(1), s.files()[there])
        val before = p.marks(listOf("saves"))
        assertTrue(p.put(path, file(v(3)), got(v(3)), got(v(1)))); assertArrayEquals(v(3), s.files()[there])
        assertEquals(setOf(srm), before.keys); assertNotEquals(before, p.marks(listOf("saves")))
        val to = tmp.newFile(); val g = p.fetch(path, to)!!; assertArrayEquals(v(3), to.readBytes()); assertEquals(p.marks(listOf("saves"))[srm], g.tag); assertEquals(SaveCheck.Sum.of(v(3)), g.sum)
        assertFalse(p.remove(path, got(v(1)))); assertTrue(p.remove(path, got(v(3)))); assertNull(p.fetch(path, tmp.newFile())); assertTrue(s.files().isEmpty())
    }

    @Test fun anotherDevicesSaveInBetweenStays() {
        place().put(path, file(v(1)), got(v(1)), null)
        // After the look and before the bytes are there; then with nothing there before.
        s.before = { m, p -> if ("$m $p".startsWith(s.sends)) { s.before = { _, _ -> }; s.set(there, v(9)) } }
        assertFalse(place().put(path, file(v(2)), got(v(2)), got(v(1)))); assertArrayEquals(v(9), s.files()[there])
        s.clear(); s.before = { m, p -> if ("$m $p".startsWith(s.sends)) { s.before = { _, _ -> }; s.set(there, v(9)) } }
        assertFalse(place().put(path, file(v(2)), got(v(2)), null)); assertArrayEquals(v(9), s.files()[there])
    }

    @Test fun aLongSaveAndAShortOne() {
        for (size in listOf(512, 2048, (1 shl 20) + 7, 23_000_001)) {
            val p = listOf("states", "x$size.state"); val b = v(size, size)
            assertTrue(place().put(p, file(b), got(b), null)); val to = tmp.newFile(); assertEquals(got(b).sha, place().fetch(p, to)!!.sha); assertArrayEquals(b, to.readBytes())
        }
        val deep = listOf("states", "pictures", "x.png"); val b = v(4, 900)
        assertTrue(place().put(deep, file(b), got(b), null)); assertEquals(listOf("x.png"), place().names(deep.dropLast(1)))
    }

    @Test fun theKeysEndAndComeAgain() {
        s.turns = true
        val p = place(); assertTrue(p.put(path, file(v(1)), got(v(1)), null)); assertEquals(1, s.asked.size); assertEquals("refresh-1", kept)
        // By the clock, and before its time.
        clock += 3600_000; p.names(listOf("saves")); assertEquals("refresh-2", kept)
        s.key = "other"; p.names(listOf("saves")); assertEquals("refresh-3", kept)
        // A service that isn't well doesn't end the sign-in.
        s.key = "other"
        for (c in listOf(500 to "", 503 to "{}", 429 to "{}", 400 to "{\"error\":\"temporarily_unavailable\"}", 400 to "{\"error\":\"invalid_client\"}", 200 to "<html>")) { s.say["POST /token"] = c; offline("$c") { p.names(listOf("saves")) }; assertFalse(p.denied) }
        s.say.clear(); assertEquals(listOf(srm), p.names(listOf("saves")))
        s.key = "other"; s.refused = true
        try { p.names(listOf("saves")); fail() } catch (e: PlaceDenied) { assertFalse(e.toString().contains("127.0.0.1") || e.toString().contains("refresh-")) }
        assertTrue(p.denied)
    }

    @Test fun aStartWaitsAMomentAtMost() {
        val a = Dev("aaaa"); a.save(1); a.start(); a.save(3)
        for (from in 0..3) {
            a.account.drop("key-1"); val at = s.count + from; s.before = { _, _ -> if (s.count > at) s.hangs = true }
            val r = SyncGames.Result(); val t = System.nanoTime()
            try { a.games(quick = true).atStart(srm, { q, _ -> fail("asked $q"); SyncAsk.Answer.Back }, r) } catch (_: PlaceOffline) { r.offline = true }
            val ms = (System.nanoTime() - t) / 1_000_000; assertTrue("$ms ms", ms < 3_700); assertTrue(r.offline); assertArrayEquals(v(3), a.now)
            s.before = { _, _ -> }; s.hangs = false
        }
        a.start(); assertArrayEquals(v(3), s.files()[there])
    }

    /** The connection goes at every single request there is, in each way it can, and comes back. No save of either device is gone, and both end up with the last. */
    @Test fun cutOffAtEveryRequest() {
        for (cut in FakeServer.Cut.entries) {
            var at = 0
            while (true) {
                s.clear(); s.back()
                val a = Dev("aaaa"); val b = Dev("bbbb")
                a.save(1); a.start(); b.start(); assertArrayEquals(v(1), b.now)
                b.save(2); s.back(); s.cut = cut; s.cutAt = at
                b.sent(); a.start(SyncAsk.Answer.Other); a.save(3); a.sent()
                val cutOff = s.gone; s.back()
                fun kept(where: String) { val all = a.all() + b.all() + s.files().values.map { sha(it) }; for (x in a.had + b.had) if (x != sha(v(1))) assertTrue("$where: $cut at $at", x in all) }
                kept("right after")
                repeat(3) { a.start(); b.start() }
                kept("at the end")
                assertArrayEquals("$cut at $at", a.now, b.now); assertArrayEquals("$cut at $at", a.now, s.files()[there])
                assertEquals("$cut at $at", setOf(there), s.files().keys.filter { it.startsWith("saves/") }.toSet())
                if (!cutOff) break
                at++
            }
            assertTrue("$at", at > 15)
        }
    }

    @Test fun stoppedFromOutside() { val p = place(); p.stop(); offline { p.names(listOf("saves")) }; assertTrue(s.log.isEmpty()) }
}

internal class OneDrivePlaceTest : OnlinePlaceTest<FakeGraph>(FakeGraph()) {
    @Test fun theSignInStaysAtTheService() { place().put(path, file(v(1)), got(v(1)), null); place().fetch(path, tmp.newFile()); assertFalse(s.told); assertTrue(s.log.any { it.startsWith("GET /down/") }) }

    @Test fun whatTheServiceSaysIsNeverTakenForNoSave() {
        place().put(path, file(v(1)), got(v(1)), null)
        for (c in listOf(403, 404, 429, 500, 503, 301, 204)) { s.say["GET /api/"] = c to ""; offline("$c") { place().fetch(path, tmp.newFile()) }; offline("$c") { place().names(listOf("saves")) } }
        // Not found in its own words, while its folder can't be read either.
        s.say.clear(); s.say["GET /api/"] = 404 to "{\"error\":{\"code\":\"itemNotFound\"}}"
        offline { place().fetch(path, tmp.newFile()) }; offline { place().names(listOf("saves")) }; offline { place().put(path, file(v(2)), got(v(2)), null) }
        // Listed, but its contents are gone, or half of them come.
        s.say.clear(); s.say["GET /down/"] = 404 to ""; offline { place().fetch(path, tmp.newFile()) }
        s.say.clear(); assertArrayEquals(v(1), s.files()[there])
    }

    @Test fun aListInManyPages() { for (i in 1..7) s.set("saves/$i.srm", v(i, 2048)); s.page = 3; assertEquals((1..7).map { "$it.srm" }, place().names(listOf("saves")).sorted())
        s.say["GET /api/me/drive/special/approot:/saves:/children"] = 200 to "{\"value\":[],\"@odata.nextLink\":\"https://elsewhere.example.com/x\"}"; offline { place().names(listOf("saves")) } }

    @Test fun aFullOneChangesNothingAndKeepsNothingOpen() { place().put(path, file(v(1)), got(v(1)), null); s.room = 1000; broken { place().put(path, file(v(2)), got(v(2)), got(v(1))) }; assertArrayEquals(v(1), s.files()[there]); assertEquals(0, s.open) }

    @Test fun anotherSpellingIsAnotherGame() { s.set("saves/GAME.srm", v(1)); broken { place().fetch(listOf("saves", "Game.srm"), tmp.newFile()) }; broken { place().put(listOf("saves", "Game.srm"), file(v(2)), got(v(2)), null) }; assertArrayEquals(v(1), s.files()["saves/GAME.srm"]) }
}

class DeviceSignInTest {
    private val s = FakeGraph(); private var clock = 0L
    @After fun end() = s.close()
    private fun start() = DeviceSignIn.start(s.service, now = { clock })

    @Test fun aCodeThatIsTyped() {
        s.pending = 2; val d = start()
        assertEquals("K7QF2MNP", d.code); assertEquals("https://www.example.com/link", d.page); assertEquals(900L, d.lasts); assertEquals(5_000L, d.wait)
        assertEquals(DeviceSignIn.Step.Waiting, d.look())
        s.say["POST /token"] = 400 to "{\"error\":\"slow_down\"}"; assertEquals(DeviceSignIn.Step.Waiting, d.look()); assertEquals(10_000L, d.wait)
        s.say["POST /token"] = 503 to ""; assertEquals(DeviceSignIn.Step.Waiting, d.look()); s.say.clear()
        assertEquals(DeviceSignIn.Step.Waiting, d.look()); assertEquals(DeviceSignIn.Step.Signed, d.look())
        assertEquals(listOf("refresh-0", "who-1", "sam@example.com"), d.signed!!.let { listOf(it.refresh, it.who, it.name) })
    }

    @Test fun aCodeThatIsNot() {
        s.ends = "authorization_declined"; assertEquals(DeviceSignIn.Step.Refused, start().look())
        s.ends = "expired_token"; assertEquals(DeviceSignIn.Step.Late, start().look())
        s.ends = null; val d = start(); clock = 900_000; assertEquals(DeviceSignIn.Step.Late, d.look()); assertNull(d.signed)
        s.say["POST /sign"] = 200 to "{\"device_code\":\"d\",\"user_code\":\"x\",\"verification_uri\":\"javascript:1\"}"
        try { start(); fail() } catch (_: PlaceOffline) { }
    }

    /** A build without the ids offers none. */
    @Test fun hiddenUntilThereAreIds() { for (k in OnlineService.Kind.entries) if (OnlineService.of(k).id.isEmpty()) assertTrue(OnlineService.all().none { it.kind == k }) }
}

internal class DropboxPlaceTest : OnlinePlaceTest<FakeDropbox>(FakeDropbox()) {
    @Test fun whatTheServiceSaysIsNeverTakenForNoSave() {
        place().put(path, file(v(1)), got(v(1)), null)
        for (c in listOf(403, 404, 409, 429, 500, 503, 301, 204)) { s.say["POST /api/files/"] = c to "{}"; offline("$c") { place().fetch(path, tmp.newFile()) }; offline("$c") { place().names(listOf("saves")) } }
        val no = 409 to "{\"error\":{\".tag\":\"path\",\"path\":{\".tag\":\"not_found\"}}}"
        // Not found in its own words, while its folder can't be read either.
        s.say.clear(); s.say["POST /api/files/"] = no
        offline { place().fetch(path, tmp.newFile()) }; offline { place().names(listOf("saves")) }; offline { place().put(path, file(v(2)), got(v(2)), null) }
        // There a moment ago, but its contents are gone.
        s.say.clear(); s.say["POST /files/files/download"] = no; broken { place().fetch(path, tmp.newFile()) }
        s.say.clear(); assertArrayEquals(v(1), s.files()[there])
    }

    @Test fun aListInManyPages() {
        for (i in 1..7) s.set("saves/$i.srm", v(i, 2048)); s.page = 3; assertEquals((1..7).map { "$it.srm" }, place().names(listOf("saves")).sorted())
        s.say["POST /api/files/list_folder/continue"] = 409 to "{\"error\":{\".tag\":\"reset\"}}"; offline { place().names(listOf("saves")) }
    }

    @Test fun aFullOneChangesNothing() { place().put(path, file(v(1)), got(v(1)), null); s.room = 1000; broken { place().put(path, file(v(2)), got(v(2)), got(v(1))) }; assertArrayEquals(v(1), s.files()[there]) }

    @Test fun anotherSpellingIsAnotherGame() { s.set("saves/GAME.srm", v(1)); broken { place().fetch(listOf("saves", "Game.srm"), tmp.newFile()) }; broken { place().put(listOf("saves", "Game.srm"), file(v(2)), got(v(2)), null) }; assertArrayEquals(v(1), s.files()["saves/GAME.srm"]) }

    /** As in Dropbox's own description of its sum: pieces of 4 MiB. */
    @Test fun itsSum() { val one = java.security.MessageDigest.getInstance("SHA-256").digest(ByteArray(0)); assertEquals(FolderPlace.hex(one), DropboxPlace.hash(file(ByteArray(0)))) }
}

class LinkSignInTest {
    private val s = FakeDropbox()
    @After fun end() = s.close()

    @Test fun thePageComesBack() {
        val l = LinkSignIn(s.service); val p = l.page(comesBack = true); s.opened = p
        assertEquals("db-joey64-test://2/token", l.back); assertEquals(l.back, p.queryParameter("redirect_uri")); assertEquals("offline", p.queryParameter("token_access_type")); assertFalse(p.toString().contains(l.verifier))
        val good = "${l.back}?state=${l.state}&code=good"
        assertEquals("good", l.code(good))
        // Another sign-in's, a refusal, another address.
        for (bad in listOf("${l.back}?code=good", "${l.back}?state=x&code=good", "${l.back}?state=${l.state}&error=access_denied", "https://2/token?state=${l.state}&code=good", "", l.back)) assertNull(bad, l.code(bad))
        assertEquals(listOf("refresh-0", "dbid:1", "sam@example.com"), l.turnIn("good", comesBack = true)!!.let { listOf(it.refresh, it.who, it.name) })
        // Seen by another app, the code alone is worth nothing.
        assertNull(LinkSignIn(s.service).turnIn("good", comesBack = true))
    }

    @Test fun aCodeThatIsPasted() {
        val l = LinkSignIn(s.service); s.opened = l.page(comesBack = false); assertNull(s.opened!!.queryParameter("redirect_uri"))
        assertNotNull("fits a square", com.joeysretro.joey64.launcher.components.QrCode.of(LinkSignIn(OnlineService.of(OnlineService.Kind.Dropbox).let { OnlineService(it.kind, "abcdefghij12345", null, "", it.sign, it.token, it.api, it.files) }).page(comesBack = false).toString()))
        assertNull(l.turnIn("other", comesBack = false)); assertEquals("refresh-0", l.turnIn(" good\n", comesBack = false)!!.refresh)
        s.say["POST /token"] = 503 to ""; try { l.turnIn("good", comesBack = false); fail() } catch (_: PlaceOffline) { }
    }
}

internal class GoogleDrivePlaceTest : OnlinePlaceTest<FakeDrive>(FakeDrive()) {
    private val saves = listOf("saves")
    @Test fun aCodeThatIsTyped() { val d = DeviceSignIn.start(s.service); assertEquals(DeviceSignIn.Step.Signed, d.look()); assertEquals(listOf("refresh-0", "p-1", "sam@example.com"), d.signed!!.let { listOf(it.refresh, it.who, it.name) }); assertEquals(listOf("test"), s.asked.mapNotNull { it["client_secret"] }) }

    @Test fun whatTheServiceSaysIsNeverTakenForNoSave() {
        place().put(path, file(v(1)), got(v(1)), null)
        for (c in listOf(403, 404, 429, 500, 503, 301, 204)) { s.say["GET /api/files"] = c to "{}"; offline("$c") { place().fetch(path, tmp.newFile()) }; offline("$c") { place().names(saves) } }
        s.say.clear(); s.whole = false; offline { place().fetch(path, tmp.newFile()) }; offline { place().put(path, file(v(2)), got(v(2)), null) }
        s.whole = true; assertArrayEquals(v(1), s.files()[there])
    }

    @Test fun aListInManyPages() { for (i in 1..7) s.set("saves/$i.srm", v(i, 2048)); s.page = 3; assertEquals((1..7).map { "$it.srm" }, place().names(saves).sorted()) }

    @Test fun aFullOneChangesNothing() { place().put(path, file(v(1)), got(v(1)), null); s.room = 1000; broken { place().put(path, file(v(2)), got(v(2)), got(v(1))) }; assertArrayEquals(v(1), s.files()[there]); assertEquals(1, s.twice(there)) }

    /** Two devices that made the folders at once: both read both, and write in the older. */
    @Test fun twoFoldersOfOneName() {
        val a = s.add("Joey64", "ROOT", null, null); val b = s.add("Joey64", "ROOT", null, null); val sa = s.add("saves", a.id, null, null); val sb = s.add("saves", b.id, null, null)
        s.add("A.srm", sa.id, v(1), null); s.add("B.srm", sb.id, v(2), null)
        assertEquals(listOf("A.srm", "B.srm"), place().names(saves).sorted())
        assertTrue(place().put(path, file(v(3)), got(v(3)), null)); assertEquals(sa.id, s.items.last().parent)
    }

    /** Two saves made after the same one: the older is the save, the other is asked about, and neither goes. */
    @Test fun twoAfterTheSameOne() {
        s.set(there, v(1)); s.set(there, v(2), over = v(1)); s.set(there, v(3), over = v(1))
        val names = place().names(saves); assertEquals(2, names.size); assertTrue(srm in names)
        val other = names.first { it != srm }; assertEquals(srm, SyncRules.clashOf(other))
        val to = tmp.newFile(); place().fetch(path, to); assertArrayEquals(v(2), to.readBytes())
        val g = place().fetch(listOf("saves", other), to)!!; assertArrayEquals(v(3), to.readBytes())
        assertTrue(place().remove(listOf("saves", other), g)); assertEquals(listOf(srm), place().names(saves))
        place().fetch(path, to); assertArrayEquals(v(2), to.readBytes())
    }

    /** A replaced one that never reached the bin: gone for everyone, in the bin at its own device's next pass, and never back. */
    @Test fun whatWasReplacedStaysGone() {
        place().put(path, file(v(1)), got(v(1)), null); s.say["PATCH /api/files/"] = 503 to ""
        assertTrue(place().put(path, file(v(2)), got(v(2)), got(v(1)))); assertTrue(place().put(path, file(v(3)), got(v(3)), got(v(2)))); assertEquals(3, s.twice(there))
        assertEquals(listOf(srm), place().names(saves)); val to = tmp.newFile(); place().fetch(path, to); assertArrayEquals(v(3), to.readBytes())
        s.say.clear(); place(id = "bbbb").sweep(); assertEquals(3, s.twice(there))
        place().sweep(); assertEquals(1, s.twice(there)); place().fetch(path, to); assertArrayEquals(v(3), to.readBytes())
        // Back to what it was once: the same bytes as one long ago.
        assertTrue(place().put(path, file(v(1)), got(v(1)), got(v(3)))); place().fetch(path, to); assertArrayEquals(v(1), to.readBytes())
        s.say["PATCH /api/files/"] = 503 to ""; assertTrue(place().put(path, file(v(3)), got(v(3)), got(v(1)))); s.say.clear()
        assertTrue(place().remove(path, got(v(3)))); assertNull(place().fetch(path, tmp.newFile()))
    }

    @Test fun smallAndCapitalLettersAreTwoGames() { s.set("saves/GAME.srm", v(1)); assertNull(place().fetch(listOf("saves", "Game.srm"), tmp.newFile())); assertTrue(place().put(listOf("saves", "Game.srm"), file(v(2)), got(v(2)), null)); assertArrayEquals(v(1), s.files()["saves/GAME.srm"]); assertEquals(2, place().names(saves).size) }
}
