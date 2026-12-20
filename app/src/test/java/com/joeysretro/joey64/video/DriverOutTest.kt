package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import java.io.*

class DriverOutTest {
    @get:Rule val tmp = TemporaryFolder()
    private val src by lazy { tmp.newFolder("example") }
    private val root by lazy { tmp.newFolder("backup") }
    private val plain by lazy { DirSpace(root) }
    private val dir get() = File(root,"drivers/example")
    private val data = "fixture.txt"
    private val bytes = "Synthetic data".toByteArray()
    @Before fun seed() {
        val file = File(src,data).apply { writeBytes(bytes) }
        File(src,"meta.json").writeText("""{"libraryName":"fixture.txt"}""")
        File(src,"info.json").writeText("""{"md5":"${UserDrivers.md5(file)}"}""")
    }
    private fun put(s: FileSpace) = DriverMirror.put(s,src,"adreno")
    private fun restore(dest: File) = DriverMirror.takeBack(DirSpace(root),dest,"example","adreno")
    private fun retry(fault: FileSpace) {
        assertFalse(put(fault))
        assertFalse(File(dir,"info.json").exists())
        val cold = tmp.newFolder()
        assertFalse(restore(cold))
        assertArrayEquals(bytes,File(src,data).readBytes())
        assertTrue(put(DirSpace(root)))
        assertTrue(restore(cold))
        assertArrayEquals(bytes,File(cold,"example/$data").readBytes())
    }
    private fun broken(name: String, fail: (File) -> Unit) = object: FileSpace by plain {
        override fun openWrite(path: List<String>): OutputStream {
            val stream = plain.openWrite(path)
            return object: OutputStream() {
                override fun write(value: Int) = stream.write(value)
                override fun close() {
                    stream.close()
                    if (path.last().contains(name)) fail(File(root,path.joinToString("/")))
                }
            }
        }
    }
    @Test fun shortPayload() = retry(broken(data) { it.writeBytes(bytes.dropLast(1).toByteArray()) })
    @Test fun shortInfo() = retry(broken("info.json") { it.writeText("{") })
    @Test fun changedPayload() = retry(broken(data) { it.writeBytes(ByteArray(bytes.size)) })
    @Test fun refusedClose() = retry(broken("meta.json") { throw IOException("fixture") })
    @Test fun refusedMarker() = retry(object: FileSpace by plain {
        override fun rename(path: List<String>,newName: String) = newName != "info.json" && plain.rename(path,newName)
    })
    @Test fun conflictingFilePreserved() {
        dir.mkdirs()
        File(dir,data).writeText("other")
        assertFalse(put(plain))
        assertEquals("other",File(dir,data).readText())
        assertFalse(File(dir,"info.json").exists())
    }
    @Test fun changedLocalBeforeCopy() {
        File(src,data).writeText("changed")
        assertFalse(put(plain))
        assertFalse(File(dir,"info.json").exists())
    }
    @Test fun existingBackupPreserved() {
        assertTrue(put(plain))
        File(src,data).writeText("changed")
        assertFalse(put(plain))
        assertTrue(restore(tmp.newFolder()))
        assertArrayEquals(bytes,File(dir,data).readBytes())
    }
    @Test fun processStopsAfterPayloadRename() {
        val stop = Error("fixture stop")
        val interrupted = object: FileSpace by plain {
            override fun rename(path: List<String>,newName: String): Boolean {
                check(plain.rename(path,newName))
                if (newName == data) throw stop
                return true
            }
        }
        assertSame(stop,runCatching { put(interrupted) }.exceptionOrNull())
        assertFalse(restore(tmp.newFolder()))
        assertTrue(put(DirSpace(root)))
        assertTrue(restore(tmp.newFolder()))
    }
    @Test fun damagedRenameCannotPublishMarkerOrOverwriteOnRetry() {
        val damaged = object: FileSpace by plain {
            override fun rename(path: List<String>,newName: String): Boolean {
                check(plain.rename(path,newName))
                if (newName == data) File(dir,data).writeText("different")
                return true
            }
        }
        assertFalse(put(damaged))
        assertFalse(put(DirSpace(root)))
        assertFalse(restore(tmp.newFolder()))
        assertFalse(File(dir,"info.json").exists())
        assertEquals("different",File(dir,data).readText())
        assertArrayEquals(bytes,File(src,data).readBytes())
    }
    @Test fun localChangedDuringCopy() {
        assertFalse(put(broken(data) { File(src,data).writeText("new") }))
        assertFalse(restore(tmp.newFolder()))
        assertEquals("new",File(src,data).readText())
    }
    @Test fun staleScratchNotTouched() {
        dir.mkdirs()
        val stale = File(dir,".fixture.txt.stale").apply { writeText("in progress") }
        assertTrue(put(plain))
        assertTrue(restore(tmp.newFolder()))
        assertEquals("in progress",stale.readText())
    }
}
