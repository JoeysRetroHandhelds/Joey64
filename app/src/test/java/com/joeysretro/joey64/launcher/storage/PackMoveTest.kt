package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.video.TexPacks
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PackMoveTest {
    @get:Rule val tmp = TemporaryFolder()
    private val kinds = listOf(DataKind.Textures)
    private val meta = "joey64-packs.json"
    private val name = "SAMPLE_HIRESTEXTURES.hts"
    private val second = "SAMPLE_HIRESTEXTURES (2).hts"
    private fun DirSpace.entry(file: String) = File(root, "textures/$file")
    private fun space(id: String) = DirSpace(tmp.newFolder(id)).also { it.entry(meta).parentFile!!.mkdirs() }
    private fun DirSpace.seed(file: String, source: String, marker: Int) {
        val info = if (entry(meta).exists()) JSONObject(entry(meta).readText()) else JSONObject()
        info.put(file, JSONObject().put("shown", source).put("packName","SAMPLE")
            .put("addedFrom", source).put("addedAt", 1000L))
        entry(meta).writeText(info.toString(1))
        entry(file).writeBytes(ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x08000000).putInt(1).putLong(200L).putInt(marker).putInt(200,1).array())
    }
    @Test fun twoSameTitlePacksRoundTrip() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"one.png",1)
        a.seed(second,"two.htc",2)
        val original=listOf(meta,name,second).associateWith { a.entry(it).readBytes() }
        for ((from,to) in listOf(a to b,b to a)) {
            val result=DataMover.move(from,to,kinds)
            assertEquals(3,result.moved)
            assertTrue(result.failed.isEmpty() && result.conflicts.isEmpty())
            for ((key,bytes) in original) {
                assertFalse(from.entry(key).exists())
                assertArrayEquals(bytes,to.entry(key).readBytes())
                if (key!=meta) assertTrue(TexPacks.htsLoadable(to.entry(key)))
            }
        }
    }
    @Test fun refusedSourceRemovalCanRetry() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"one.png",1)
        val refusal=object: FileSpace by a {
            override fun delete(path: List<String>) = if (path.last()==name) false else a.delete(path)
        }
        assertEquals(listOf("textures/$name"), DataMover.move(refusal,b,kinds).failed)
        assertArrayEquals(a.entry(name).readBytes(),b.entry(name).readBytes())
        assertEquals(1,DataMover.move(a,b,kinds).alreadyThere)
        assertFalse(a.entry(name).exists())
        assertTrue(TexPacks.htsLoadable(b.entry(name)))
    }
    @Test fun mergingPacksAnnouncesTransferOnceBeforeRemovingTheOriginal() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"one.png",1)
        b.seed(second,"two.htc",2)
        var announcements=0
        val result=DataMover.move(a,b,kinds) {
            announcements++
            assertTrue(a.entry(name).exists())
        }
        assertEquals(1,announcements)
        assertTrue(result.failed.isEmpty() && result.conflicts.isEmpty())
        assertFalse(a.entry(name).exists())
    }
    @Test fun nonOverlappingPackKeepsOriginalDisplayName() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"one.png",1)
        b.seed(second,"two.htc",2)
        val r=DataMover.move(a,b,kinds)
        assertTrue(b.entry(name).exists() && b.entry(second).exists())
        val names=JSONObject(b.entry(meta).readText())
        assertEquals(r.toString(),"one.png",names.optJSONObject(name)?.optString("shown"))
        assertEquals("two.htc",names.getJSONObject(second).getString("shown"))
    }

    @Test fun conflictingPayloadsKeepBothFilesAndBothLists() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"incoming.png",1)
        b.seed(name,"original.htc",2)
        val saved=listOf(a,b).flatMap { listOf(it.entry(name),it.entry(meta)) }.associateWith { it.readBytes() }
        val result=DataMover.move(a,b,kinds)
        assertEquals(setOf("textures/$name","textures/$meta"),result.conflicts.toSet())
        saved.forEach { (file,bytes) -> assertArrayEquals(bytes,file.readBytes()) }
    }

    @Test fun refusedMetadataDeleteRetriesWithoutDuplicating() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"one.png",1)
        b.seed(second,"two.htc",2)
        val refusal=object: FileSpace by a {
            override fun delete(path: List<String>) = if (path.last()==meta) false else a.delete(path)
        }
        assertEquals(listOf("textures/$meta"),DataMover.move(refusal,b,kinds).failed)
        assertTrue(a.entry(meta).exists())
        val merged=b.entry(meta).readBytes()
        assertEquals(2,JSONObject(String(merged)).length())
        val retry=DataMover.move(a,b,kinds)
        assertTrue(retry.failed.isEmpty() && retry.conflicts.isEmpty())
        assertFalse(a.entry(meta).exists())
        assertArrayEquals(merged,b.entry(meta).readBytes())
    }

    @Test fun malformedMetadataIsNotRewritten() {
        for ((i,suffix) in listOf("garbage","{}","\\u0000").withIndex()) {
            val a=space("app$i")
            val b=space("picked$i")
            a.seed(name,"one.png",1)
            b.seed(second,"two.htc",2)
            b.entry(meta).appendText(suffix)
            val bytes=b.entry(meta).readBytes()
            assertEquals(listOf("textures/$meta"),DataMover.move(a,b,kinds).conflicts)
            assertArrayEquals(bytes,b.entry(meta).readBytes())
            assertTrue(a.entry(meta).exists())
        }
    }

    @Test fun refusedPublicationRestoresOldMetadata() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"one.png",1)
        b.seed(second,"two.htc",2)
        val original=b.entry(meta).readBytes()
        var attempted=false
        val deny=object: FileSpace by b {
            override fun rename(path: List<String>,newName: String):Boolean {
                if (newName==meta && path.last().endsWith(FileCopy.PART_SUFFIX)) {
                    attempted=true
                    return false
                }
                return b.rename(path,newName)
            }
        }
        assertEquals(listOf("textures/$meta"),DataMover.move(a,deny,kinds).conflicts)
        assertTrue(attempted)
        assertArrayEquals(original,b.entry(meta).readBytes())
        assertTrue(a.entry(meta).exists())
        val retry=DataMover.move(a,b,kinds)
        assertTrue(retry.toString(),retry.complete)
        assertEquals("one.png",JSONObject(b.entry(meta).readText()).getJSONObject(name).getString("shown"))
        assertFalse(a.entry(name).exists())
        assertFalse(a.entry(meta).exists())
    }

    @Test fun refusedPackRemovalAfterMergeCanRetry() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"one.png",1)
        b.seed(second,"two.htc",2)
        val deny=object: FileSpace by a {
            override fun delete(path: List<String>) = path.last()!=name && a.delete(path)
        }
        assertEquals(listOf("textures/$name"), DataMover.move(deny,b,kinds).failed)
        assertTrue(a.entry(meta).exists())
        val merged=b.entry(meta).readBytes()
        assertTrue(DataMover.move(a,b,kinds).complete)
        assertArrayEquals(merged,b.entry(meta).readBytes())
        assertFalse(a.entry(meta).exists())
    }

    @Test fun changedListDuringPackCleanupSurvives() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"one.png",1)
        b.seed(second,"two.htc",2)
        val change=object: FileSpace by a {
            override fun delete(path: List<String>): Boolean {
                if (path.last()==name) a.entry(meta).writeText("{}")
                return a.delete(path)
            }
        }
        assertEquals(listOf("textures/$meta"),DataMover.move(change,b,kinds).conflicts)
        assertEquals("{}",a.entry(meta).readText())
    }

    @Test fun concurrentMetadataChangeStaysInPlace() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"one.png",1)
        b.seed(second,"two.htc",2)
        val change=object: FileSpace by b {
            override fun openWrite(path: List<String>): java.io.OutputStream {
                if (path.last()==meta+FileCopy.PART_SUFFIX) b.entry(meta).writeText("{\"new\":1}")
                return b.openWrite(path)
            }
        }
        assertEquals(listOf("textures/$meta"),DataMover.move(a,change,kinds).conflicts)
        assertEquals("{\"new\":1}",b.entry(meta).readText())
        assertTrue(a.entry(meta).exists())
    }

    @Test fun changedSourceAndShortListingsPreserveBothCopies() {
        for (mutate in listOf(true,false)) {
            val a=space("app$mutate")
            val b=space("picked$mutate")
            a.seed(name,"one.png",1)
            b.seed(second,"two.htc",2)
            val original=b.entry(meta).readBytes()
            val provider=object: FileSpace by b {
                override fun list(dir: List<String>) = b.list(dir).map {
                    if (!mutate && it.name==meta) it.copy(size=it.size+7) else it
                }
                override fun openWrite(path: List<String>): java.io.OutputStream {
                    if (mutate && path.last()==meta+FileCopy.PART_SUFFIX) a.entry(meta).writeText("{\"changed\":1}")
                    return b.openWrite(path)
                }
            }
            assertEquals(listOf("textures/$meta"),DataMover.move(a,provider,kinds).conflicts)
            assertArrayEquals(original,b.entry(meta).readBytes())
            assertTrue(a.entry(meta).exists())
            if (mutate) assertEquals("{\"changed\":1}",a.entry(meta).readText())
        }
    }

    private fun interruptedPack(sameList:Boolean,change:Boolean) {
        val a=space("src")
        val b=space("dst")
        a.seed(name,"incoming",1)
        if(sameList) a.entry(meta).copyTo(b.entry(meta)) else b.seed(second,"installed",2)
        val before=b.entry(meta).readBytes()
        val origin=a.entry(meta).readBytes()
        val provider=object:FileSpace by b {
            override fun rename(path:List<String>,newName:String):Boolean{
                if(!b.rename(path,newName))return false
                if(newName==name) (if(change)a else b).entry(name).writeBytes(ByteArray(256){77})
                return true
            }
        }
        assertFalse(DataMover.move(a,provider,kinds).complete)
        assertArrayEquals(before,b.entry(meta).readBytes())
        assertArrayEquals(origin,a.entry(meta).readBytes())
        assertTrue(a.entry(name).exists())
        if(change) assertArrayEquals(ByteArray(256){77},a.entry(name).readBytes())
        // Simulate resolving the conflicting destination in the isolated fixture.
        assertTrue(b.entry(name).delete())
        val expected=a.entry(name).readBytes()
        assertTrue(DataMover.move(a,b,kinds).complete)
        assertArrayEquals(expected,b.entry(name).readBytes())
        assertEquals("incoming",JSONObject(b.entry(meta).readText()).getJSONObject(name).getString("shown"))
        assertFalse(a.entry(meta).exists() || a.entry(name).exists())
    }
    @Test fun publishedPackDamagedWithDistinctLists() = interruptedPack(false,false)
    @Test fun publishedPackDamagedWithEqualLists() = interruptedPack(true,false)
    @Test fun changedPackDuringCopy() = interruptedPack(false,true)

    @Test fun aListSetAsideInTheNewPlaceComesBackFirst() {
        val a=space("app")
        val b=space("picked")
        a.seed(name,"one.png",1)
        b.seed(second,"two.htc",2)
        // A replace of the list there was cut off between its two renames.
        assertTrue(b.entry(meta).renameTo(b.entry(meta+FileCopy.OLD_SUFFIX)))
        val result=DataMover.move(a,b,kinds)
        assertTrue("${result.failed} ${result.conflicts}", result.failed.isEmpty() && result.conflicts.isEmpty())
        val list=JSONObject(b.entry(meta).readText())
        assertEquals("one.png",list.getJSONObject(name).getString("shown"))
        assertEquals("two.htc",list.getJSONObject(second).getString("shown"))
        assertFalse(b.entry(meta+FileCopy.OLD_SUFFIX).exists())
        assertFalse(a.entry(name).exists())
    }
}
