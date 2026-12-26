package com.joeysretro.joey64.launcher.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** A file other programs change too: read whole or not at all, written only over what was read ([WholeFile]). */
class WholeFileTest {
    @get:Rule val tmp = TemporaryFolder()
    private val path = listOf("notes", "list.json")
    private val a = ByteArray(5000) { (it * 7).toByte() }
    private val b = ByteArray(7000) { (it * 5).toByte() }

    /** No size, reads that stop at [cut], a rename that [damage]s, another device writing at [onAside]. */
    private class Odd(val dir: DirSpace, var noSize: Boolean = false, var cut: Int = 0, var damage: Boolean = false,
                      var onAside: (() -> Unit)? = null, var beforeRename: (() -> Unit)? = null) : FileSpace by dir {
        override fun entry(path: List<String>) = dir.entry(path)?.let { if (noSize) it.copy(size = 0) else it }
        override fun openFd(path: List<String>, mode: String): android.os.ParcelFileDescriptor? = null
        override fun openRead(path: List<String>) = dir.openRead(path)?.use { it.readBytes() }
            ?.let { if (cut > 0) it.copyOf(minOf(cut, it.size)) else it }?.inputStream()
        override fun rename(path: List<String>, newName: String): Boolean {
            if (newName.endsWith(FileCopy.OLD_SUFFIX)) { onAside?.invoke(); onAside = null }
            else { beforeRename?.invoke(); beforeRename = null }
            return dir.rename(path, newName).also {
                if (it && damage && path.last().endsWith(FileCopy.PART_SUFFIX)) File(dir.root, "notes/$newName").writeBytes(byteArrayOf(9))
            }
        }
    }

    private fun dir() = DirSpace(tmp.newFolder())
    private fun DirSpace.file(name: String = "list.json") = File(root, "notes/$name")
    private fun DirSpace.put(bytes: ByteArray, name: String = "list.json") = file(name).apply { parentFile!!.mkdirs(); writeBytes(bytes) }
    private fun DirSpace.names() = File(root, "notes").list().orEmpty().toList().sorted()
    private fun refused(read: () -> Unit) { try { read(); fail("read") } catch (_: IOException) { } }

    @Test fun readsAWholeFileOrNone() {
        val d = dir()
        assertNull(WholeFile.read(d, path))
        d.put(a)
        for (noSize in listOf(false, true)) {
            assertArrayEquals(a, WholeFile.read(Odd(d, noSize), path)!!.bytes)
            refused { WholeFile.read(Odd(d, noSize), path, most = 4999) }
            assertEquals(5000L, WholeFile.read(Odd(d, noSize), path, most = 5000)!!.size)
        }
        refused { WholeFile.read(Odd(d, cut = 32), path) }
        // The same 32 bytes each time, and no size: only the caller can tell.
        refused { WholeFile.read(Odd(d, noSize = true, cut = 32), path) { it > 100 } }
        d.put(ByteArray(0))
        assertEquals(0L, WholeFile.read(d, path)!!.size)
        assertTrue(d.file().delete()); assertTrue(d.file().mkdir())
        refused { WholeFile.read(d, path) }
    }

    @Test fun createsOnlyWhereNothingIs() {
        val d = dir()
        assertTrue(WholeFile.create(d, path, a)); assertArrayEquals(a, d.file().readBytes())
        assertFalse(WholeFile.create(d, path, b)); assertArrayEquals(a, d.file().readBytes())
        assertEquals(listOf("list.json"), d.names())
        val e = dir()
        assertFalse(WholeFile.create(Odd(e, damage = true), path, a)); assertEquals(emptyList<String>(), e.names())
        // Another device's arrives just before the rename.
        assertFalse(WholeFile.create(Odd(e, beforeRename = { e.put(b) }), path, a))
        assertArrayEquals(b, e.file().readBytes()); assertEquals(listOf("list.json"), e.names())
    }

    @Test fun replacesOnlyWhatWasRead() {
        val d = dir(); d.put(a)
        val was = WholeFile.read(d, path)!!
        assertTrue(WholeFile.replace(d, path, was, b)); assertArrayEquals(b, d.file().readBytes())
        // [was] is an earlier one now.
        assertFalse(WholeFile.replace(d, path, was, a)); assertArrayEquals(b, d.file().readBytes())
        val now = WholeFile.read(d, path)!!
        assertFalse(WholeFile.replace(Odd(d, damage = true), path, now, a)); assertArrayEquals(b, d.file().readBytes())
        val other = ByteArray(7000) { 3 }
        assertFalse(WholeFile.replace(Odd(d, onAside = { d.put(other) }), path, now, a)); assertArrayEquals(other, d.file().readBytes())
        assertEquals(listOf("list.json"), d.names())
        assertTrue(d.file().delete())
        assertFalse(WholeFile.replace(d, path, now, a)); assertEquals(emptyList<String>(), d.names())
    }

    @Test fun deletesOnlyWhatWasRead() {
        val d = dir(); d.put(a)
        val was = WholeFile.read(d, path)!!
        assertFalse(WholeFile.delete(Odd(d, onAside = { d.put(b) }), path, was)); assertArrayEquals(b, d.file().readBytes())
        assertEquals(listOf("list.json"), d.names())
        assertTrue(WholeFile.delete(d, path, WholeFile.read(d, path)!!)); assertEquals(emptyList<String>(), d.names())
        assertFalse(WholeFile.delete(d, path, was))
    }

    @Test fun othersTemporaryFilesStayAndACutOffReplaceComesBack() {
        val d = dir(); d.put(a); d.put(b, "list.json.12345678" + FileCopy.PART_SUFFIX)
        assertTrue(WholeFile.replace(d, path, WholeFile.read(d, path)!!, b))
        assertEquals(2, d.names().size)
        assertTrue(d.file().renameTo(d.file("list.json" + FileCopy.OLD_SUFFIX)))
        assertArrayEquals(b, WholeFile.read(d, path)!!.bytes)
    }

    @Test fun aNumberedNameIsNotTheNameAskedFor() {
        assertTrue(TreeSpace.isRenamed("primary:Data/notes/x.part", "x", "primary:Data/notes/x"))
        assertFalse(TreeSpace.isRenamed("primary:Data/notes/x.part", "x.srm", "primary:Data/notes/x (1).srm"))
        assertTrue(TreeSpace.isRenamed("4850-09D8:x.part", "x", "4850-09D8:x"))
        assertTrue(TreeSpace.isRenamed("1234", "x", "1234"))
    }
}
