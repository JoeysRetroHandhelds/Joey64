package com.joeysretro.joey64.launcher.storage

import android.database.Cursor
import com.joeysretro.joey64.launcher.storage.TreeSpace.Child
import com.joeysretro.joey64.launcher.storage.TreeSpace.Companion.readChildren
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class ProviderListingTest {
    private val source = Child("1",SpaceEntry("progress",false,10,0))
    private val target = Child("2",SpaceEntry("previous",false,10,0))

    @Test fun failedListOrAmbiguousSourceNeverMutatesOrReportsSuccess() {
        for (to in listOf(null,"previous")) {
            for (rows in listOf(null, listOf(source,source.copy(docId="3")))) {
                assertFalse(TreeSpace.changeListedChild(rows,"progress",to,{ source }) { error("mutation") })
            }
        }
    }

    @Test fun missingDeleteIsIdempotentAndRenameCannotOverwriteHiddenDestination() {
        assertTrue(TreeSpace.changeListedChild(emptyList(),"progress",null,{ null }) { error("delete") })
        assertFalse(TreeSpace.changeListedChild(listOf(source),"progress","previous",{ target }) { error("overwrite") })
        assertFalse(TreeSpace.changeListedChild(listOf(source,target),"progress","previous",{ null }) { error("overwrite") })
        assertFalse(TreeSpace.changeListedChild(emptyList(),"progress","previous",{ null }) { error("absent") })
    }

    @Test fun pathFallbackAndProviderRefusalArePreserved() {
        var called = 0
        for (result in listOf(true,false)) {
            assertEquals(result,TreeSpace.changeListedChild(emptyList(),"progress","previous",
                { if (it == "progress") source else null }) {
                assertEquals(source,it)
                called++
                result
            })
        }
        assertEquals(2,called)
    }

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

    @Test fun aNumberedSecondFolderIsToldFromTheOneAskedFor() {
        assertTrue(TreeSpace.isNumberedCopy("primary:data", "states", "primary:data/states (1)"))
        assertTrue(TreeSpace.isNumberedCopy("primary:", "states", "primary:states (32)"))
        assertFalse(TreeSpace.isNumberedCopy("primary:data", "states", "primary:data/states"))
        // A name the provider had to change is still the folder asked for.
        assertFalse(TreeSpace.isNumberedCopy("primary:data", "a:b", "primary:data/a_b"))
        assertFalse(TreeSpace.isNumberedCopy("primary:data", "Pack", "primary:data/Pack (old)"))
        assertFalse(TreeSpace.isNumberedCopy("17", "states", "18"))
    }
}
