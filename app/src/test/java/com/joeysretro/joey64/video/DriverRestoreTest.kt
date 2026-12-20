package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import java.io.*
import java.security.MessageDigest

class DriverRestoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val source by lazy { tmp.newFolder("shared") }
    private val local by lazy { tmp.newFolder("local") }
    private val key = "example"
    private val dir get() = File(source,"drivers/$key")
    private val payload = "Synthetic fixture text only".toByteArray()
    private val plain by lazy { DirSpace(source) }
    private val dst get() = File(local,key)
    private val info get() = File(dir,"info.json")
    @Before fun seed() {
        check(dir.mkdirs())
        val digest = MessageDigest.getInstance("MD5").digest(payload).joinToString("") { "%02x".format(it) }
        info.writeText("""{"vendor":"adreno","md5":"$digest"}""")
        File(dir,"meta.json").writeText("""{"libraryName":"fixture.txt"}""")
        File(dir,"fixture.txt").writeBytes(payload)
    }
    private fun copy(space: FileSpace) = DriverMirror.takeBack(space, local, key, "adreno")
    private fun verifyRetry(space: FileSpace) {
        assertFalse(copy(space))
        assertFalse(dst.exists())
        assertTrue(local.listFiles()!!.isEmpty())
        assertTrue(copy(plain))
        assertArrayEquals(payload,File(dst,"fixture.txt").readBytes())
        assertArrayEquals(payload,File(dir,"fixture.txt").readBytes())
    }
    @Test fun emptyListing() = verifyRetry(object:FileSpace by plain {
        override fun list(dir: List<String>) = emptyList<SpaceEntry>()
    })
    @Test fun incompleteListing() = verifyRetry(object:FileSpace by plain {
        override fun list(dir: List<String>) = plain.list(dir).filterNot { it.name=="fixture.txt" }
    })
    @Test fun silentShortRead() = verifyRetry(object:FileSpace by plain {
        override fun openRead(path: List<String>) = if (path.last()=="fixture.txt") payload.copyOf(5).inputStream() else plain.openRead(path)
    })
    @Test fun sameSizeChangedBytes() = verifyRetry(object:FileSpace by plain {
        override fun openRead(path: List<String>) = if (path.last()=="fixture.txt") ByteArray(payload.size).inputStream() else plain.openRead(path)
    })
    @Test fun completeUnknownSize() {
        assertTrue(copy(object:FileSpace by plain {
            override fun list(dir:List<String>) = plain.list(dir).map { it.copy(size=0) }
        }))
        assertArrayEquals(payload,File(dst,"fixture.txt").readBytes())
    }

    @Test fun vendorChangedSinceFirstCheck() = verifyRetry(object:FileSpace by plain {
        override fun openRead(path: List<String>) = if (path.last()=="info.json") info.readText().replace("adreno","maliXX").byteInputStream() else plain.openRead(path)
    })
    @Test fun duplicateEntries() = verifyRetry(object: FileSpace by plain {
        override fun list(dir:List<String>) = plain.list(dir).let { it + it.first() }
    })
    @Test fun unknownLengthStillChecksRecordedContent() = verifyRetry(object:FileSpace by plain {
        override fun list(dir:List<String>) = plain.list(dir).map { it.copy(size=0) }
        override fun openRead(path:List<String>) = if(path.last()=="fixture.txt") payload.copyOf(8).inputStream() else plain.openRead(path)
    })
    @Test fun existingInstallStaysUntouched() {
        check(dst.mkdirs())
        val localFile = File(dst,"fixture.txt").apply { writeText("existing") }
        assertFalse(copy(plain))
        assertEquals("existing",localFile.readText())
    }
    @Test fun olderAdrenoWithoutVendor() {
        info.writeText(info.readText().replace("\"vendor\":\"adreno\",", ""))
        assertFalse(DriverMirror.takeBack(plain,local,key,"mali"))
        assertTrue(copy(plain))
    }
}
