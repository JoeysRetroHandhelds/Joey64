package com.joeysretro.joey64.launcher.storage

import android.database.Cursor
import com.joeysretro.joey64.launcher.storage.TreeSpace.Child
import com.joeysretro.joey64.launcher.storage.TreeSpace.Companion.readChildren
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class ProviderListingTest {
    private val save = listOf("42", "game.srm", "application/octet-stream")
    private fun cursor(vararg rows: List<String?>): Cursor {
        var pos = -1
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Cursor::class.java)) { _, method, args ->
            when (method.name) {
                "moveToNext" -> ++pos < rows.size
                "getString" -> rows[pos][args[0] as Int]
                "getCount" -> rows.size
                "isNull" -> true
                else -> error(method.name)
            }
        } as Cursor
    }

    @Test fun loadingRowsMustNotLookComplete() {
        assertNull(readChildren(cursor(save)) { true })
    }

    @Test fun lateErrorMustNotPublishAnEmptyFolder() {
        var reads = 0
        assertNull(readChildren(cursor()) { ++reads > 1 })
    }

    @Test fun missingNameCannotHideAnExistingSave() {
        assertNull(readChildren(cursor(save, listOf("43", null, "file"))) { false })
    }

    @Test fun missingIdsOrTypesMustNotMasqueradeAsFiles() {
        for (column in 0..2) for (missing in listOf(null,"")) {
            val row = save.mapIndexed { i, value -> if (i == column) missing else value }
            assertNull(readChildren(cursor(save,row)) { false })
        }
    }

    @Test fun completeAndEmptyResultsRemainDistinctFromFailure() {
        assertEquals(emptyList<Child>(), readChildren(cursor()) { false })
        assertEquals(listOf(Child("42", SpaceEntry("game.srm",false,0,0))), readChildren(cursor(save)) { false })
    }
}
