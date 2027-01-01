package com.joeysretro.joey64.sync

import com.joeysretro.joey64.launcher.storage.*
import com.joeysretro.joey64.states.ReplacedStates
import com.joeysretro.joey64.states.StateFormat
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.Random

/** A picked data folder that another program keeps the same on two devices, and joining one that has saves. */
class SharedFolderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val game = "Super Mario 64 (USA)"
    private val srm = "$game.srm"
    private fun v(n: Int) = ByteArray(296960).also { b -> Random(n.toLong()).nextBytes(b) }
    private fun sha(b: ByteArray) = FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b))
    private fun state(n: Int): ByteArray = StateFormat.wrap("M64+SAVE".toByteArray() + v(n).copyOf(5000))

    private class Notes : SrmSync.Stamps {
        val at = HashMap<String, Long>(); val said = HashMap<String, String>()
        override fun get(key: String) = at[key] ?: -1L
        override fun put(key: String, at: Long) { this.at[key] = at }
        override fun text(key: String) = said[key]
        override fun putText(key: String, value: String?) { if (value == null) said.remove(key) else said[key] = value }
    }

    /** One device: [files] is Joey64's own storage, [folder] the picked data folder as this device has it (null: app storage). */
    private inner class Dev(val name: String, var folder: File?) {
        val files: File = tmp.newFolder(); val own = DirSpace(files); val work = File(files, "saves").also { it.mkdirs() }
        var st = Notes(); val joined = LinkedHashSet<String>()
        val books = HashMap<String, File>(); val asked = ArrayList<SyncAsk>(); var clock = 1_700_000_000_000L
        val data get() = DirSpace(folder ?: files)
        val cloudBook = SyncBook(File(tmp.newFolder(), "c.json")); var cloud: File? = null
        private fun cloudPlace() = FolderPlace(DirSpace(cloud!!)) { true }
        fun online() = SyncGames(data, cloudPlace(), cloudBook, File(files, "t"), DeviceNotes(cloudPlace(), File(files, "t"), name, name))
        private val steps = object : SharedFolder.Steps {
            override fun inStep(name: String) = if (st.get(key(name)) < 0) null else st.text("${key(name)}|sha")
            override fun changed(name: String) = st.get(key(name)) >= 0 && File(folder, "saves/$name").let { it.length() != st.get("${key(name)}|size") || it.lastModified() != st.get("${key(name)}|mod") }
            override fun joined(name: String) = name in joined
            override fun picked(name: String) { joined -= name }
        }
        private fun key(n: String) = n.removeSuffix(".srm")
        fun shared() = SharedFolder(data, own, SyncBook(books.getOrPut(folder!!.path) { File(tmp.newFolder(), "b.json") }), File(files, "t"), name, name, steps, onChoice = { p, s ->
            if (cloud != null) cloudBook.page(p).let { cloudBook.write(p, it.copy(sent = it.sent + s)) } })
        fun tell(say: Boolean = true) { if (folder != null) shared().tell(steps.inStep(srm)?.let { mapOf("saves/$srm" to (it to clock)) }.orEmpty(), say) }
        /** A game's start; false: back to the library. */
        fun start(vararg answers: SyncAsk.Answer): Boolean {
            val left = answers.toMutableList(); asked.clear()
            val asker = SyncAsk.Asker { q, _ -> asked += q; if (left.isEmpty()) throw AssertionError("asked: $q") else left.removeAt(0) }
            if (folder != null) { if (!shared().atStart(listOf(srm), shared().others(), asker)) return false; pull(); tell(false) }
            if (cloud != null) { if (!online().atStart(srm, asker, SyncGames.Result())) return false; pull() }
            return true
        }
        fun pull() { if (folder != null && srm !in joined) SrmSync.pullFile(data, work, srm, st) }
        fun push() { if (folder != null && srm !in joined) SrmSync.pushFile(data, work, srm, st) }
        /** The game saves [n], and the play ends. */
        fun play(n: Int) { clock += 60_000; work.mkdirs(); File(work, srm).let { it.writeBytes(v(n)); it.setLastModified(clock) }; push(); tell(); if (cloud != null && srm !in joined) online().pass(listOf(listOf("saves", srm)), sendOnly = true) }
        val now get() = File(work, srm).takeIf { it.isFile }?.readBytes()
        /** Picks [to] as the data folder, as DataFolderMove does. */
        fun pick(to: File, leave: Boolean = false, cut: (() -> Unit)? = null): MoveResult {
            val from = data; val internal = folder == null
            val join = FolderJoin(from, work, File(files, "t"), { it in joined }, if (internal) null else { n -> SrmSync.pullFile(from, work, n, st) })
            val done = DataMover.prepare(from, DirSpace(to), DataFolders.KINDS, settle = true, stop = { throw AssertionError("stopped for $it") }, join = join, leave = leave)
            cut?.invoke()
            joined += join.names; folder = to; st = Notes()
            return DataMover.settleSaves(from, DirSpace(to), done(), fromIsWorkingCopy = internal, leave = leave)
        }
        /** Every version of a save there is on this device or in its folder. */
        fun all(): Set<String> = listOfNotNull(files, folder, cloud).flatMap { r -> r.walkTopDown().filter { it.isFile && it.length() == 296960L }.map { sha(it.readBytes()) }.toList() }.toSet()
    }
    private fun has(d: Dev, n: Int) = assertTrue("save $n is gone", sha(v(n)) in d.all())
    /** The sync program brings what changed on one side to the other. */
    private fun carry(a: File, b: File) { for (f in a.walkTopDown().filter { it.isFile }) f.copyTo(File(b, f.relativeTo(a).path), overwrite = true).setLastModified(f.lastModified()) }

    @Test fun onlyOneDeviceIsNeverAsked() {
        val a = Dev("A", tmp.newFolder())
        assertTrue(a.start()); a.play(1); assertTrue(a.start()); a.play(2); assertTrue(a.start())
        assertArrayEquals(v(2), a.now); assertFalse(a.shared().others())
        // Another program put an older or another one there by hand, nothing played since: it simply comes in.
        File(a.folder, "saves/$srm").let { it.writeBytes(v(9)); it.setLastModified(5_000_000) }
        assertTrue(a.start()); assertArrayEquals(v(9), a.now)
    }

    @Test fun goingOnFromDeviceToDeviceAsksNothing() {
        val f = tmp.newFolder(); val a = Dev("A", f); val b = Dev("B", f)
        a.start(); a.play(1); b.start(); b.tell(); assertArrayEquals(v(1), b.now); a.tell()
        for (n in 2..9) { val d = if (n % 2 == 0) a else b; assertTrue(d.start()); assertArrayEquals(v(n - 1), d.now); d.play(n) }
        assertTrue(a.start()); assertArrayEquals(v(9), a.now)
    }

    @Test fun aSaveThatIsOnItsWayIsWaitedFor() {
        val fa = tmp.newFolder(); val fb = tmp.newFolder(); val a = Dev("A", fa); val b = Dev("B", fb)
        a.start(); a.play(1); carry(fa, fb); b.start(); b.tell(); carry(fb, fa); a.tell(); a.play(2)
        // Only the note is there.
        carry(File(fa, "devices"), File(fb, "devices"))
        assertFalse(b.start(SyncAsk.Answer.Back)); assertTrue(b.asked.single() is SyncAsk.Coming)
        carry(fa, fb); assertTrue(b.start()); assertArrayEquals(v(2), b.now)
        // Half a file there: a question too, and this device's save is as it was.
        a.play(3); carry(fa, fb); File(fb, "saves/$srm").writeBytes(v(3).copyOf(100_000))
        assertTrue(b.start(SyncAsk.Answer.Own)); assertTrue(b.asked.single() is SyncAsk.Unread); assertArrayEquals(v(2), b.now)
        carry(fa, fb); assertTrue(b.start()); assertArrayEquals(v(3), b.now)
    }

    /** An older save of the other device has arrived, its newest hasn't. */
    @Test fun theNewestIsWaitedForWhenAnOlderOneIsHere() {
        val fa = tmp.newFolder(); val fb = tmp.newFolder(); val a = Dev("A", fa); val b = Dev("B", fb)
        a.start(); a.play(1); carry(fa, fb); b.start(); b.tell(); carry(fb, fa); a.tell(); a.play(2); carry(fa, fb); a.play(3)
        carry(File(fa, "devices"), File(fb, "devices"))
        assertFalse(b.start(SyncAsk.Answer.Back)); assertTrue(b.asked.single() is SyncAsk.Coming); assertArrayEquals(v(1), b.now)
        assertTrue(b.start(SyncAsk.Answer.Own)); assertTrue(b.asked.single() is SyncAsk.Coming); assertArrayEquals(v(2), b.now)
        // Said once, and the newest comes in by itself when nothing was played here.
        assertTrue(b.start()); assertTrue(b.asked.isEmpty())
        carry(fa, fb); assertTrue(b.start()); assertTrue(b.asked.isEmpty()); assertArrayEquals(v(3), b.now)
    }

    @Test fun bothPlayedOfflineAsksOnceAndKeepsBoth() {
        for (own in listOf(true, false)) {
            val fa = tmp.newFolder(); val fb = tmp.newFolder(); val a = Dev("A", fa); val b = Dev("B", fb)
            a.start(); a.play(1); carry(fa, fb); b.start(); b.tell(); carry(fb, fa); a.tell(); carry(fa, fb)
            a.play(2); b.play(3)
            // Syncthing keeps one and puts the other beside it, on both devices.
            File(fb, "saves/$srm").copyTo(File(fa, "saves/$game.sync-conflict-20261231-120000-ABCDEFG.srm"))
            File(fa, "devices").copyRecursively(File(fb, "devices"), true); File(fb, "devices").copyRecursively(File(fa, "devices"), true)
            File(fb, "saves").deleteRecursively(); carry(File(fa, "saves"), File(fb, "saves"))
            assertTrue(b.start(if (own) SyncAsk.Answer.Own else SyncAsk.Answer.Other))
            assertEquals(1, b.asked.size); assertArrayEquals(v(if (own) 3 else 2), b.now); has(b, 2); has(b, 3)
            assertTrue(b.start()); assertArrayEquals(v(if (own) 3 else 2), File(fb, "saves/$srm").readBytes())
            b.tell(); fa.deleteRecursively(); carry(fb, fa)
            assertTrue(a.start()); assertArrayEquals(v(if (own) 3 else 2), a.now); has(a, 2); has(a, 3)
        }
    }

    /** A play that ended before its save was in the folder, then another device's save there: the launcher's look finds both changed first. */
    @Test fun aSaveThatNeverReachedTheFolderIsAskedAbout() {
        for (own in listOf(true, false)) for (looks in 0..2) {
            val fa = tmp.newFolder(); val fb = tmp.newFolder(); val a = Dev("A", fa); val b = Dev("B", fb)
            a.start(); a.play(1); carry(fa, fb); b.start(); b.tell(); carry(fb, fa); a.tell()
            File(a.work, srm).let { it.writeBytes(v(2)); it.setLastModified(1_700_000_500_000L) }
            b.play(3); carry(fb, fa)
            repeat(looks) { a.push() }
            assertTrue(a.start(if (own) SyncAsk.Answer.Own else SyncAsk.Answer.Other)); assertTrue("$own $looks", a.asked.single() is SyncAsk.Two)
            assertArrayEquals(v(if (own) 2 else 3), a.now); has(a, 2); has(a, 3)
            assertTrue(a.start()); a.push(); a.tell(); carry(fa, fb); assertTrue(b.start()); assertArrayEquals(v(if (own) 2 else 3), b.now)
        }
    }

    @Test fun aFolderWithSavesIsJoinedWithoutReplacingAny() {
        for (answer in listOf(SyncAsk.Answer.Own, SyncAsk.Answer.Other)) for (picked in listOf(false, true)) {
            val f = tmp.newFolder(); val a = Dev("A", f); a.start(); a.play(7); a.tell()
            val b = Dev("B", if (picked) tmp.newFolder() else null); b.start(); b.play(1)
            File(b.data.root, "states").mkdirs(); File(f, "states").mkdirs()
            File(b.data.root, "states/$game.state1").writeBytes(state(1)); File(b.data.root, "states/$game.state1.png").writeBytes(byteArrayOf(1)); File(b.data.root, "states/$game.state2").writeBytes(state(2))
            File(f, "states/$game.state1").writeBytes(state(7)); File(f, "states/$game.state1.png").writeBytes(byteArrayOf(7))
            val r = b.pick(f)
            assertEquals(1, r.toPick); assertEquals(0, r.keptAside); assertTrue("$r", r.complete)
            assertArrayEquals(v(7), File(f, "saves/$srm").readBytes()); assertArrayEquals(v(1), b.now)
            // The states: the folder's stays in its slot, this device's is among the replaced ones, with its picture.
            assertArrayEquals(state(7), File(f, "states/$game.state1").readBytes()); assertArrayEquals(state(2), File(f, "states/$game.state2").readBytes())
            val aside = File(f, "backups").listFiles()!!.single { it.name.endsWith("$game.state1") }
            assertArrayEquals(state(1), aside.readBytes()); assertArrayEquals(byteArrayOf(1), File(aside.path + ".png").readBytes())
            // Nothing goes over the other one before the answer, also not after a play that asked nothing (a netplay room).
            b.play(2); assertArrayEquals(v(7), File(f, "saves/$srm").readBytes())
            assertFalse(b.start(SyncAsk.Answer.Back)); assertArrayEquals(v(2), b.now); assertArrayEquals(v(7), File(f, "saves/$srm").readBytes())
            assertTrue(b.start(answer)); assertTrue(b.asked.single() is SyncAsk.Two); assertEquals("A", (b.asked.single() as SyncAsk.Two).other.device)
            val n = if (answer == SyncAsk.Answer.Own) 2 else 7
            assertArrayEquals(v(n), b.now); assertArrayEquals(v(n), File(f, "saves/$srm").readBytes()); has(b, 2); has(b, 7)
            assertTrue(b.start()); b.play(3); assertArrayEquals(v(3), File(f, "saves/$srm").readBytes())
            a.tell(); assertTrue(a.start()); assertArrayEquals(v(3), a.now)
        }
    }

    /** Back to a folder this device used before: nobody else played there, so its newer save simply goes on. */
    @Test fun backToAFolderOfItsOwnAsksNothing() {
        val f = tmp.newFolder(); val a = Dev("A", f); a.start(); a.play(1); a.tell()
        val other = tmp.newFolder(); carry(f, other); a.folder = other; a.st = Notes(); a.start(); a.play(2)
        a.pick(f); assertTrue(a.start()); assertArrayEquals(v(2), a.now); assertArrayEquals(v(2), File(f, "saves/$srm").readBytes())
    }

    /** Going away from a folder others use takes nothing from them. */
    @Test fun leavingASharedFolderLeavesItWhole() {
        val f = tmp.newFolder(); val a = Dev("A", f); a.start(); a.play(1); File(f, "states").mkdirs(); File(f, "states/$game.state1").writeBytes(state(1))
        val b = Dev("B", f); b.start(); b.tell()
        val before = f.walkTopDown().filter { it.isFile }.associate { it.path to sha(it.readBytes()) }
        val r = b.pick(tmp.newFolder(), leave = true); assertTrue("$r", r.complete)
        assertEquals(before, f.walkTopDown().filter { it.isFile }.associate { it.path to sha(it.readBytes()) })
        assertTrue(b.start()); assertArrayEquals(v(1), b.now); assertArrayEquals(state(1), File(b.folder, "states/$game.state1").readBytes())
    }

    /** The move ends before the folder is switched: nothing of either side is gone, and the next try goes as the first would have. */
    @Test fun joiningCutOffLosesNothing() {
        val f = tmp.newFolder(); val a = Dev("A", f); a.start(); a.play(7); a.tell()
        val b = Dev("B", null); b.play(1)
        try { b.pick(f) { throw IOException("cut") }; fail() } catch (_: IOException) { }
        assertArrayEquals(v(7), File(f, "saves/$srm").readBytes()); assertArrayEquals(v(1), b.now)
        assertEquals(1, b.pick(f).toPick); assertTrue(b.start(SyncAsk.Answer.Own)); has(b, 1); has(b, 7)
    }

    /** Clash copies of states: the slot's stays, the same on every device, the other is among the replaced ones. */
    @Test fun clashCopiesOfStatesAreKept() {
        val f = tmp.newFolder(); val a = Dev("A", f); File(f, "states").mkdirs()
        val mark = ".sync-conflict-20261231-120000-ABCDEFG"
        File(f, "states/$game.state1").writeBytes(state(1)); File(f, "states/$game.state1.png").writeBytes(byteArrayOf(1))
        File(f, "states/$game$mark.state1").writeBytes(state(2)); File(f, "states/$game.state1$mark.png").writeBytes(byteArrayOf(2))
        File(f, "states/$game.state$mark.auto").writeBytes(state(3)); File(f, "states/$game.state.auto").writeBytes(state(4))
        File(f, "states/other$mark.txt").writeBytes(byteArrayOf(5))
        assertEquals(2, a.shared().clashStates { false })
        assertEquals(setOf("$game.state1", "$game.state1.png", "$game.state.auto", "other$mark.txt"), File(f, "states").list()!!.toSet())
        assertArrayEquals(state(1), File(f, "states/$game.state1").readBytes())
        val kept = File(f, "backups").listFiles()!!
        val one = kept.single { it.name.endsWith("$game.state1") }; assertArrayEquals(state(2), one.readBytes()); assertArrayEquals(byteArrayOf(2), File(one.path + ".png").readBytes())
        assertArrayEquals(state(3), kept.single { it.name.endsWith(".auto") }.readBytes())
        assertEquals(0, a.shared().clashStates { false })
    }

    /** Online sync on both, one in app storage, one in a folder, and a change from one to the other. */
    @Test fun onlineWorksWithEveryMix() {
        for (first in listOf(false, true)) for (second in listOf(false, true)) {
            val cloud = tmp.newFolder(); val a = Dev("A", if (first) tmp.newFolder() else null); val b = Dev("B", if (second) tmp.newFolder() else null)
            a.cloud = cloud; b.cloud = cloud
            a.start(); a.play(1); assertTrue(b.start()); assertArrayEquals(v(1), b.now); b.play(2); assertTrue(a.start()); assertArrayEquals(v(2), a.now)
            a.pick(tmp.newFolder()); assertTrue(a.start()); assertArrayEquals(v(2), a.now)
            val r = a.online().pass(a.online().allSaves()); assertEquals("$r", 0, r.sent + r.got + r.asks)
            a.play(3); assertTrue(b.start()); assertArrayEquals(v(3), b.now)
            a.play(4); b.play(5); assertTrue(b.start(SyncAsk.Answer.Own)); assertTrue(a.start()); assertArrayEquals(v(5), a.now); has(a, 4)
        }
    }

    /** The same folder on both by a sync program, and online sync too. */
    @Test fun bothWaysAtOnceSettleAndAskOnce() {
        for (own in listOf(true, false)) {
            val fa = tmp.newFolder(); val fb = tmp.newFolder(); val cloud = tmp.newFolder()
            val a = Dev("A", fa); val b = Dev("B", fb); a.cloud = cloud; b.cloud = cloud
            a.start(); a.play(1); carry(fa, fb); assertTrue(b.start()); b.tell(); carry(fb, fa); a.tell(); carry(fa, fb)
            a.play(2); b.play(3)
            File(fa, "saves/$srm").copyTo(File(fb, "saves/$game.sync-conflict-20261231-120000-ABCDEFG.srm")); carry(File(fa, "devices"), File(fb, "devices"))
            assertTrue(b.start(if (own) SyncAsk.Answer.Own else SyncAsk.Answer.Other)); assertEquals(1, b.asked.size)
            val n = if (own) 3 else 2
            assertArrayEquals(v(n), b.now); assertArrayEquals(v(n), File(cloud, "saves/$srm").readBytes()); has(b, 2); has(b, 3)
            b.tell(); File(fa, "saves").deleteRecursively(); carry(fb, fa)
            assertTrue(a.start()); assertArrayEquals(v(n), a.now)
            repeat(3) { for (d in listOf(a, b)) { val r = d.online().pass(d.online().allSaves()); assertEquals("$r", 0, r.sent + r.got + r.asks) } }
        }
    }

    /** A device with online sync joins a folder: its question isn't asked twice, and nothing goes online before the answer. */
    @Test fun joiningWithOnlineSyncOn() {
        for (own in listOf(true, false)) {
            val f = tmp.newFolder(); val cloud = tmp.newFolder(); val a = Dev("A", f); a.start(); a.play(7); a.tell()
            val b = Dev("B", null); b.cloud = cloud; b.play(1); b.pick(f)
            assertTrue(b.start(if (own) SyncAsk.Answer.Own else SyncAsk.Answer.Other)); assertEquals(1, b.asked.size)
            assertArrayEquals(v(if (own) 1 else 7), File(cloud, "saves/$srm").readBytes()); has(b, 1); has(b, 7)
        }
    }

    /** Any order of plays, carries, starts and answers on two devices: every save a player made and didn't play on from is still somewhere. */
    @Test fun noOrderLosesASave() {
        var met = 0
        for (seed in 1..120) {
            val r = Random(seed.toLong()); val fa = tmp.newFolder(); val fb = tmp.newFolder()
            val a = Dev("A", null); val b = Dev("B", fb); val parent = HashMap<Int, Int?>(); var n = 100 * seed
            val line = HashMap<Dev, Int?>()
            fun play(d: Dev) { n++; parent[n] = line[d]; d.play(n); line[d] = n }
            play(a); play(b); a.pick(fa)
            repeat(14) {
                val d = if (r.nextBoolean()) a else b
                when (r.nextInt(3)) {
                    0 -> play(d)
                    1 -> { // The sync program: the newer stays, the other is a clash copy, when both changed.
                        // Two backups of the same minute have one name: whichever the sync program leaves there, it keeps the other beside it.
                        for (k in File(fa, "backups").listFiles().orEmpty()) File(fb, "backups/${k.name}").let { o ->
                            if (o.isFile && !o.readBytes().contentEquals(k.readBytes())) { met++; k.copyTo(File(fa, "backups/${k.nameWithoutExtension}.sync-conflict-202612%02d-120000-HIJKLMN.${k.extension}".format(it + 1)), true); o.copyTo(File(fb, "backups/${k.nameWithoutExtension}.sync-conflict-202612%02d-120000-ABCDEFG.${k.extension}".format(it + 1)), true) } }
                        val x = File(fa, "saves/$srm"); val y = File(fb, "saves/$srm")
                        if (x.isFile && y.isFile && !x.readBytes().contentEquals(y.readBytes())) { val (w, l) = if (x.lastModified() >= y.lastModified()) fa to fb else fb to fa
                            File(l, "saves/$srm").copyTo(File(w, "saves/$game.sync-conflict-202612%02d-120000-ABCDEFG.srm".format(it + 1)), true); carry(w, l) }
                        carry(fa, fb); carry(fb, fa)
                    }
                    else -> { val was = HashMap<String, Int>(); for (k in parent.keys) was[sha(v(k))] = k
                        val left = Random(r.nextLong())
                        if (d.start(*Array(6) { if (left.nextBoolean()) SyncAsk.Answer.Own else SyncAsk.Answer.Other })) line[d] = was[sha(d.now!!)] }
                }
            }
            val past = HashSet<Int>(); for (k in parent.values) { var p = k; while (p != null && past.add(p)) p = parent[p] }
            val all = a.all() + b.all()
            for (k in parent.keys - past) assertTrue("seed $seed: save $k is gone", sha(v(k)) in all)
        }
        assertTrue("no two backups had one name", met > 0)
    }
}
