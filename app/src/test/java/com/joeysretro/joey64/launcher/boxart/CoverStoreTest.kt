package com.joeysretro.joey64.launcher.boxart

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SpaceEntry
import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** One copy of each cover, and the data folder's is the truth. A picture here is any text that starts with "jpg". */
class CoverStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var own: File
    private lateinit var card: File
    private val changed = ArrayList<String>()

    @Before fun folders() { own = tmp.newFolder("own"); card = tmp.newFolder("card"); File(card, "saves").mkdirs() }

    private fun store(folder: FileSpace? = DirSpace(card), may: () -> Boolean = { true }) =
        CoverStore(DirSpace(own), folder, { String(it).startsWith("jpg") }, may) { changed += it }
    private fun File.put(name: String, text: String) = File(this, "boxart/$name").run { parentFile!!.mkdirs(); writeText(text) }
    private fun File.text(name: String) = File(this, "boxart/$name").takeIf { it.isFile }?.readText()
    private fun CoverStore.text(name: String) = read(name)?.let { String(it) }
    /** Every cover file in [dir], but the gallery's mark. */
    private fun covers(dir: File) = File(dir, "boxart").walk().filter { it.isFile && it.name != ".nomedia" }.map { it.relativeTo(File(dir, "boxart")).invariantSeparatorsPath }.toSet()

    /** A card that is out: nothing there, nothing goes in. */
    private inner class Gone(val real: FileSpace = DirSpace(card), var out: Boolean = true) : FileSpace by real {
        override fun list(dir: List<String>): List<SpaceEntry> = if (out) emptyList() else real.list(dir)
        override fun listKnown(dir: List<String>) = if (out) null else real.listKnown(dir)
        override fun exists(path: List<String>) = !out && real.exists(path)
        override fun openRead(path: List<String>): InputStream? = if (out) null else real.openRead(path)
        override fun openDirect(path: List<String>): InputStream? = openRead(path)
        override fun openWrite(path: List<String>) = if (out) throw IOException("out") else real.openWrite(path)
        override fun rename(path: List<String>, newName: String) = !out && real.rename(path, newName)
        override fun delete(path: List<String>) = !out && real.delete(path)
    }

    @Test fun withoutAFolderCoversStayHere() {
        val s = store(null)
        assertTrue(s.put("a.jpg", "jpg1".toByteArray())); assertTrue(s.put("a.jpg", "jpg2".toByteArray()))
        assertEquals("jpg2", s.text("a.jpg")); assertEquals(setOf("a.jpg"), covers(own))
        assertFalse(s.deleted("b.jpg")); assertFalse(s.has("b.jpg"))
    }

    @Test fun aNewCoverIsOnlyInTheFolder() {
        val s = store()
        assertTrue(s.put("a.jpg", "jpg1".toByteArray())); assertTrue(s.put("custom/a.jpg", "jpgC".toByteArray()))
        assertEquals(emptySet<String>(), covers(own)); assertEquals(setOf("a.jpg", "custom/a.jpg"), covers(card))
        assertTrue(File(card, "boxart/.nomedia").exists())
        s.put("a.jpg", "jpg2".toByteArray())
        assertEquals("jpg2", card.text("a.jpg")); assertEquals(setOf("a.jpg", "custom/a.jpg"), covers(card))
    }

    @Test fun coversFromBeforeLeaveOnlyOnceTheFolderHasAWholeOne() {
        own.put("same.jpg", "jpgS"); card.put("same.jpg", "jpgS")
        own.put("missing.jpg", "jpgM")
        own.put("replaced.jpg", "jpgOld"); card.put("replaced.jpg", "jpgMine")
        own.put("broken.jpg", "jpgB"); card.put("broken.jpg", "cut off")
        own.put("custom/c.jpg", "jpgC")
        own.put("rooms/r.jpg", "jpgR"); own.put("joey64-covers.tsv", "index")
        assertEquals(0, store().settle())
        assertEquals(setOf("rooms/r.jpg", "joey64-covers.tsv"), covers(own))
        assertEquals("jpgM", card.text("missing.jpg")); assertEquals("jpgMine", card.text("replaced.jpg"))
        assertEquals("jpgB", card.text("broken.jpg")); assertEquals("jpgC", card.text("custom/c.jpg"))
    }

    @Test fun theLaterWholeCustomPictureWinsInEitherPlace() {
        for (name in listOf("custom/a.jpg", "custom/b.jpg", "custom/c.jpg", "d.jpg")) {
            own.put(name, if (name == "custom/c.jpg") "broken" else "jpgLocal")
            card.put(name, "jpgFolder")
            val older = if (name == "custom/b.jpg") own else card
            assertTrue(File(older, "boxart/$name").setLastModified(1_600_000_000_000L))
        }
        assertEquals(0, store().settle())
        assertEquals("jpgLocal", card.text("custom/a.jpg"))
        assertEquals("jpgFolder", card.text("custom/b.jpg"))
        assertEquals("jpgFolder", card.text("custom/c.jpg"))
        assertEquals("jpgFolder", card.text("d.jpg"))
        assertTrue(covers(own).isEmpty())
    }

    @Test fun twoCustomPicturesOfTheSameAgeBothStay() {
        for (i in 1..8) for (dir in listOf(own, card)) {
            dir.put("custom/$i.jpg", "jpg" + dir.name)
            assertTrue(File(dir, "boxart/custom/$i.jpg").setLastModified(1_600_000_000_000L))
        }
        var visited = 0
        assertEquals(8, store().settle { visited++; true })
        assertEquals(8, visited)
        assertEquals("jpgown", own.text("custom/1.jpg"))
        assertEquals("jpgcard", card.text("custom/1.jpg"))
    }

    @Test fun aCopyThatReadsBackWrongKeepsTheOneHere() {
        own.put("a.jpg", "jpgA")
        val real = DirSpace(card)
        val bad = object : FileSpace by real { override fun openDirect(path: List<String>): InputStream? = "junk".byteInputStream() }
        assertEquals(1, store(bad).settle())
        assertEquals("jpgA", own.text("a.jpg"))
    }

    @Test fun stoppedHalfwayEveryCoverStillShows() {
        for (i in 1..6) own.put("$i.jpg", "jpg$i")
        var n = 0
        val s = store()
        assertEquals(4, s.settle { n++ < 2 })
        for (i in 1..6) assertEquals("jpg$i", s.text("$i.jpg"))
        assertEquals(6, covers(own).size + covers(card).size)
        assertEquals(0, s.settle()); assertEquals(6, covers(card).size)
    }

    @Test fun aCardThatIsOutDeletesAndMarksNothing() {
        card.put("a.jpg", "jpgA"); own.put("b.jpg", "jpgB")
        val g = Gone(out = false); val s = store(g)
        s.refresh(); changed.clear()
        g.out = true
        assertNull(s.names()); assertFalse(s.refresh()); assertEquals(1, s.settle())
        assertEquals(emptyList<String>(), changed)
        assertFalse(s.deleted("a.jpg")); assertTrue(s.has("a.jpg")); assertEquals("jpgB", s.text("b.jpg"))
        // A cover picked meanwhile shows, and goes in over the old one when the card is back.
        assertTrue(s.put("a.jpg", "jpgNew".toByteArray())); assertEquals("jpgNew", s.text("a.jpg")); assertEquals("jpgA", card.text("a.jpg"))
        g.out = false
        assertEquals(0, s.settle()); assertEquals("jpgNew", card.text("a.jpg")); assertEquals(emptySet<String>(), covers(own))
    }

    @Test fun aFolderThatSuddenlyListsNothingSaysNothing() {
        card.put("a.jpg", "jpgA")
        val real = DirSpace(card); var empty = false
        val s = store(object : FileSpace by real { override fun listKnown(dir: List<String>) = if (empty) emptyList() else real.listKnown(dir) })
        s.refresh(); changed.clear(); empty = true
        assertFalse(s.refresh()); assertFalse(s.deleted("a.jpg")); assertEquals(emptyList<String>(), changed)
    }

    @Test fun aFileReplacedOrDeletedInTheFolderCounts() {
        card.put("a.jpg", "jpgA"); card.put("b.jpg", "jpgB"); card.put("c.jpg", "jpgC")
        val s = store()
        assertTrue(s.refresh()); assertEquals(emptyList<String>(), changed)
        assertFalse(s.refresh())
        card.put("a.jpg", "jpg another"); File(card, "boxart/b.jpg").delete()
        assertTrue(s.refresh()); assertEquals(setOf("a.jpg", "b.jpg"), changed.toSet())
        assertEquals("jpg another", s.text("a.jpg")); assertNull(s.text("b.jpg"))
        assertTrue(s.deleted("b.jpg")); assertFalse(s.has("b.jpg")); assertFalse(s.deleted("a.jpg"))
    }

    @Test fun ourOwnWriteIsNoChangeAtTheNextLook() {
        card.put("a.jpg", "jpgA")
        val s = store(); s.refresh()
        s.put("b.jpg", "jpgB".toByteArray()); changed.clear()
        s.refresh(); assertEquals(emptyList<String>(), changed); assertTrue(s.has("b.jpg"))
    }

    @Test fun nothingGoesInWhileTheFolderChanges() {
        own.put("old.jpg", "jpgO")
        val s = store(may = { false })
        assertTrue(s.put("a.jpg", "jpgA".toByteArray())); assertEquals(2, s.settle())
        assertEquals("jpgA", s.text("a.jpg")); assertEquals(emptySet<String>(), covers(card))
        // Back to Joey64's own storage with it: the waiting one is a cover like any other.
        val back = store(null)
        assertEquals(0, back.settle()); assertEquals(setOf("old.jpg", "a.jpg"), covers(own)); assertEquals("jpgA", back.text("a.jpg"))
    }

    @Test fun droppedAndMovedChosenPicturesGoEverywhere() {
        card.put("custom/a.jpg", "jpgA"); own.put("custom/a.jpg", "jpgA")
        val s = store(); s.refresh()
        s.move("custom/a.jpg", "custom/b.jpg")
        assertEquals("jpgA", s.text("custom/b.jpg")); assertNull(s.text("custom/a.jpg"))
        s.drop("custom/b.jpg")
        assertEquals(emptySet<String>(), covers(own) + covers(card))
    }
}
