package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.launcher.library.RetroArchImport
import com.joeysretro.joey64.launcher.storage.RetroArchSaves.Step
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Game saves kept the same in Joey64 and RetroArch: nothing goes without a backup, and two changed copies wait for an answer. */
class RetroArchSavesTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var joey: DirSpace
    private lateinit var retro: DirSpace
    private val notes = object : RetroArchSaves.Notes {
        val kept = HashMap<String, String>()
        override fun get(key: String) = kept[key]
        override fun put(key: String, value: String?) { if (value == null) kept.remove(key) else kept[key] = value }
    }
    private val home = listOf("saves", "Mupen64Plus-Next")
    private val name = "Mario Kart 64 (USA).srm"
    private lateinit var link: RetroArchSaves.Link

    @Before fun set() {
        joey = DirSpace(tmp.newFolder("joey")); retro = DirSpace(tmp.newFolder("retro"))
        link = RetroArchSaves.Link(joey, retro, home, notes, tmp.newFolder("temp"))
    }

    @Test fun sweepOnlyOurEarlierPartUnderTheRetroArchTree() {
        val old = theirs("$name.1a2b3c4d.joey64-part").put(byteArrayOf(1))
        val other = theirs("$name.11223344.joey64-part").put(byteArrayOf(2))
        val current = theirs("$name.aabbccdd.joey64-part").put(byteArrayOf(3))
        val game = theirs().put(save(4))
        val path = home + old.name
        PartNotes.open(tmp.newFile("parts.txt").apply { writeText(path.joinToString("/")) })
        PartNotes.begin(home + current.name)
        assertEquals(1, com.joeysretro.joey64.sync.SyncCenter.sweepParts(joey, null, retro))
        assertFalse(old.exists())
        assertFalse(path in PartNotes.left())
        assertTrue(other.exists())
        assertTrue(current.exists())
        assertArrayEquals(save(4), game.readBytes())
        PartNotes.end(home + current.name)
    }

    private fun save(seed: Int) = ByteArray(RetroArchImport.N64_SRM_SIZE.toInt()) { (it * 31 + seed).toByte() }
    private fun mine(n: String = name) = File(joey.root, "saves/$n")
    private fun theirs(n: String = name) = File(retro.root, "saves/Mupen64Plus-Next/$n")
    private fun File.put(b: ByteArray) = apply { parentFile!!.mkdirs(); writeBytes(b) }
    private fun backups() = File(joey.root, "backups").listFiles().orEmpty().filter { it.name.endsWith(".srm") }.map { it.readBytes() }
    private fun kept(b: ByteArray) = backups().any { it.contentEquals(b) }

    @Test fun decidesByWhatBothHadLast() {
        assertEquals(Step.None, RetroArchSaves.decide(null, null, "a"))
        assertEquals(Step.Same, RetroArchSaves.decide("a", "a", null))
        assertEquals(Step.ToRetroArch, RetroArchSaves.decide("a", null, null))
        assertEquals(Step.ToApp, RetroArchSaves.decide(null, "a", null))
        assertEquals(Step.ToRetroArch, RetroArchSaves.decide("b", "a", "a"))
        assertEquals(Step.ToApp, RetroArchSaves.decide("a", "b", "a"))
        assertEquals(Step.Ask, RetroArchSaves.decide("a", "b", null))
        assertEquals(Step.Ask, RetroArchSaves.decide("b", "c", "a"))
    }

    @Test fun theFirstPickCopiesBothWaysAndAsksAboutTheRest() {
        mine("Super Mario 64 (USA).srm").put(save(1))
        theirs("Banjo-Kazooie (USA).srm").put(save(2))
        mine().put(save(3)); theirs().put(save(4))
        mine("Same.srm").put(save(5)); theirs("Same.srm").put(save(5))
        val names = theirs().parentFile!!.list()!!.toList()
        assertEquals(listOf(name), link.clashes(names).map { it.name })
        assertFalse(theirs("Super Mario 64 (USA).srm").exists()) // looking writes nothing
        val done = link.syncAll(names, mapOf(name to true))
        assertEquals(RetroArchSaves.Outcome(emptyList(), 1, 2, emptyList()), done)
        assertArrayEquals(save(1), theirs("Super Mario 64 (USA).srm").readBytes())
        assertArrayEquals(save(2), mine("Banjo-Kazooie (USA).srm").readBytes())
        assertArrayEquals(save(4), mine().readBytes())
        assertTrue(kept(save(3)))
        assertEquals(1, backups().size)
    }

    @Test fun theOneThatChangedGoesOverTheOther() {
        mine().put(save(1)); link.sync(name)
        theirs().put(save(2))
        assertEquals(Step.ToApp, link.sync(name).first)
        assertArrayEquals(save(2), mine().readBytes()); assertTrue(kept(save(1)))
        mine().put(save(3))
        assertEquals(Step.ToRetroArch, link.sync(name).first)
        assertArrayEquals(save(3), theirs().readBytes())
        assertEquals(1, backups().size) // that copy was only an older one of Joey64's
        assertEquals(Step.Same, link.sync(name).first)
    }

    @Test fun bothChangedWaitsAndTheOtherIsKept() {
        mine().put(save(1)); link.sync(name)
        mine().put(save(2)); theirs().put(save(3))
        val (step, clash) = link.sync(name)
        assertEquals(Step.Ask, step); assertEquals(name, clash!!.name)
        assertArrayEquals(save(2), mine().readBytes()); assertArrayEquals(save(3), theirs().readBytes())
        link.sync(name, use = false)
        assertArrayEquals(save(2), theirs().readBytes()); assertTrue(kept(save(3)))
    }

    @Test fun aGameBeingPlayedKeepsItsCopy() {
        mine().put(save(1)); link.sync(name)
        theirs().put(save(2))
        assertEquals(Step.None, link.sync(name, playing = true).first)
        assertArrayEquals(save(1), mine().readBytes())
        mine().put(save(3))
        assertEquals(Step.Ask, link.sync(name, playing = true).first)
        assertArrayEquals(save(2), theirs().readBytes())
    }

    @Test fun aCutOffSaveIsNeverCopied() {
        mine().put(save(1)); link.sync(name)
        theirs().put(ByteArray(0)); mine().put(save(2))
        assertEquals(listOf(name), link.syncAll(listOf(name)).failed)
        assertArrayEquals(save(2), mine().readBytes()); assertEquals(0L, theirs().length())
    }

    @Test fun deletingTakesBothOnlyWhileTheyMatch() {
        mine().put(save(1)); link.sync(name)
        mine().delete(); link.deleted(name)
        assertFalse(theirs().exists()); assertTrue(kept(save(1)))
        mine().put(save(1)); link.sync(name)
        theirs().put(save(2)); mine().delete(); link.deleted(name)
        assertArrayEquals(save(2), theirs().readBytes())
    }

    @Test fun findsWhereRetroArchKeepsThem() {
        fun place(picked: List<String> = emptyList(), make: (File) -> Unit): RetroArchImport.SavePlace? {
            val root = tmp.newFolder(); make(root); return RetroArchImport.savePlace(DirSpace(root), picked)
        }
        assertEquals(home, place { File(it, "saves").mkdirs() }!!.home)
        assertEquals(listOf("saves"), place { File(it, "saves/a.srm").put(save(1)) }!!.home)
        assertEquals(listOf("saves", "n64"), place { File(it, "saves/n64/a.srm").put(save(1)) }!!.home)
        assertEquals(listOf("saves", "Mupen64Plus-Next"), place { File(it, "saves/Mupen64Plus-Next").mkdirs(); File(it, "saves/Snes9x").mkdirs() }!!.home)
        assertEquals(listOf("Mupen64Plus-Next"), place(listOf("RetroArch", "saves")) { }!!.home)
        assertEquals(emptyList<String>(), place(listOf("RetroArch", "saves", "Mupen64Plus-Next")) { }!!.home)
        assertEquals(listOf("RetroArch", "saves", "Mupen64Plus-Next"), place { File(it, "RetroArch/saves").mkdirs() }!!.home)
        // Another system's .srm, a folder that isn't RetroArch's.
        assertNull(place { File(it, "Pictures").mkdirs(); File(it, "a.srm").put(ByteArray(8192)) })
    }

    @Test fun aCopyInAnotherFolderStaysThere() {
        val other = File(retro.root, "saves/n64/$name").put(save(1))
        mine().put(save(1))
        link.found(name, listOf("saves", "n64", name)); link.sync(name)
        mine().put(save(2)); link.sync(name)
        assertArrayEquals(save(2), other.readBytes()); assertFalse(theirs().exists())
    }
}
