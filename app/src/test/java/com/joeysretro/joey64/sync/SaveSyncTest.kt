package com.joeysretro.joey64.sync

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.saves.BackupRules
import com.joeysretro.joey64.saves.SaveBackups
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.Random

class SaveSyncTest {
    @get:Rule val tmp = TemporaryFolder()
    private val game = "Super Mario 64 (USA)"
    private val path = listOf("saves", "$game.srm")

    private fun srm(n: Int) = ByteArray(296960).also { b -> Random(n.toLong()).nextBytes(b); b[0] = n.toByte() }
    private val made = (0..60).associateWith { srm(it) }
    private fun v(n: Int) = made.getValue(n)
    private fun sha(b: ByteArray) = FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b))

    /** The process is gone: nothing after it runs. */
    private class Killed : Error()
    private enum class Fault { Kill, Gone, Full, Short }

    /** The [at]th change to a file fails as [how] says; with Kill and Gone everything after it too. */
    private inner class Trouble(val at: Int, val how: Fault) {
        var n = 0
        val hit get() = n > at
        fun step() { if (n++ >= at) when (how) { Fault.Kill -> throw Killed(); Fault.Gone -> throw IOException("gone"); else -> if (n == at + 1) throw IOException("no space") } }
    }
    private inner class Faulty(val d: DirSpace, val t: Trouble) : FileSpace by d {
        override fun openWrite(path: List<String>): OutputStream {
            val i = t.n++
            if (i < t.at || i > t.at && (t.how == Fault.Full || t.how == Fault.Short)) return d.openWrite(path)
            val o = d.openWrite(path)
            if (i > t.at) { o.close(); if (t.how == Fault.Kill) throw Killed() else throw IOException("gone") }
            var left = 1000
            return object : OutputStream() {
                override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                override fun write(b: ByteArray, off: Int, len: Int) {
                    val k = minOf(left, len); o.write(b, off, k); left -= k
                    if (k < len) { o.flush(); when (t.how) { Fault.Kill -> { o.close(); throw Killed() }; Fault.Short -> Unit; else -> throw IOException("no space") } }
                }
                override fun close() = o.close()
            }
        }
        override fun rename(path: List<String>, newName: String): Boolean = try { t.step(); d.rename(path, newName) } catch (e: IOException) { false }
        override fun delete(path: List<String>): Boolean = try { t.step(); d.delete(path) } catch (e: IOException) { false }
        override fun listKnown(dir: List<String>) = if (t.hit && t.how == Fault.Gone) null else d.listKnown(dir)
        override fun openRead(path: List<String>) = if (t.hit && t.how == Fault.Gone) null else d.openRead(path)
        override fun exists(path: List<String>) = if (t.hit && t.how == Fault.Gone) false else d.exists(path)
    }

    private inner class Device(val name: String, val data: DirSpace, val place: DirSpace) {
        val book = File(tmp.newFolder(), "book.json")
        fun sync(t: Trouble? = null, offline: Boolean = false): SaveSync {
            val a: FileSpace = if (t == null) data else Faulty(data, t)
            val p: FileSpace = if (t == null) place else Faulty(place, t)
            val there = FolderPlace(p) { true }
            val theirs: SyncPlace = if (!offline) there else object : SyncPlace by there { override fun fetch(path: List<String>, to: File): Got? = throw PlaceOffline("no connection") }
            val cache = File(tmp.root, "cache-$name").apply { mkdirs() }
            return SaveSync(FolderPlace(a) { true }, theirs, SyncBook(book) { t?.step() }, cache, DeviceNotes(theirs, cache, name, name.takeLast(4)),
                { p, f, _ -> SaveBackups.keepSynced(a, p.last(), f) })
        }
        fun save(n: Int) { File(data.root, "saves").mkdirs(); File(data.root, path.joinToString("/")).writeBytes(v(n)) }
        val now get() = File(data.root, path.joinToString("/")).takeIf { it.isFile }?.readBytes()
        /** As a game start does it: looks again until nothing is left to do. [pick]: this device's save. */
        fun start(pick: Boolean? = null, t: Trouble? = null): List<String> {
            val seen = ArrayList<String>()
            repeat(6) {
                sync(t).run { look(path).use { l ->
                    seen += l.toString()
                    if (l.move == SyncRules.Move.Ask) { if (pick == null) return seen; choose(l, pick) }
                    else if (l.move == SyncRules.Move.Nothing || l.move == SyncRules.Move.Stay) return seen else settle(l)
                } }
            }
            return seen
        }
    }
    private fun space() = DirSpace(tmp.newFolder())
    private fun DirSpace.put(p: String, b: ByteArray, at: Long = 0) = File(root, p).let { it.parentFile!!.mkdirs(); it.writeBytes(b); if (at > 0) it.setLastModified(at) }
    private fun DirSpace.all() = root.walk().filter { it.isFile }.map { it.readBytes() }.toList()
    private fun DirSpace.kept() = File(root, "backups").list().orEmpty().toList().let { BackupRules.backupsOf(game, it, " kept.srm") }.map { File(root, "backups/$it").readBytes() }
    private fun List<ByteArray>.has(b: ByteArray) = any { it.contentEquals(b) }
    private fun theirs(d: Device) = File(d.place.root, path.joinToString("/")).takeIf { it.isFile }?.readBytes()
    private fun two(): Pair<Device, Device> { val p = space(); return Device("Odin 2 Portal", space(), p) to Device("Pocket 5", space(), p) }
    private fun move(d: Device) = d.sync().look(path).use { it.move }

    @Test fun playOnOneAndGoOnWithTheOther() {
        val (a, b) = two()
        a.save(1); a.start(); assertArrayEquals(v(1), theirs(a))
        b.start(); assertArrayEquals(v(1), b.now)
        b.save(2); b.start(); a.start(); assertArrayEquals(v(2), a.now)
        assertTrue(a.data.kept().has(v(1)))
        assertEquals(SyncRules.Move.Nothing, move(a)); assertEquals(SyncRules.Move.Nothing, move(b))
    }

    @Test fun bothPlayedAsksAndKeepsTheOther() {
        for (own in listOf(true, false)) {
            val (a, b) = two()
            a.save(1); a.start(); b.start()
            a.save(2); b.save(3); b.start()
            a.sync().look(path).use { l ->
                assertEquals(SyncRules.Move.Ask, l.move)
                assertEquals("Pocket 5", l.other!!.device); assertNull(l.own!!.device)
                assertFalse(a.sync().settle(l))
            }
            // Backing out changes nothing.
            a.start(null); assertArrayEquals(v(2), a.now); assertArrayEquals(v(3), theirs(a))
            a.start(own)
            assertArrayEquals(v(if (own) 2 else 3), a.now); assertArrayEquals(a.now, theirs(a))
            assertTrue(a.data.kept().has(v(if (own) 3 else 2)))
            b.start(); assertArrayEquals(a.now, b.now)
            assertEquals(SyncRules.Move.Nothing, move(a))
        }
    }

    @Test fun aWrongClockChangesNothing() {
        val (a, b) = two()
        a.save(1); a.start(); b.start()
        b.save(2); File(b.data.root, path.joinToString("/")).setLastModified(1000L); b.start()
        a.start(); assertArrayEquals(v(2), a.now)
    }

    @Test fun goneFromThePlaceIsSentAgain() {
        val (a, _) = two()
        a.save(1); a.start(); File(a.place.root, path.joinToString("/")).delete()
        a.start(); assertArrayEquals(v(1), a.now); assertArrayEquals(v(1), theirs(a))
    }

    @Test fun halfAFileOrNoConnectionReplacesNothing() {
        val (a, b) = two()
        a.save(1); a.start(); b.start(); b.save(2)
        a.place.put("saves/$game.srm", v(3).copyOf(100_000))
        b.sync().look(path).use { assertEquals(SyncRules.Move.Stay, it.move); assertEquals(SaveSync.Why.Theirs, it.why); assertFalse(b.sync().settle(it)) }
        b.sync(offline = true).look(path).use { assertEquals(SaveSync.Why.Offline, it.why); assertFalse(b.sync().settle(it)) }
        assertArrayEquals(v(2), b.now); assertEquals(100_000, theirs(b)!!.size)
        // A half one here isn't sent over the whole one either.
        a.place.put("saves/$game.srm", v(1)); b.data.put("saves/$game.srm", v(2).copyOf(5000)); b.start()
        assertArrayEquals(v(1), theirs(b))
    }

    @Test fun aNewerSaveOnItsWayIsTold() {
        val (a, b) = two()
        a.save(1); a.start(); b.start()
        a.save(2); a.start(); a.place.put("saves/$game.srm", v(1))   // its note is here, its save isn't
        val l = b.sync().look(path)
        assertEquals("Odin 2 Portal", l.coming!!.device); assertEquals(sha(v(2)), l.coming!!.sha)
        b.sync().pass(l); l.close()
        b.sync().look(path).use { assertNull(it.coming) }
        b.save(3); b.start()
        a.place.put("saves/$game.srm", v(2))
        assertEquals(SyncRules.Move.Ask, move(b))
        // A new device that has nothing yet hears of it too.
        val c = Device("Flip 2222", space(), space()); a.place.root.resolve("devices").copyRecursively(c.place.root.resolve("devices"))
        c.sync().look(path).use { assertNotNull(it.coming) }
    }

    @Test fun aLongLineIsFollowedWithoutAQuestion() {
        val (a, b) = two()
        a.save(1); a.start(); b.start()
        for (n in 2..50) { b.save(n); b.start() }
        assertEquals(SyncRules.Move.Fetch, move(a))
        // A third device that only took over the last one tells the same line.
        val c = Device("Flip 2222", space(), a.place); c.start(); b.save(51); b.place.root.resolve("devices").listFiles()!!.single { "Pocket" in it.name }.delete()
        assertEquals(SyncRules.Move.Fetch, move(a))
    }

    @Test fun anOldNoteIsNotANewSave() {
        val (a, b) = two()
        a.save(1); a.start(); b.start()
        for (n in 2..6) { b.save(n); b.start() }
        val c = Device("Flip 2222", space(), a.place)
        c.sync().look(path).use { assertEquals(SyncRules.Move.Fetch, it.move); assertNull(it.coming) }
    }

    @Test fun aDeletedSaveDoesNotComeBack() {
        val (a, b) = two()
        a.save(1); a.start(); b.start()
        a.sync().deleted(path); File(a.data.root, path.joinToString("/")).delete()
        a.start(); assertNull(a.now); assertArrayEquals(v(1), theirs(a))
        a.save(2); a.start(); assertArrayEquals(v(2), theirs(a)); assertTrue(a.data.kept().has(v(1)))
    }

    private val clashName = "$game.sync-conflict-20261231-140233-ABC1234.srm"
    @Test fun aClashCopyIsAskedAboutThenGoes() {
        for (own in listOf(true, false)) {
            val (a, b) = two()
            a.save(1); a.start(); b.start()
            a.place.put("saves/$clashName", v(1)); a.start(); assertTrue(File(a.place.root, "saves/$clashName").isFile)
            a.place.put("saves/$clashName", v(5).copyOf(900)); assertEquals(SyncRules.Move.Nothing, move(a))
            a.place.put("saves/$clashName", v(5))
            a.sync().look(path).use { assertEquals(SyncRules.Move.Ask, it.move); assertEquals("", it.other!!.device) }
            a.start(own)
            assertFalse(File(a.place.root, "saves/$clashName").exists())
            assertArrayEquals(v(if (own) 1 else 5), a.now); assertArrayEquals(a.now, theirs(a))
            assertTrue(a.data.kept().has(v(if (own) 5 else 1)))
            b.start(); assertArrayEquals(a.now, b.now)
        }
    }

    @Test fun keptSavesAreNotThinnedByTheSetting() {
        val (a, b) = two()
        for (n in 1..14) { (if (n % 2 == 0) a else b).let { it.start(); it.save(n); it.start() } }
        a.start()
        SaveBackups.backUp(a.data, game, com.joeysretro.joey64.saves.BackupWhen.OnStart, 1); val before = a.data.kept().size
        a.save(40); SaveBackups.backUp(a.data, game, com.joeysretro.joey64.saves.BackupWhen.OnStart, 1)
        assertEquals(before, a.data.kept().size); assertTrue(before in 5..SaveBackups.KEPT)
    }

    /** Every change cut off, in every way: each save there was is still whole somewhere, and the next start ends as it should. */
    @Test fun cutOffAnywhereNothingIsLost() {
        class Case(val name: String, val pick: Boolean?, val end: Int, val must: List<Int>, val set: (Device, Device) -> Unit)
        val cases = listOf(
            Case("send", null, 2, listOf(2)) { a, _ -> a.save(1); a.start(); a.save(2) },
            Case("first send", null, 2, listOf(2)) { a, _ -> a.save(2) },
            Case("fetch", null, 2, listOf(1, 2)) { a, b -> a.save(1); a.start(); b.start(); b.save(2); b.start() },
            Case("first fetch", null, 2, listOf(2)) { _, b -> b.save(2); b.start() },
            Case("mine", true, 2, listOf(2, 3)) { a, b -> a.save(1); a.start(); b.start(); b.save(3); b.start(); a.save(2) },
            Case("theirs", false, 3, listOf(2, 3)) { a, b -> a.save(1); a.start(); b.start(); b.save(3); b.start(); a.save(2) },
            Case("clash, mine", true, 2, listOf(2, 3)) { a, _ -> a.save(2); a.start(); a.place.put("saves/$clashName", v(3)) },
            Case("clash, theirs", false, 3, listOf(2, 3)) { a, _ -> a.save(2); a.start(); a.place.put("saves/$clashName", v(3)) },
        )
        for (c in cases) for (how in Fault.entries) {
            var at = 0
            while (true) {
                val (a, b) = two(); c.set(a, b)
                val t = Trouble(at, how)
                try { a.start(c.pick, t) } catch (_: Killed) { } catch (_: IOException) { }
                val label = "${c.name}, $how after $at"
                val all = a.data.all() + a.place.all()
                for (m in c.must) assertTrue("$label: save $m is gone", all.has(v(m)))
                // Opened again: it ends where the player wanted, with the other in the backups.
                val seen = a.start(c.pick)
                val end = a.now!!
                assertArrayEquals("$label: both sides, $seen", end, theirs(a))
                // A choice that got through before the cut isn't asked again; only the same answer leads on.
                assertTrue("$label: ended elsewhere, $seen", end.contentEquals(v(c.end)))
                for (m in c.must) assertTrue("$label: save $m isn't listed, $seen", m == c.end || a.data.kept().has(v(m)))
                assertEquals(label, SyncRules.Move.Nothing, move(a))
                if (!t.hit) break
                at++
            }
            assertTrue("${c.name}: only $at steps", at > 4)
        }
    }

    /** A whole pass over saves, states and their pictures cut off at every change: nothing there was before is gone, and the next pass ends right. */
    @Test fun aWholePassCutOffAnywhereLosesNothing() {
        fun st(n: Int) = com.joeysretro.joey64.states.StateFormat.wrap("M64+SAVE".toByteArray() + v(n).copyOf(5000))
        fun pic(n: Int) = ByteArray(3000) { (n * 7 + it).toByte() }
        fun games(data: FileSpace, place: FileSpace, book: File, name: String): SyncGames {
            val t = File(tmp.root, "gt-$name").apply { mkdirs() }; val p = FolderPlace(place) { true }
            return SyncGames(data, p, SyncBook(book), t, DeviceNotes(p, t, name, name))
        }
        fun pass(g: SyncGames) = g.pass(g.allSaves()).let { r -> g.pass(g.allStates(), r) }
        for (how in Fault.entries) {
            var at = 0
            while (true) {
                val a = DirSpace(tmp.newFolder()); val b = DirSpace(tmp.newFolder()); val place = DirSpace(tmp.newFolder())
                val ba = File(tmp.newFolder(), "b.json"); val bb = File(tmp.newFolder(), "b.json")
                a.put("saves/Banjo.srm", v(1)); a.put("states/Banjo.state", st(1)); a.put("states/Banjo.state.png", pic(1)); a.put("states/Banjo.state2", st(2)); a.put("states/Banjo.state2.png", pic(2))
                pass(games(a, place, ba, "A")); pass(games(b, place, bb, "B"))
                // B goes on with the save, slot 1 and a new slot 3; A with slot 2, slot 1 as well, and a save of another game.
                b.put("saves/Banjo.srm", v(3)); b.put("states/Banjo.state", st(4)); b.put("states/Banjo.state.png", pic(4)); b.put("states/Banjo.state3", st(5)); b.put("states/Banjo.state3.png", pic(5))
                pass(games(b, place, bb, "B"))
                a.put("states/Banjo.state2", st(6)); a.put("states/Banjo.state2.png", pic(6)); a.put("states/Banjo.state", st(7)); a.put("states/Banjo.state.png", pic(7)); a.put("saves/Zelda.srm", v(8))
                val t = Trouble(at, how)
                try { pass(games(Faulty(a, t), Faulty(place, t), ba, "A")) } catch (_: Killed) { } catch (_: IOException) { }
                val label = "pass, $how after $at"
                val live = listOf(v(3), v(8), st(4), st(5), st(6), st(7))
                fun whole(where: String) { val all = a.all() + place.all(); live.forEachIndexed { i, x -> assertTrue("$label: $i is gone $where", all.has(x)) } }
                whole("after the cut")
                pass(games(a, place, ba, "A")); whole("after the next pass")
                fun same(p: String, x: ByteArray) { assertArrayEquals("$label: $p here", x, File(a.root, p).readBytes()); assertArrayEquals("$label: $p there", x, File(place.root, p).readBytes()) }
                same("saves/Banjo.srm", v(3)); same("saves/Zelda.srm", v(8)); same("states/Banjo.state2", st(6)); same("states/Banjo.state2.png", pic(6)); same("states/Banjo.state3", st(5)); same("states/Banjo.state3.png", pic(5))
                if (!t.hit) break
                at++
            }
            assertTrue("$how: only $at steps", at > 20)
        }
    }

    /**
     * Two devices, each with its own copy of the folder and Syncthing in between, which takes its time and makes clash
     * copies. Saves, starts, answers, cuts and lost connections in any order: a save is only ever gone when the player played on from it.
     */
    @Test fun twoDevicesAnyOrderNothingIsLost() {
        for (seed in 1L..(System.getenv("SYNC_SEEDS")?.toLong() ?: 20L)) {
            val r = Random(seed); val log = ArrayList<String>()
            val d = listOf(Device("Odin 2 Portal", space(), space()), Device("Pocket 5", space(), space()))
            val thing = Syncthing(d[0].place.root, d[1].place.root)
            val live = HashSet<Int>(); var next = 1
            fun holds(n: Int) = d.any { (it.data.all() + it.place.all()).has(v(n)) }
            repeat(18) {
                val x = d[r.nextInt(2)]
                when (r.nextInt(6)) {
                    0, 1 -> { // A play: starts, and what it starts from is played on.
                        x.start(r.nextBoolean())
                        val from = x.now?.let { n -> live.firstOrNull { v(it).contentEquals(n) } }
                        x.save(next); live += next; if (from != null) live -= from
                        log += "${x.name} plays $next from $from"; next++
                        if (r.nextBoolean()) x.start(r.nextBoolean())
                    }
                    2 -> { val t = Trouble(r.nextInt(14), Fault.entries[r.nextInt(4)]); log += "${x.name} starts, ${t.how} at ${t.at}"
                        try { x.start(r.nextBoolean(), t) } catch (_: Killed) { } catch (_: IOException) { } }
                    3 -> { log += "${x.name} starts"; x.start(r.nextBoolean()) }
                    else -> { log += "sync"; thing.run() }
                }
                for (n in live) assertTrue("seed $seed: $n is gone after\n${log.joinToString("\n")}", holds(n))
            }
            // Left alone they end up the same.
            repeat(8) { thing.run(); d[0].start(true); thing.run(); d[1].start(true) }
            assertArrayEquals("seed $seed\n${log.joinToString("\n")}", d[0].now, d[1].now)
            for (n in live) assertTrue("seed $seed, at the end: $n", holds(n))
        }
    }

    /** Keeps two folders the same by what each file was last time; both changed: one goes on, the other becomes a clash copy. */
    private class Syncthing(val a: File, val b: File) {
        private var last = emptyMap<String, String>(); private var n = 0
        private fun read(d: File) = d.walk().filter { it.isFile }.associate { it.relativeTo(d).path to it.readBytes() }
        private fun id(x: ByteArray?) = x?.let { java.util.Arrays.hashCode(it).toString() + it.size }
        fun run() {
            val x = read(a); val y = read(b)
            for (k in x.keys + y.keys) {
                val p = x[k]; val q = y[k]; val was = last[k]
                fun put(d: File, name: String, v: ByteArray?) { val f = File(d, name); if (v == null) f.delete() else { f.parentFile!!.mkdirs(); f.writeBytes(v) } }
                when {
                    id(p) == id(q) -> {}
                    id(q) == was -> put(b, k, p)
                    id(p) == was -> put(a, k, q)
                    p == null -> put(a, k, q)
                    q == null -> put(b, k, p)
                    else -> { // Changed on both.
                        val dot = k.lastIndexOf('.'); val clash = k.substring(0, dot) + ".sync-conflict-20261231-%06d-ABC1234".format(n++) + k.substring(dot)
                        put(a, clash, q); put(b, clash, q); put(b, k, p)
                    }
                }
            }
            last = read(a).mapValues { id(it.value)!! }
        }
    }
}
