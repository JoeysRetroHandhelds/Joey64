package com.joeysretro.joey64.launcher.storage

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FolderProbeTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun probe(wrap: (DirSpace) -> FileSpace): Boolean {
        val dir = DirSpace(tmp.root)
        val old = java.io.File(tmp.root,".joey64-write-check").apply { writeText("original") }
        val result = DataFolderMove.canWrite(wrap(dir))
        assertEquals("original",old.readText())
        assertEquals(listOf(old),tmp.root.listFiles()!!.toList())
        return result
    }

    @Test fun normalStorage() { assertTrue(probe { it }) }

    @Test fun corruptedReadbackRefusesMove() {
        assertFalse(probe { dir -> object : FileSpace by dir {
            override fun openRead(path: List<String>) = "wrong".byteInputStream()
        } })
    }

    @Test fun eitherProbeNameAlreadyExists() {
        assertFalse(probe { dir -> object : FileSpace by dir {
            override fun exists(path: List<String>) = path.last().startsWith(".joey64-read-check-")
            override fun openWrite(path: List<String>): OutputStream = error("cannot use occupied name")
        } })
    }

    @Test fun silentWriteFailure() {
        assertFalse(probe { dir -> object : FileSpace by dir {
            override fun openWrite(path: List<String>) = ByteArrayOutputStream()
        } })
    }

    @Test fun refuseMoveOnUnsupportedRename() {
        assertFalse(probe { dir -> object : FileSpace by dir {
            override fun rename(path: List<String>, newName: String) = false
        } })
    }

    @Test fun writeFailureCleansPartialProbe() {
        assertFalse(probe { dir -> object : FileSpace by dir {
            override fun openWrite(path: List<String>): OutputStream {
                val sink = dir.openWrite(path)
                return object : OutputStream() {
                    override fun write(b: Int) { sink.write(b); throw IOException("full") }
                    override fun close() = sink.close()
                }
            }
        } })
    }

    @Test fun failedDeleteBlocksMove() {
        val dir = DirSpace(tmp.root)
        val refuse = object : FileSpace by dir {
            override fun delete(path: List<String>) = false
        }
        assertFalse(DataFolderMove.canWrite(refuse))
    }
}
