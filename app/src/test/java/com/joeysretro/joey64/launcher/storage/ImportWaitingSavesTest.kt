package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.states.QuitStage
import com.joeysretro.joey64.states.SlotSaves
import com.joeysretro.joey64.states.StateSlots
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** An import plans only once every save waiting in Joey64's own storage is in the data folder ([SaveTransfer.readyForImport]). */
class ImportWaitingSavesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val game = "Game (USA)"
    private lateinit var data: File
    private lateinit var quit: File
    private lateinit var own: File
    private lateinit var work: File
    private var writable = true
    private val folder: FileSpace by lazy {
        val real = DirSpace(data)
        object : FileSpace by real {
            override fun openWrite(path: List<String>) = if (writable) real.openWrite(path) else throw IOException("read only")
            override fun rename(path: List<String>, newName: String) = writable && real.rename(path, newName)
            override fun delete(path: List<String>) = writable && real.delete(path)
        }
    }
    private val marks = object : SrmSync.Stamps {
        val n = HashMap<String, Long>(); val t = HashMap<String, String>()
        override fun get(key: String) = n[key] ?: -1L
        override fun put(key: String, at: Long) { n[key] = at }
        override fun text(key: String): String? = t[key]
        override fun putText(key: String, value: String?) { if (value == null) t.remove(key) else t[key] = value }
    }
    private lateinit var slots: SlotSaves

    @Before fun setUp() {
        data = tmp.newFolder("data"); quit = tmp.newFolder("quitsave"); own = tmp.newFolder("slotsave"); work = tmp.newFolder("saves")
        File(data, "states").mkdirs(); File(data, "saves").mkdirs()
        slots = SlotSaves(folder, game, File(own, game), Any(), SlotSaves.Shared(), { c, _ -> c })
        slots.lookAtAll(folder.list(listOf("states")).associateBy { it.name })
    }

    /** What readyForImport does, on these folders. */
    private fun ready(await: () -> Boolean = { true }) = SaveTransfer.checked { SaveTransfer.settle(await,
        { SrmSync.pushAllIn(folder, work, marks, skipEmpty = true) },
        { if (writable) QuitStage.waitingIn(quit).forEach { QuitStage.clear(File(quit, it)) }; slots.commitAll { _, _ -> } },
        { (QuitStage.waitingIn(quit) + SlotSaves.waitingIn(own)).isNotEmpty() }) }

    private fun files() = data.walkTopDown().filter { it.isFile }.map { it.relativeTo(data).invariantSeparatorsPath }.sorted().toList()

    @Test fun nothingWaitingGoesStraightOn() {
        assertTrue(ready())
        assertEquals(emptyList<String>(), files())
    }

    @Test fun aWriterThatDoesNotEndStopsItBeforeAnythingMoves() {
        slots.stage(2, ByteArray(500) { 1 }, null, null, null, 1_700_000_000_000L)
        File(work, "$game.srm").writeBytes(ByteArray(64) { 5 })
        assertFalse(ready { false })
        assertEquals(emptyList<String>(), files())
        assertEquals(listOf(game), SlotSaves.waitingIn(own))
    }

    @Test fun aQuitSaveThatCannotBeCopiedStopsIt() {
        assertTrue(QuitStage.write(File(quit, game), ByteArray(500) { 2 }, null, null, 1234L, 3))
        writable = false
        assertFalse(ready())
        assertEquals(listOf(game), QuitStage.waitingIn(quit))
        writable = true
        assertTrue(ready())
    }

    @Test fun aSaveByHandThatCannotBeCopiedStopsItAndIsThereOnceOnTheRetry() {
        assertTrue(slots.stage(2, ByteArray(500) { 3 }, null, null, null, 1_700_000_000_000L))
        writable = false
        assertFalse(ready())
        assertTrue(QuitStage.waitingIn(quit).isEmpty()) // asking only for quit saves would have let it through
        assertEquals(listOf(game), SlotSaves.waitingIn(own))
        assertEquals(emptyList<String>(), files())
        writable = true
        assertTrue(ready())
        val name = "states/" + StateSlots.fileName(game, 2)
        assertEquals(listOf(name), files())
        assertTrue(ready())
        assertEquals(listOf(name), files())
    }

    @Test fun anInGameSaveThatCannotBeCopiedStopsItAndAnEmptyOneDoesNot() {
        val srm = File(work, "$game.srm")
        srm.writeBytes(ByteArray(0))
        assertTrue(ready())
        srm.writeBytes(ByteArray(64) { 7 })
        writable = false
        assertFalse(ready())
        writable = true
        assertTrue(ready())
        assertEquals(listOf("saves/$game.srm"), files())
    }

    @Test fun theWorkingCopyThatCouldNotGoIsNamed() {
        val srm = File(work, "$game.srm"); srm.writeBytes(ByteArray(64) { 7 })
        File(work, "Other.srm").writeBytes(ByteArray(0))
        writable = false
        val left = ArrayList<File>()
        assertFalse(SrmSync.pushAllIn(folder, work, marks, skipEmpty = true, left = left))
        assertEquals(listOf(srm), left)
        writable = true; left.clear()
        assertTrue(SrmSync.pushAllIn(folder, work, marks, skipEmpty = true, left = left))
        assertTrue(left.isEmpty())
    }

    @Test fun aCheckThatThrowsIsNotReady() = assertFalse(SaveTransfer.checked { throw IOException("gone") })
}
