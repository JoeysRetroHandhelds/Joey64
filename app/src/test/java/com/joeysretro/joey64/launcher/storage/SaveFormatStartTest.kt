package com.joeysretro.joey64.launcher.storage

import android.content.SharedPreferences
import java.io.IOException
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The start of a change of the save format, stopped at each of its steps: the choice is never noted without the change under way. */
class SaveFormatStartTest {
    private class Killed : Error()

    /** What is on the disk after each commit; [refuse]: the write number that isn't taken there, [dieAfter]: the process ends right after that one. */
    private class Prefs(start: Map<String, Any?>, val refuse: Int = 0, val dieAfter: Int = 0) {
        val memory = HashMap(start)
        var disk: Map<String, Any?> = HashMap(start)
        var writes = 0
        val prefs = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, m, a ->
            when (m.name) {
                "getString" -> memory[a!![0]] ?: a[1]
                "contains" -> a!![0] in memory
                "edit" -> editor()
                else -> error(m.name)
            }
        } as SharedPreferences

        private fun editor(): SharedPreferences.Editor {
            val put = LinkedHashMap<String, Any?>()
            return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences.Editor::class.java)) { self, m, a ->
                when (m.name) {
                    "putString", "putBoolean" -> { put[a!![0] as String] = a[1]; self }
                    "remove" -> { put[a!![0] as String] = null; self }
                    "commit" -> {
                        writes++
                        for ((k, v) in put) if (v == null) memory.remove(k) else memory[k] = v
                        if (writes != refuse) disk = HashMap(memory)
                        if (writes == dieAfter) throw Killed()
                        writes != refuse
                    }
                    else -> error(m.name)
                }
            } as SharedPreferences.Editor
        }
    }

    private val format = "format|t"
    private val changing = "format_changing|t"
    private val to = SaveFormats.Setup(SaveFormat.entries.first { it != SaveFormat.RetroArch })
    private val was = SaveFormats.Setup(SaveFormat.RetroArch)
    private val starts = listOf(emptyMap(), mapOf(format to was.toJson()), mapOf(format to was.toJson(), changing to true))

    @Test fun aStopAtAnyStepLeavesTheChangeToGoOnOrAsItWas() {
        for (start in starts) for (n in 1..4) {
            val p = Prefs(start, dieAfter = n)
            try { SaveFormats.begin(p.prefs, "t", to) { true } } catch (_: Killed) {}
            if (p.disk[format] == to.toJson()) assertTrue("$start, stopped after write $n", p.disk[changing] == true)
        }
        for (start in starts) {
            val p = Prefs(start)
            try { SaveFormats.begin(p.prefs, "t", to) { throw Killed() } } catch (_: Killed) {}
            if (p.disk[format] == to.toJson()) assertTrue("$start, stopped at the folder's own note", p.disk[changing] == true)
        }
    }

    @Test fun aStartedChangeIsNoted() {
        for (start in starts) {
            val p = Prefs(start + ("format_kept|t" to "[]"))
            assertTrue(SaveFormats.begin(p.prefs, "t", to) { true })
            assertEquals(mapOf(format to to.toJson(), changing to true), p.disk)
        }
    }

    @Test fun oneThatCantStartLeavesTheNotesAsTheyWere() {
        for (start in starts) {
            for (mark in listOf<() -> Boolean>({ false }, { throw IOException() }, { throw SecurityException() })) {
                val p = Prefs(start)
                assertFalse(SaveFormats.begin(p.prefs, "t", to, mark))
                assertEquals(start, p.disk); assertEquals(start, p.memory)
            }
            val p = Prefs(start, refuse = 1)
            assertFalse(SaveFormats.begin(p.prefs, "t", to) { true })
            assertEquals(start, p.disk); assertEquals(start, p.memory)
        }
    }
}
