package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StateReaderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val name = "Game.state"
    private val dir get() = DirSpace(tmp.root)
    private fun write(suffix: String = "") {
        File(tmp.root,"states/$name$suffix").apply { parentFile!!.mkdirs(); writeText("complete") }
    }

    @Test fun absentDiffersFromDenied() {
        assertNull(StateReader.read(dir,name))
        write()
        val denied = object : FileSpace by dir {
            override fun openRead(path: List<String>) = null
        }
        assertThrows(IOException::class.java) { StateReader.read(denied,name) }
    }

    @Test fun revokedGrantIsAReadFailure() {
        val revoked = object : FileSpace by dir {
            override fun openRead(path: List<String>): java.io.InputStream? = throw SecurityException()
        }
        assertThrows(IOException::class.java) { StateReader.read(revoked,name) }
    }

    @Test fun shortReadMustNotBecomeUndoOrLoadData() {
        write()
        val short = object : FileSpace by dir {
            override fun openRead(path: List<String>) = "comp".byteInputStream()
        }
        assertThrows(IOException::class.java) { StateReader.read(short,name) }
    }

    @Test fun interruptedWriteCanStillBeReadAndChecked() {
        write(".old")
        assertEquals("complete",StateReader.read(dir,name)!!.decodeToString())
        val short = object : FileSpace by dir {
            override fun openRead(path: List<String>) =
                if (path.last().endsWith(".old")) "comp".byteInputStream() else null
        }
        assertThrows(IOException::class.java) { StateReader.read(short,name) }
    }
}
