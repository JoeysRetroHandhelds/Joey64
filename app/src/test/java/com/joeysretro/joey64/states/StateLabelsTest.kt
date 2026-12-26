package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.saves.AppBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Whose label a state has after an import or a restore, and what happens when that can't be told. */
class StateLabelsTest {
    @get:Rule val tmp = TemporaryFolder()

    private class Space(val real: DirSpace) : FileSpace by real {
        var refused: String? = null; var states = true; var empty = false
        override fun listKnown(dir: List<String>) = if (empty && dir == StateLabels.DIR) emptyList() else if (!states && dir == listOf("states")) null else real.listKnown(dir)
        override fun openRead(path: List<String>): InputStream? = if (path.last() == refused) null else real.openRead(path)
    }
    private val space by lazy { Space(DirSpace(tmp.newFolder())) }
    private val pin = StateLabels.Label("Mine", true)
    private fun file(n: String) = File(space.real.root, n)
    private fun put(n: String, text: String) { file(n).parentFile!!.mkdirs(); file(n).writeText(text) }

    @Test fun anOlderCopyOfALabelDoesNotAnswerForOneThatCantBeRead() {
        put("states/A.state", "state"); assertTrue(StateLabels.write(space, "A", 1, 5, pin))
        put("states/labels/A.state.json.joey64-old", """{"name":"Before","pinned":false,"size":5}""")
        assertEquals(pin, StateLabels.read(space, "A", 1, 5))
        space.refused = "A.state.json"
        assertEquals(StateLabels.UNKNOWN, StateLabels.read(space, "A", 1, 5))
        assertTrue(file("states/labels/A.state.json").delete())
        assertEquals("alone it's the label", "Before", StateLabels.read(space, "A", 1, 5)?.name)
        space.empty = true
        assertEquals("a folder listed as empty is looked into by name", "Before", StateLabels.read(space, "A", 1, 5)?.name)
    }

    @Test fun anImportGoesOnlyWhereNothingIs() {
        assertEquals(StateLabels.Place("A.state", true), StateLabels.placeFor(space, "A.state"))
        put("states/A.state", "state"); put("states/A.state1", "other")
        assertEquals(StateLabels.Place("A.state", false), StateLabels.placeFor(space, "A.state"))
        assertTrue(StateLabels.write(space, "A", 1, 5, pin))
        assertEquals(StateLabels.Place("A.state2", true), StateLabels.placeFor(space, "A.state"))
        space.refused = "A.state.json"
        assertEquals(StateLabels.Place("A.state2", true), StateLabels.placeFor(space, "A.state"))
        space.states = false
        assertTrue(try { StateLabels.placeFor(space, "A.state"); false } catch (_: IOException) { true })
    }

    private fun restore(vararg files: Pair<String, String>) = AppBackup.StateRestore(space).let { r ->
        files.map { (n, text) -> if (n.endsWith(".json")) { r.label(text.byteInputStream(), n); true } else r.state(text.byteInputStream(), n) }
    }
    private val theirs = """{"name":"Theirs","pinned":false,"size":5}"""

    @Test fun aRestoredStateHasItsOwnLabelOrNone() {
        put("states/A.state", "state"); assertTrue(StateLabels.write(space, "A", 1, 5, pin))
        restore("A.state" to "state")
        assertEquals("the same state keeps the one it has", pin, StateLabels.read(space, "A", 1, 5))
        restore("A.state" to "other")
        assertNull(StateLabels.read(space, "A", 1, 5))
        for (order in listOf(listOf(0, 1), listOf(1, 0))) {
            assertTrue(StateLabels.write(space, "A", 1, 5, pin))
            val all = listOf("A.state.json" to theirs, "A.state" to "third")
            restore(*order.map { all[it] }.toTypedArray())
            assertEquals("third", file("states/A.state").readText()); assertEquals("Theirs", StateLabels.read(space, "A", 1, 5)?.name)
        }
    }

    @Test fun aStateHereThatCantBeReadStaysWithItsPin() {
        put("states/A.state", "state"); assertTrue(StateLabels.write(space, "A", 1, 5, pin))
        space.refused = "A.state"
        assertEquals(listOf(false), restore("A.state" to "other"))
        space.refused = null
        assertEquals("state", file("states/A.state").readText()); assertEquals(pin, StateLabels.read(space, "A", 1, 5))
    }

    @Test fun aLabelWhoseStateWasLeftOutStaysOut() {
        put("states/A.state", "state"); assertTrue(StateLabels.write(space, "A", 1, 5, pin))
        restore("A.state.json" to theirs)
        assertEquals(pin, StateLabels.read(space, "A", 1, 5))
        restore("A.state1.json" to theirs, "A.state2" to "third")
        assertEquals(pin, StateLabels.read(space, "A", 1, 5)); assertFalse(file("states/labels/A.state1.json").exists())
    }
}
