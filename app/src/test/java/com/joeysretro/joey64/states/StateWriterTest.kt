package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.File
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StateWriterTest {
    @get:Rule val tmp = TemporaryFolder()
    private val slot = "Game.state"
    private val dir get() = DirSpace(tmp.root)
    private fun file(suffix: String = "") = File(tmp.root,"states/$slot$suffix")
    private fun original(suffix: String = "") {
        file().parentFile!!.mkdirs()
        file(suffix).writeText("old")
    }
    private fun attempt(space: FileSpace) {
        assertThrows(IOException::class.java) { StateWriter.write(space,slot,"new".toByteArray()) }
        assertEquals("old", (if (file().exists()) file() else file(".old")).readText())
        assertFalse(file(".part").exists())
    }

    @Test fun failedRetryKeepsTheOnlyCopyFromAnInterruptedSwap() {
        original(".old")
        attempt(object : FileSpace by dir {
            override fun rename(path: List<String>, newName: String) =
                !path.last().endsWith(".part") && dir.rename(path,newName)
        })
    }

    @Test fun providerShortWriteLeavesCurrentIntact() {
        original()
        attempt(object : FileSpace by dir {
            override fun openWrite(path: List<String>): OutputStream {
                val real = dir.openWrite(path)
                return object : OutputStream() {
                    override fun write(b: Int) {}
                    override fun close() = real.close()
                }
            }
        })
    }

    @Test fun finalRenameDamageRollsBackThePreviousState() {
        original()
        attempt(object : FileSpace by dir {
            override fun rename(path: List<String>, newName: String): Boolean {
                if (!dir.rename(path,newName)) return false
                if (path.last().endsWith(".part")) file().writeText("bad")
                return true
            }
        })
    }

    @Test fun intactStateReplacesThePreviousOne() {
        original()
        val bytes = kotlin.random.Random(15).nextBytes(270001)
        StateWriter.write(object : FileSpace by dir {},slot,bytes)
        assertArrayEquals(bytes,file().readBytes())
        assertFalse(file(".old").exists())
        assertFalse(file(".part").exists())
    }
}
