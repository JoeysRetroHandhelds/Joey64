package com.joeysretro.joey64.sync

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.PartNotes
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** A server that takes requests and says nothing, and what a run that ended halfway left. */
class SlowPlaceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dav = FakeDav()
    @After fun end() { dav.hangs = false; dav.close(); PartNotes.open(File(tmp.root, "none.txt")) }
    private val game = "F-ZERO X (USA)"
    private fun place(quick: Boolean) = WebDavPlace(WebDavPlace.address(dav.url)!!, WebDavPlace.auth("sam", "app pass"), "aaaa.part", File(tmp.root, "t"), quick)
    private fun save(n: Int) = ByteArray(296960) { (it * n).toByte() }

    @Test fun aStartWaitsTwoSecondsAtMost() {
        val files = tmp.newFolder(); val f = File(files, "saves/$game.srm").apply { parentFile!!.mkdirs() }; val book = File(tmp.root, "b.json")
        fun games(quick: Boolean) = place(quick).let { SyncGames(DirSpace(files), it, SyncBook(book), File(tmp.root, "t"), DeviceNotes(it, File(tmp.root, "t"), "A", "aaaa")) }
        f.writeBytes(save(1)); SyncGames.Result().let { assertTrue(games(false).atStart(f.name, { _, _ -> fail(); SyncAsk.Answer.Back }, it)); assertFalse(it.offline) }
        f.writeBytes(save(3)); val asked = dav.count
        // From the first request on, and from a later one.
        for (from in listOf(0, 2)) {
            val at = dav.count + from
            dav.before = { _, _ -> if (dav.count > at) dav.hangs = true }
            val r = SyncGames.Result(); val t = System.nanoTime()
            assertTrue(games(true).atStart(f.name, { q, _ -> fail("asked $q"); SyncAsk.Answer.Back }, r))
            val ms = (System.nanoTime() - t) / 1_000_000
            assertTrue("$ms ms", ms < 2_900); assertTrue(r.offline); assertArrayEquals(save(3), f.readBytes())
            dav.before = { _, _ -> }; dav.hangs = false
        }
        assertTrue(dav.count > asked)
        // It goes once the server answers again.
        assertTrue(games(false).atStart(f.name, { _, _ -> fail(); SyncAsk.Answer.Back }, SyncGames.Result()))
        assertArrayEquals(save(3), dav.files["/dav/Joey64/saves/$game.srm"])
    }

    @Test fun anEarlierRunsUnfinishedFilesGoAndNoOthers() {
        val root = tmp.newFolder(); val space = DirSpace(root); val notes = File(tmp.root, "parts.txt")
        File(root, "saves").mkdirs()
        val ours = File(root, "saves/$game.srm.1a2b3c4d.joey64-part").apply { writeText("half") }
        val theirs = File(root, "saves/$game.srm.9f8e7d6c.joey64-part").apply { writeText("half") }
        val save = File(root, "saves/$game.srm").apply { writeBytes(save(1)) }
        notes.writeText("saves/${ours.name}\nsaves/${save.name}\nparts/aaaa.part")
        PartNotes.open(notes)
        // A folder that isn't there now: it stays noted.
        assertEquals(0, PartNotes.sweep(emptyList(), all = false)); assertTrue(ours.exists())
        PartNotes.begin(listOf("saves", "now.srm.00000000.joey64-part")); File(root, "saves/now.srm.00000000.joey64-part").writeText("x")
        assertEquals(1, PartNotes.sweep(listOf(space), all = true))
        assertFalse(ours.exists()); assertTrue(theirs.exists()); assertTrue(save.exists()); assertTrue(File(root, "saves/now.srm.00000000.joey64-part").exists())
        // The one on the server.
        dav.folders += listOf("/dav/Joey64", "/dav/Joey64/parts"); dav.set("/dav/Joey64/parts/aaaa.part", save(2)); dav.set("/dav/Joey64/parts/bbbb.part", save(2))
        place(false).sweep()
        assertEquals(setOf("/dav/Joey64/parts/bbbb.part"), dav.files.keys.toSet())
        assertFalse(listOf("parts", "aaaa.part") in PartNotes.left())
    }

    @Test fun aFileThatArrivedLeavesNoNote() {
        val notes = File(tmp.root, "parts2.txt"); PartNotes.open(notes)
        val root = tmp.newFolder(); val from = tmp.newFile().apply { writeBytes(save(1)) }; val there = FolderPlace(DirSpace(root)) { true }
        val got = Got(FolderPlace.hex(java.security.MessageDigest.getInstance("SHA-256").digest(save(1))), com.joeysretro.joey64.launcher.storage.SaveCheck.Sum.of(save(1)), 0L)
        assertTrue(there.put(listOf("saves", "$game.srm"), from, got, null))
        assertEquals("", notes.readText()); assertEquals(listOf("$game.srm"), File(root, "saves").list()!!.toList())
    }
}
