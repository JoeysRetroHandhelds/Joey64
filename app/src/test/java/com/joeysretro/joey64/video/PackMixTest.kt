package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.*
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import java.io.File

class PackMixTest {
    @get:Rule val tmp = TemporaryFolder()
    private val side = "joey64-packs.json"
    private val name = "SAMPLE_HIRESTEXTURES (2).hts"
    private val dir = listOf(DataKind.Textures.dir)
    private val space by lazy { DirSpace(tmp.newFolder("data")) }
    private val index by lazy { tmp.newFile("index.json") }
    private val source by lazy { tmp.newFile("source.hts").apply { writeBytes(ByteArray(2048) { it.toByte() }) } }
    private val made by lazy { tmp.newFile("made.hts").apply { writeBytes(ByteArray(1024) { (it * 3).toByte() }) } }
    private val legacy by lazy { TexPack("old-id", "tree", "SAMPLE", "Personal", "SAMPLE_HIRESTEXTURES.hts", source.length(), false) }
    private fun write(packs: List<TexPack>) = index.writeText(JSONObject().put("v",2).put("packs",JSONArray(packs.map { it.toJson() })).toString())
    private fun read(): List<TexPack> {
        val rows = JSONObject(index.readText()).getJSONArray("packs")
        return (0 until rows.length()).map { TexPack.of(rows.getJSONObject(it)) }
    }
    private fun selected() {
        for (value in listOf("on",TexPacks.PICK + legacy.id)) {
            assertEquals(legacy.id,TexPacks.pick(read(),"SAMPLE",value)?.id)
            assertNull(TexPacks.pick(read(),"OTHER",value))
        }
    }
    private fun scan() {
        val files = space.list(dir)
        val cached = read()
        val have = cached.mapNotNullTo(mutableSetOf()) { it.kept }
        have += pendingKeptNames(cached, files.filter { it.name !in have }) { made }
        val found = adoptNewKept(space, files, files.filter { it.name.endsWith(".hts") }, have, side) ?: return
        if (found.isNotEmpty()) write(cached + found)
    }
    private fun interrupted(stage:String) {
        write(listOf(legacy))
        selected()
        val original = index.readText()
        val plan = LegacyHts.plan(original, setOf("tree"), 100000000L, null, 17L)!!
        index.writeText(plan.index.toString())
        val queued = read().single()
        assertTrue(queued.copy)
        selected()
        assertTrue(made.inputStream().use { FileCopy.createChecked(it,space,dir+name) })
        assertTrue(keptPackMatches(made,made.length(),space,name))
        val meta = File(space.root,"textures/$side")
        val info = JSONObject().put(name,JSONObject().put("packName","SAMPLE").put("shown","Personal"))
        when(stage){
            "old" -> File(meta.path + FileCopy.OLD_SUFFIX).writeText(info.toString())
            "part" -> File(meta.path + FileCopy.PART_SUFFIX).writeText("{")
            "bad" -> meta.writeText("{")
            "index" -> assertFalse(recordKeptPack(queued,name,made.length(),space,side,::read) { })
        }
        val before = index.readBytes()
        scan()
        println("$stage after cold discovery: "+read().map{it.id})
        assertArrayEquals(before,index.readBytes())
        selected()
        if(stage=="bad") meta.writeText(info.toString())
        if(stage=="old") check(File(meta.path+FileCopy.OLD_SUFFIX).renameTo(meta))
        if(stage=="part") check(File(meta.path+FileCopy.PART_SUFFIX).delete())
        assertTrue(recordKeptPack(queued,name,made.length(),space,side,::read,::write))
        scan()
        assertEquals(name,read().single().kept)
        selected()
        assertEquals(2048L,source.length())
        assertTrue(keptPackMatches(made,made.length(),space,name))
    }
    @Test fun beforeMetadata() = interrupted("absent")
    @Test fun oldAside() = interrupted("old")
    @Test fun partOnly() = interrupted("part")
    @Test fun corruptMetadata() = interrupted("bad")
    @Test fun publishedBeforeIndex() = interrupted("index")

    @Test fun sameGameCollisionDoesNotClaimUnrelatedPacks() {
        val pending = legacy.copy(copy = true)
        val files = listOf(
            SpaceEntry(name, false, made.length(), 10),
            SpaceEntry("SAMPLE_HIRESTEXTURES.hts", false, made.length()+1, 10),
            SpaceEntry("OTHER_HIRESTEXTURES.hts", false, made.length(), 10),
            SpaceEntry("SAMPLE_HIRESTEXTURES (12).hts", false, 0, 10))
        assertEquals(setOf(name,files.last().name),pendingKeptNames(listOf(pending),files){made})
        assertTrue(pendingKeptNames(listOf(pending),emptyList()){error("warm scan")}.isEmpty())
        assertTrue(pendingKeptNames(listOf(legacy),files){made}.isEmpty())
        assertTrue(pendingKeptNames(listOf(pending),files){null}.isEmpty())
    }
    @Test fun freshInstallDefersAnInterruptedSidecarEvenWithoutLocalConversion() {
        for(suffix in listOf(FileCopy.OLD_SUFFIX,FileCopy.PART_SUFFIX)){
            val files=listOf(SpaceEntry(name,false,32,1),SpaceEntry(side+suffix,false,35,1))
            assertNull(adoptNewKept(space,files,files.take(1),emptySet(),side))
        }
    }
}
