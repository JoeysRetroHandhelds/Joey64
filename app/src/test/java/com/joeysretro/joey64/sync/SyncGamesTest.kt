package com.joeysretro.joey64.sync

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.SubSpace
import com.joeysretro.joey64.saves.SavePictures
import com.joeysretro.joey64.states.ReplacedStates
import com.joeysretro.joey64.states.StateLabels
import com.joeysretro.joey64.states.StateSlots
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Random

class SyncGamesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val game = "Super Mario 64 (USA)"
    private val srm = "$game.srm"
    private fun v(n: Int) = ByteArray(296960).also { b -> Random(n.toLong()).nextBytes(b) }
    private fun sha(b: ByteArray) = FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b))
    private fun state(n: Int): ByteArray = com.joeysretro.joey64.states.StateFormat.wrap("M64+SAVE".toByteArray() + v(n).copyOf(5000))

    private inner class Dev(val name: String, val root: File, val shared: File) {
        val data = DirSpace(root); val book = File(tmp.newFolder(), "b.json")
        var offline = false; var broken = false
        var gone = emptySet<String>(); val deletes = Deletes({ gone }, { gone = it })
        val there get() = FolderPlace(SubSpace(DirSpace(shared), listOf("Joey64"))) { true }
        val asked = ArrayList<SyncAsk>()
        var onFetch: (List<String>) -> Unit = { }
        var autos = com.joeysretro.joey64.states.StateSlots.AUTO_MAX
        fun states(sendOnly: Boolean = false) = games().let { g -> g.pass(g.allStates(), sendOnly = sendOnly) }
        fun label(slot: Int, name: String, pinned: Boolean) = assertTrue(StateLabels.write(data, game, slot, File(root, "states/" + StateSlots.fileName(game, slot)).length(), StateLabels.Label(name, pinned)))
        fun labelOf(slot: Int) = StateLabels.read(data, game, slot, 0)
        fun games(): SyncGames {
            val p = there
            val place = object : SyncPlace by p { override fun fetch(path: List<String>, to: File): Got? = also { onFetch(path) }.let {
                if (offline) throw PlaceOffline("no") else if (broken) throw PlaceBroken("no") else p.fetch(path, to) } }
            val t = File(tmp.root, "t-$name")
            return SyncGames(data, place, SyncBook(book), t, DeviceNotes(place, t, name, name.take(4)), deletes = deletes, of = "here", autos = autos)
        }
        fun write(p: String, b: ByteArray) = File(root, p).let { it.parentFile!!.mkdirs(); it.writeBytes(b) }
        fun read(p: String) = File(root, p).takeIf { it.isFile }?.readBytes()
        fun save(n: Int, picture: Boolean = true) { write("saves/$srm", v(n)); if (picture) SavePictures.keep(data, srm, byteArrayOf(9, n.toByte())) }
        fun start(vararg answers: SyncAsk.Answer): Pair<Boolean, SyncGames.Result> {
            val r = SyncGames.Result(); val left = answers.toMutableList(); asked.clear()
            return games().atStart(srm, { q, _ -> asked += q; left.removeAt(0) }, r) to r
        }
        val now get() = read("saves/$srm")
        fun kept() = File(root, "backups").list().orEmpty().filter { it.endsWith(" kept.srm") }
    }
    private fun two(): Pair<Dev, Dev> { val s = tmp.newFolder(); return Dev("Odin 2 Portal", tmp.newFolder(), s) to Dev("Pocket 5", tmp.newFolder(), s) }

    @Test fun theQuestionHasBothPicturesAndTheDevicesName() {
        val (a, b) = two()
        a.save(1); a.start(); b.start()
        assertArrayEquals(v(1), b.now); assertArrayEquals(byteArrayOf(9, 1), SavePictures.find(b.data, srm)); assertTrue(b.asked.isEmpty())
        a.save(2); b.save(3); a.start()
        assertTrue(b.start(SyncAsk.Answer.Other).first)
        val q = b.asked.single() as SyncAsk.Two
        assertEquals("Odin 2 Portal", q.other.device)
        assertArrayEquals(byteArrayOf(9, 3), q.picture); assertArrayEquals(byteArrayOf(9, 2), q.otherPicture)
        assertArrayEquals(v(2), b.now); assertArrayEquals(byteArrayOf(9, 2), SavePictures.find(b.data, srm))
        // The one that wasn't picked is in the backups, and its picture is still the one it has when it's put back.
        assertTrue(b.kept().any { b.read("backups/$it").contentEquals(v(3)) })
        assertArrayEquals(byteArrayOf(9, 3), SavePictures.of(b.data, srm, sha(v(3))))
    }

    /** The synced folder itself picked as data folder: both sides are the same files. */
    @Test fun theSameFolderOnBothSidesLosesNothing() {
        val s = tmp.newFolder(); val a = Dev("A", File(s, "Joey64").also { it.mkdirs() }, s); val b = Dev("B", tmp.newFolder(), s)
        a.save(1); assertTrue(a.start().first); assertArrayEquals(v(1), a.now); b.start(); assertArrayEquals(v(1), b.now)
        a.save(2); a.start(); b.start(); assertArrayEquals(v(2), a.now); assertArrayEquals(v(2), b.now)
        b.save(3); b.start(); assertTrue(a.start().first); assertArrayEquals(v(3), a.now)
        a.save(4); b.save(5); assertTrue(b.start(SyncAsk.Answer.Own).first)
        assertArrayEquals(v(5), a.now); assertTrue(b.kept().any { b.read("backups/$it").contentEquals(v(4)) })
        a.start(); assertArrayEquals(v(5), a.now); assertTrue(a.asked.isEmpty())
    }

    @Test fun backLeavesEverythingAsItWas() {
        val (a, b) = two()
        a.save(1); a.start(); b.save(2)
        assertFalse(b.start(SyncAsk.Answer.Back).first)
        assertArrayEquals(v(2), b.now); assertArrayEquals(v(1), File(a.shared, "Joey64/saves/$srm").readBytes()); assertTrue(b.kept().isEmpty())
        // Without a picture the question has none.
        assertTrue(b.start(SyncAsk.Answer.Own).first)
    }

    @Test fun noConnectionAsksNothingAndAnErrorAsks() {
        val (a, _) = two()
        a.save(1); a.start(); a.save(2); a.offline = true
        val (on, r) = a.start(); assertTrue(on); assertTrue(r.offline); assertTrue(a.asked.isEmpty()); assertArrayEquals(v(2), a.now)
        a.offline = false; a.broken = true
        assertTrue(a.start(SyncAsk.Answer.Again, SyncAsk.Answer.Own).first); assertEquals(2, a.asked.size); assertTrue(a.asked.all { it is SyncAsk.Unread })
        assertArrayEquals(v(2), a.now)
        a.broken = false; a.start(); assertArrayEquals(v(2), File(a.shared, "Joey64/saves/$srm").readBytes())
    }

    @Test fun aSaveOnItsWayEndsTheWaitByItself() {
        val (a, b) = two()
        a.save(1); a.start(); b.start(); a.save(2); a.start()
        val f = File(a.shared, "Joey64/saves/$srm"); f.writeBytes(v(1))
        var q: SyncAsk? = null
        assertTrue(b.games().atStart(srm, { ask, changed -> q = ask; assertFalse(changed()); f.writeBytes(v(2)); assertTrue(changed()); SyncAsk.Answer.Again }, SyncGames.Result()))
        assertTrue(q is SyncAsk.Coming); assertArrayEquals(v(2), b.now)
    }

    @Test fun aHalfFileIsStillOnItsWayAndGoesOnOnceItsWhole() {
        val (a, b) = two()
        a.save(1); a.start(); b.start(); a.save(2); a.start()
        val f = File(a.shared, "Joey64/saves/$srm"); f.writeBytes(v(1))
        var q: SyncAsk? = null
        assertTrue(b.games().atStart(srm, { ask, changed -> q = ask; f.writeBytes(v(2).copyOf(5000)); assertFalse(changed()); f.writeBytes(v(2)); assertTrue(changed()); SyncAsk.Answer.Again }, SyncGames.Result()))
        assertTrue(q is SyncAsk.Coming); assertArrayEquals(v(2), b.now)
        // Half from the first look on.
        a.save(3); a.start(); f.writeBytes(v(3).copyOf(5000))
        assertTrue(b.games().atStart(srm, { ask, changed -> q = ask; assertFalse(changed()); f.writeBytes(v(3)); assertTrue(changed()); SyncAsk.Answer.Again }, SyncGames.Result()))
        assertTrue(q is SyncAsk.Unread); assertArrayEquals(v(3), b.now)
    }

    @Test fun theChoiceTakesItsClashCopyAlong() {
        for (own in listOf(true, false)) {
            val (a, b) = two()
            a.save(1); a.start(); b.start(); a.save(2); b.save(3); a.start()
            val dir = File(a.shared, "Joey64/saves"); val clash = File(dir, "$game.sync-conflict-20261231-101112-ABCDEFG.srm"); val other = File(dir, "$game.sync-conflict-20261231-101113-ABCDEFG.srm")
            clash.writeBytes(v(3)); other.writeBytes(v(9))
            b.start(if (own) SyncAsk.Answer.Own else SyncAsk.Answer.Other, SyncAsk.Answer.Own)
            assertFalse(clash.exists()); assertArrayEquals(v(if (own) 3 else 2), b.now)
            assertTrue(b.kept().any { File(b.root, "backups/$it").readBytes().contentEquals(v(if (own) 2 else 3)) })
        }
    }

    @Test fun aPassDoesEverythingButTheChoices() {
        val (a, b) = two()
        a.save(1); a.write("saves/Banjo.srm", v(5)); a.write("saves/transferpak/Red.srm", v(6).copyOf(32768)); a.write("states/$game.state.auto", state(1)); a.write("states/$game.state.auto.png", byteArrayOf(1))
        b.save(2); b.write("saves/Zelda.srm", v(7))
        fun all(d: Dev) = d.games().let { g -> g.pass(g.allSaves()).also { r -> g.pass(g.allStates(), r) } }
        assertTrue(a.games().unsent(true) == 4)
        val r = all(a); assertEquals(4, r.sent); assertTrue(r.whole); assertEquals(0, a.games().unsent(true))
        val s = all(b); assertEquals(1, s.asks); assertEquals(1, s.sent); assertEquals(3, s.got)
        assertArrayEquals(v(2), b.now); assertArrayEquals(v(5), b.read("saves/Banjo.srm")); assertEquals(32768, b.read("saves/transferpak/Red.srm")!!.size)
        assertArrayEquals(state(1), b.read("states/$game.state.auto")); assertArrayEquals(byteArrayOf(1), b.read("states/$game.state.auto.png"))
        // The one still to choose counts as not sent.
        assertEquals(1, b.games().unsent(true)); assertNull(b.games().sentAt(listOf("saves", srm))); assertNotNull(a.games().sentAt(listOf("saves", srm)))
        // Nothing changed: no file is read again.
        b.broken = true; b.games().let { g -> assertEquals(1, g.pass(g.allSaves()).failed) }
    }

    @Test fun twoStatesKeepBothWithoutAQuestion() {
        val (a, b) = two()
        val p = "states/$game.state2"
        fun all(d: Dev) = d.games().let { g -> g.pass(g.allStates()) }
        a.write(p, state(1)); all(a); all(b)
        // Played on from it: nothing extra is kept.
        a.write(p, state(2)); all(a); all(b)
        assertArrayEquals(state(2), b.read(p)); assertEquals(0, ReplacedStates.list(b.data.list(listOf("backups")), game).size)
        a.write(p, state(3)); a.write("$p.png", byteArrayOf(3)); all(a)
        b.write(p, state(4)); b.write("$p.png", byteArrayOf(4)); val r = all(b)
        assertEquals(0, r.asks); assertArrayEquals(state(4), b.read(p))
        val k = ReplacedStates.list(b.data.list(listOf("backups")), game).single()
        assertEquals(3, k.slot); assertArrayEquals(state(3), b.read("backups/${k.file}")); assertArrayEquals(byteArrayOf(3), ReplacedStates.picture(b.data, k))
        all(a); assertArrayEquals(state(4), a.read(p)); assertArrayEquals(byteArrayOf(4), a.read("$p.png"))
    }

    /** Two devices that both had a state in the slot before Save sync: whichever signs in first, the second doesn't push its own over it. */
    @Test fun aFirstSignInKeepsThePlacesState() {
        val p = "states/$game.state2"
        fun all(d: Dev) = d.games().let { g -> g.pass(g.allStates()) }
        for (first in 0..1) {
            val (x, y) = two(); val a = if (first == 0) x else y; val b = if (first == 0) y else x
            a.write(p, state(3)); a.write("$p.png", byteArrayOf(3)); b.write(p, state(4)); b.write("$p.png", byteArrayOf(4))
            all(a)
            // While a game is up nothing comes in, and nothing goes over it either.
            b.games().let { g -> g.pass(g.allStates(), sendOnly = true) }; assertArrayEquals(state(4), b.read(p))
            val r = all(b); assertEquals(1, r.got); assertEquals(0, r.sent); assertEquals(0, r.failed); assertEquals(0, b.games().unsent(states = true)); all(a)
            for (d in listOf(a, b)) { assertArrayEquals(state(3), d.read(p)); assertArrayEquals(byteArrayOf(3), d.read("$p.png")) }
            val k = ReplacedStates.list(b.data.list(listOf("backups")), game).single()
            assertArrayEquals(state(4), b.read("backups/${k.file}")); assertArrayEquals(byteArrayOf(4), ReplacedStates.picture(b.data, k))
            assertEquals(0, ReplacedStates.list(a.data.list(listOf("backups")), game).size)
            // From there on it's as ever.
            b.write(p, state(5)); all(b); all(a); assertArrayEquals(state(5), a.read(p))
        }
    }

    /** After the first meeting a state saved into a slot the place has too is this device's own, also one saved before it could be settled. */
    @Test fun aStateSavedSinceTheFirstSignInStays() {
        val (a, b) = two(); val p = "states/$game.state2"; val q = "states/$game.state4"
        b.write("states/$game.state", state(1)); b.states()
        a.write(p, state(3)); a.states(); b.write(p, state(4)); assertEquals(1, b.states().sent)
        assertArrayEquals(state(4), b.read(p)); a.states(); assertArrayEquals(state(4), a.read(p))
        assertArrayEquals(state(3), ReplacedStates.list(b.data.list(listOf("backups")), game).single().let { b.read("backups/${it.file}") })
        // The first pass got no further than what was here; the slot was saved over since.
        val c = Dev("Flip", tmp.newFolder(), a.shared); c.write(p, state(5)); c.write(q, state(6)); a.write(q, state(7)); a.states()
        c.broken = true; assertTrue(c.states().failed > 0); c.broken = false
        c.write(p, state(8).copyOf(4000)); File(c.root, p).setLastModified(1_700_000_000_000L)
        c.states(); assertArrayEquals(state(8).copyOf(4000), c.read(p)); assertArrayEquals(state(7), c.read(q))
    }

    @Test fun olderAutoStatesThanAreKeptHereStayThere() {
        val (a, b) = two(); b.autos = 2
        for (n in listOf("", "2", "3", "10")) a.write("states/$game.state.auto$n", state(20 + (n.toIntOrNull() ?: 1)))
        a.states(); assertEquals(2, b.states().got)
        assertNotNull(b.read("states/$game.state.auto")); assertNotNull(b.read("states/$game.state.auto2")); assertNull(b.read("states/$game.state.auto3")); assertNull(b.read("states/$game.state.auto10"))
        b.write("states/$game.state.auto3", state(9)); assertEquals(0, b.games().unsent(true)); assertEquals(0, b.states().sent)
    }

    @Test fun aNameGoesWithItsStateAndAPinnedOneStays() {
        val (a, b) = two(); val p = "states/$game.state2"
        a.write(p, state(1)); a.states(); b.states(); b.label(3, "Before Bowser", false)
        a.write(p, state(2)); a.states(); assertEquals(1, b.states().got); assertArrayEquals(state(2), b.read(p)); assertNull(b.labelOf(3))
        b.label(3, "Mine", true); a.write(p, state(3)); a.states()
        b.states().let { assertEquals(0, it.got + it.sent + it.failed) }
        assertArrayEquals(state(2), b.read(p)); assertEquals("Mine", b.labelOf(3)!!.name); assertArrayEquals(state(3), File(b.shared, "Joey64/$p").readBytes())
        // Not read again while it's pinned; without the pin it comes, and with it the next one there is looked at.
        var n = 0; b.onFetch = { if (it.last() == "$game.state2") n++ }; b.states(); assertEquals(0, n)
        a.states(); assertArrayEquals(state(3), a.read(p))
        b.label(3, "Mine", false); assertEquals(1, b.states().got); assertArrayEquals(state(3), b.read(p)); assertNull(b.labelOf(3))
        // A label that can't be told replaces nothing.
        File(b.root, "states/labels").let { it.mkdirs(); File(it, "$game.state2.json").writeText("{") }; a.write(p, state(4)); a.states()
        assertEquals(1, b.states().failed); assertArrayEquals(state(3), b.read(p))
        // At a first sign-in the pinned one is this device's choice.
        val c = Dev("Flip", tmp.newFolder(), a.shared); c.write(p, state(5)); c.label(3, "", true); assertEquals(1, c.states().sent)
        assertArrayEquals(state(5), c.read(p)); assertTrue(c.labelOf(3)!!.pinned)
    }

    /** A service shows in a build that has its key, and nowhere else. */
    @Test fun noServiceWithoutItsKey() {
        val keys = listOf(com.joeysretro.joey64.BuildConfig.ONEDRIVE_ID, com.joeysretro.joey64.BuildConfig.DROPBOX_KEY, com.joeysretro.joey64.BuildConfig.GOOGLE_ID).count { it.isNotEmpty() }
        if (keys == 0) assertTrue(OnlineService.all().isEmpty()) else assertTrue(OnlineService.all().size <= keys)
    }

    @Test fun whatWasDeletedStaysGone() {
        val p = "states/$game.state2"
        fun all(d: Dev) = d.games().let { g -> g.pass(g.allSaves()).also { r -> g.pass(g.allStates(), r) } }
        val (a, _) = two(); a.write(p, state(1)); a.write("states/$game.state", state(6)); a.save(1); all(a)
        fun delete(k: String, ok: Boolean = true) { a.deletes.begin("here", k); if (ok) File(a.root, k).delete(); a.deletes.end("here", k, ok) }
        delete(p); delete("saves/$srm"); all(a)
        assertNull(a.read(p)); assertNull(a.now); assertTrue(a.gone.isEmpty()); assertTrue(File(a.shared, "Joey64/$p").isFile)
        // One that couldn't be deleted goes on as before.
        delete("states/$game.state", ok = false); assertTrue(a.gone.isEmpty()); a.write("states/$game.state", state(7)); all(a)
        assertArrayEquals(state(7), File(a.shared, "Joey64/states/$game.state").readBytes())
        // Deleted while a pass reads the place's copy, and while it's being deleted nothing touches it.
        val k = "states/$game.state"; var n = 0
        a.write(k, state(8)); a.onFetch = { if (it.last() == "$game.state" && n++ == 0) a.deletes.begin("here", k) }
        all(a); assertTrue(k, a.gone.isNotEmpty()); assertArrayEquals(state(7), File(a.shared, "Joey64/$k").readBytes())
        File(a.root, k).delete(); all(a); assertNull(a.read(k)); a.deletes.end("here", k, true); all(a); assertNull(a.read(k))
        // A new one there goes up, and the one that was deleted is kept.
        a.write(p, state(9)); all(a); assertArrayEquals(state(9), File(a.shared, "Joey64/$p").readBytes())
    }

    /** The server was put back to an older copy. */
    @Test fun anOlderSaveThereIsAskedAbout() {
        val (a, b) = two(); val there = File(a.shared, "Joey64/saves/$srm")
        a.save(1); a.start(); a.save(2); a.start(); assertArrayEquals(v(2), there.readBytes())
        there.writeBytes(v(1))
        a.start(SyncAsk.Answer.Own); assertEquals(1, a.asked.size); assertArrayEquals(v(2), a.now); assertArrayEquals(v(2), there.readBytes())
        // Its notes went back with it, and the line there is too long to have this device's.
        fun line(sha: String, past: List<String>) = File(a.shared, "Joey64/devices/Old-old1.json").writeBytes(DeviceNote("Old", "old1", mapOf("saves/$srm" to DeviceNote.Saved(sha, 5L, past))).json())
        there.writeBytes(v(1)); line(sha(v(1)), List(SyncBook.PAST) { "x$it" }); a.start(SyncAsk.Answer.Own); assertEquals(1, a.asked.size); assertArrayEquals(v(2), a.now)
        File(a.shared, "Joey64/devices/Old-old1.json").delete()
        // Another device that went back to it says so: it comes as any save does.
        b.start(); b.save(1); b.start(); a.start(); assertTrue(a.asked.isEmpty()); assertArrayEquals(v(1), a.now)
    }

    /** A note that can't be read may say that the place's save never had this device's. */
    @Test fun aNoteThatCantBeReadIsNotNone() {
        val (a, b) = two(); a.save(1); a.start(); b.start(); b.save(2); b.start()
        val note = File(a.shared, "Joey64/devices").listFiles()!!.single { "Pocket" in it.name }; val whole = note.readBytes()
        note.writeBytes(whole.copyOf(20)); assertFalse(a.start(SyncAsk.Answer.Back).first); assertEquals(1, a.asked.size); assertArrayEquals(v(1), a.now)
        note.writeBytes(whole); a.start(); assertTrue(a.asked.isEmpty()); assertArrayEquals(v(2), a.now)
    }

    @Test fun nothingComesInDuringPlay() {
        val (a, b) = two()
        a.save(1); a.start(); b.start(); a.save(2); a.start()
        b.games().let { g -> g.pass(g.allSaves(), sendOnly = true) }
        assertArrayEquals(v(1), b.now)
    }

    /** The data folder is itself kept the same by another program; [SrmSync]'s working copy is this device's save. */
    @Test fun aSharedDataFolderAsksOnlyWhenBothChanged() {
        val work = tmp.newFolder(); val data = tmp.newFolder(); val book = File(tmp.newFolder(), "b.json")
        fun put(d: File, n: String, b: ByteArray) = File(d, "saves/$n").let { it.parentFile!!.mkdirs(); it.writeBytes(b) }
        fun ask(base: Int?, vararg a: SyncAsk.Answer): List<SyncAsk> {
            val seen = ArrayList<SyncAsk>(); val left = a.toMutableList()
            SyncGames(DirSpace(data), FolderPlace(DirSpace(data)) { true }, SyncBook(book), tmp.newFolder(), null, mine = FolderPlace(DirSpace(work)) { true })
                .onlyAsk(srm, base?.let { sha(v(it)) }, { q, _ -> seen += q; left.removeAt(0) })
            return seen
        }
        put(work, srm, v(1)); put(data, srm, v(1)); assertTrue(ask(1).isEmpty())
        // Only the folder's changed, or nothing is known of before: the data folder's own rules.
        put(data, srm, v(2)); assertTrue(ask(1).isEmpty()); assertTrue(ask(null).isEmpty()); assertArrayEquals(v(1), File(work, "saves/$srm").readBytes())
        // That program put this device's aside.
        val clash = "$game.sync-conflict-20261231-101112-ABCDEFG.srm"
        put(data, clash, v(1))
        assertEquals("", (ask(1, SyncAsk.Answer.Own).single() as SyncAsk.Two).other.device)
        assertArrayEquals(v(1), File(data, "saves/$srm").readBytes()); assertTrue(ask(1).isEmpty())
        assertTrue(File(data, "backups").list()!!.any { it.endsWith(" kept.srm") && File(data, "backups/$it").readBytes().contentEquals(v(2)) })
        // Both changed.
        put(work, srm, v(4)); put(data, srm, v(5))
        assertEquals(1, ask(1, SyncAsk.Answer.Other).size); assertArrayEquals(v(5), File(work, "saves/$srm").readBytes())
    }

    /** A tree that answers null for a folder below an empty or missing one, as Android's folders do. */
    @Test fun aMissingFolderIsEmptyAndAGoneOneIsOffline() {
        val root = tmp.newFolder(); var up = true
        val d = DirSpace(root)
        val space = object : com.joeysretro.joey64.launcher.storage.FileSpace by d {
            override fun listKnown(dir: List<String>) = if (!up || dir.isNotEmpty() && !File(root, dir.joinToString("/")).exists()) null else d.listKnown(dir)
            override fun knownAbsent(dir: List<String>, names: Collection<String>) = up && File(root, dir.joinToString("/")).let { it.isDirectory && names.none { n -> File(it, n).exists() } }
        }
        val p = FolderPlace(space) { up }
        assertTrue(p.names(listOf("saves", "transferpak")).isEmpty())
        File(root, "saves").mkdirs(); assertTrue(p.names(listOf("saves", "transferpak")).isEmpty())
        assertNull(p.fetch(listOf("saves", "transferpak", "Red.srm"), File(tmp.root, "x")))
        up = false
        try { p.names(listOf("saves")); fail() } catch (e: PlaceOffline) { }
        try { p.fetch(listOf("saves", srm), File(tmp.root, "x")); fail() } catch (e: PlaceOffline) { }
    }

    @Test fun aSaveThatCameKeepsTheTimeItWasMade() {
        val (a, b) = two()
        a.save(1); File(a.root, "saves/$srm").setLastModified(1_700_000_000_000); a.start(); b.start()
        assertTrue(File(b.root, "saves/$srm").lastModified() > 1_790_000_000_000 || File(b.root, "saves/$srm").lastModified() == 1_700_000_000_000)
        b.games().saves.look(listOf("saves", srm)).use { assertEquals(1_700_000_000_000, it.own!!.at) }
        b.save(2); b.games().saves.look(listOf("saves", srm)).use { assertNotEquals(1_700_000_000_000, it.own!!.at) }
    }
}
