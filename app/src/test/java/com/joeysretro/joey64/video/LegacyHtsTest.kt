package com.joeysretro.joey64.video

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LegacyHtsTest {
    @get:org.junit.Rule val temp = org.junit.rules.TemporaryFolder()

    @Test fun onlyRetireFullyScheduledPicksAfterVerifiedPublication() {
        val index = temp.newFile()
        val folders = temp.newFile()
        val original = """{"extra":7,"folders":[{"uri":"old"},{"uri":"other","future":3}]}"""
        val source = JSONObject(json(pack("doc",12))).apply { remove("v") }.toString()
        for (mode in listOf("denied","no-write","changed","ok","stale")) {
            folders.writeText(original)
            index.writeText(source)
            val writes = mutableListOf<java.io.File>()
            LegacyHts.queue(index, folders, { if (mode == "denied") emptySet() else setOf("old") }, {
                if (mode == "stale") index.writeText("{}")
                reserve + 12 to null
            }) { file, data ->
                writes.add(file)
                if (mode != "no-write") file.writeText(data.toString(2))
                if (mode == "changed") folders.writeText("{}")
            }
            assertEquals(when (mode) {
                "ok" -> listOf(index,folders)
                "denied","stale" -> emptyList()
                else -> listOf(index)
            }, writes)
            if (mode == "ok") {
                val root = JSONObject(folders.readText())
                assertEquals(7,root.getInt("extra"))
                val kept = root.getJSONArray("folders")
                assertEquals(1,kept.length())
                assertEquals(3,kept.getJSONObject(0).getInt("future"))
            } else assertEquals(if (mode == "changed") "{}" else original, folders.readText())
        }
    }

    private val reserve = 1L shl 30
    private fun pack(id: String, size: Long, folder: String = "old") =
        TexPack(id,folder,"Game",id,"$id.HTS",size,false)
    private fun json(vararg packs: TexPack) = JSONObject().put("v",2)
        .put("packs",JSONArray(packs.map { it.toJson().put("unknown",7) })).toString()

    @Test fun exactFitKeepsTheSourceAndOnlyQueuesOnce() {
        val source = pack("doc",1024)
        val data = json(source)
        val folders = setOf("old")
        assertNull(LegacyHts.plan(data,folders,reserve + 1023,null,1))
        val plan = LegacyHts.plan(data,folders,reserve + 1024,null,1)!!
        val row = plan.index.getJSONArray("packs").getJSONObject(0)
        assertEquals(source.copy(copy=true,addedAt=1,addedFrom=source.file),TexPack.of(row))
        assertEquals(7,row.getInt("unknown"))
        assertEquals(folders,plan.transferred)
        assertNull(LegacyHts.plan(plan.index.toString(),folders,Long.MAX_VALUE,null,2))
    }

    /** The copy that runs by itself leaves 1 GB; the pass on a pack already here keeps its 64 MB. */
    @Test fun onlyTheAutomaticCopyLeavesAGigabyte() {
        val size = 300L shl 20
        assertNull(LegacyHts.plan(json(pack("doc", size)), setOf("old"), (1L shl 30) + size - 1, null, 1))
        assertNotNull(LegacyHts.plan(json(pack("doc", size)), setOf("old"), (1L shl 30) + size, null, 1))
        assertTrue(LegacyHts.room(size, size + (64L shl 20)))
        assertFalse(LegacyHts.room(size, size + (64L shl 20) - 1))
    }

    @Test fun shareRoomAcrossFoldersAndRetainAnUnfinishedPick() {
        val data = json(pack("large",40),pack("small",12),pack("other",20,"second"))
        val folders = setOf("old","second")
        for ((local,remote) in listOf(reserve + 32 to 100L, reserve + 200 to 32L)) {
            val plan = LegacyHts.plan(data,folders,local,remote,1)!!
            assertEquals(setOf("second"),plan.transferred)
            val rows = plan.index.getJSONArray("packs")
            assertFalse(rows.getJSONObject(0).optBoolean("copy"))
            assertTrue(rows.getJSONObject(1).optBoolean("copy"))
            assertTrue(rows.getJSONObject(2).optBoolean("copy"))
        }
    }

    @Test fun ignoreUnavailableUnknownInvalidAndAlreadyManagedPacks() {
        val data = json(pack("zero",0),pack("overflow",Long.MAX_VALUE),pack("denied",1,"missing"),
            pack("archive",1).copy(archiveUri="zip"),pack("kept",1).copy(kept="store"),
            pack("png",1).copy(png=true),pack("other",1).copy(file="no.txt"))
        assertNull(LegacyHts.plan(data,setOf("old"),Long.MAX_VALUE,null,1))
        assertNull(LegacyHts.plan(json(pack("a",1),pack("a",1)),setOf("old"),Long.MAX_VALUE,null,1))
        assertNull(LegacyHts.plan(json(pack("a",1)),setOf("old"),Long.MAX_VALUE,0,1))
    }

    @Test fun revokedWhileCheckingSpaceDoesNotSchedule() {
        val index = temp.newFile()
        val folders = temp.newFile()
        val source = json(pack("doc", 12))
        val original = """{"folders":[{"uri":"old"}]}"""
        index.writeText(source)
        folders.writeText(original)
        var allowed = setOf("old")
        LegacyHts.queue(index, folders, { allowed }, {
            allowed = emptySet()
            reserve + 12 to null
        }) { file, data -> file.writeText(data.toString()) }
        assertEquals(source, index.readText())
        assertEquals(original, folders.readText())
    }

    @Test fun revokedAfterIndexWriteKeepsFolderForRecovery() {
        val index = temp.newFile()
        val folders = temp.newFile()
        val original = """{"folders":[{"uri":"old"}]}"""
        index.writeText(json(pack("doc", 12)))
        folders.writeText(original)
        var allowed = setOf("old")
        LegacyHts.queue(index, folders, { allowed }, { reserve + 12 to null }) { file, data ->
            file.writeText(data.toString())
            allowed = emptySet()
        }
        assertEquals(original, folders.readText())
        val row = JSONObject(index.readText()).getJSONArray("packs").getJSONObject(0)
        assertTrue(TexPack.of(row).copies)
        assertEquals("doc", TexPack.of(row).id)
    }

    @Test fun partialSpaceRetryDoesNotRescheduleTheFirstPack() {
        val index = temp.newFile()
        val folders = temp.newFile()
        index.writeText(json(pack("small", 12), pack("large", 32)))
        folders.writeText("""{"folders":[{"uri":"old"}]}""")
        var writes = 0
        fun run(bytes: Long) = LegacyHts.queue(index, folders, { setOf("old") },
            { reserve + bytes to null }) { file, data ->
            writes++
            file.writeText(data.toString())
        }
        fun packs() = JSONObject(index.readText()).getJSONArray("packs")
        run(12)
        val first = packs().getJSONObject(0).toString()
        assertTrue(TexPack.of(packs().getJSONObject(0)).copies)
        assertFalse(TexPack.of(packs().getJSONObject(1)).copies)
        run(12)
        assertEquals(1, writes)
        run(32)
        assertEquals(first, packs().getJSONObject(0).toString())
        assertTrue(TexPack.of(packs().getJSONObject(1)).copies)
        run(32)
        assertEquals(3, writes)
    }
}
