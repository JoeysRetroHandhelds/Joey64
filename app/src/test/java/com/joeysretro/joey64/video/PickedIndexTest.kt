package com.joeysretro.joey64.video

import android.database.Cursor
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class PickedIndexTest {
    private val preset = listOf("a","crt.slangp","text/plain")
    private fun cursor(vararg rows: List<String?>): Cursor {
        var pos = -1
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Cursor::class.java)) { _, method, args ->
            when (method.name) {
                "getColumnIndex" -> 3
                "moveToNext" -> ++pos < rows.size
                "getString" -> rows[pos][args[0] as Int]
                "isNull" -> false
                "getLong" -> 19L
                else -> error(method.name)
            }
        } as Cursor
    }
    @Test fun loadingOrErrorBeforeOrAfterRowsNeverBecomesAList() {
        assertNull(pickedEntries(cursor(preset)) { true })
        var count = 0
        assertNull(pickedEntries(cursor(preset)) { ++count == 2 })
        assertEquals(19L, pickedEntries(cursor(preset)) { false }!!["crt.slangp"]!!.size)
        assertTrue(pickedEntries(cursor()) { false }!!.isEmpty())
    }
    @Test fun malformedOrDuplicateRowsCannotPublishAPrefix() {
        for (bad in listOf(null, "", "..", ".", "x/y", "x\\y", "crt.slangp")) {
            assertNull(pickedEntries(cursor(preset,listOf("b",bad,"text/plain"))) { false })
        }
    }
    @Test fun missingSubtreeAndCycleAreIncomplete() {
        val root = mapOf("dir" to PickedEntry("sub",true))
        assertFalse(walkPicked("root",{ if (it=="root") root else null }) {})
        assertFalse(walkPicked("root",{ root }) {})
        val files = mutableListOf<String>()
        assertTrue(walkPicked("root",{ if (it=="root") root else mapOf("x.cfg" to PickedEntry("f",false)) }) { files.add(it) })
        assertEquals(listOf("dir/x.cfg"),files)
    }
    @Test fun refreshKeepsPreviousIndexUntilCompleteOrEmptySuccess() {
        val index = PickedIndex()
        var stored = listOf("old")
        index.selected()
        assertTrue(index.refresh)
        assertFalse(index.finish(index.begin(),false) { stored = emptyList() })
        assertFalse(index.refresh)
        assertEquals(listOf("old"),stored)
        assertTrue(index.finish(index.begin(),true) { stored = emptyList() })
        assertTrue(stored.isEmpty())
    }
    @Test fun previousSelectionCannotCancelNewRefresh() {
        val index = PickedIndex()
        val stale = index.begin()
        index.selected()
        assertFalse(index.finish(stale,true) { error("overwritten") })
        assertTrue(index.refresh)
        val first = index.begin()
        val latest = index.begin()
        assertFalse(index.finish(first,true) { error("overwritten") })
        assertTrue(index.finish(latest,true) {})
    }
}
