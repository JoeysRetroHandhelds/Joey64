package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportProgressTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun state(name: String) = RaFile(DataKind.States, listOf("states",name), 3, 0)

    @Test fun missingIncomingThumbnailDoesNotLeaveAStalePreview() {
        val source = DirSpace(tmp.newFolder())
        val dest = DirSpace(tmp.newFolder())
        val state = state("Game.state").copy(thumbnail = state("Game.state.png"))
        source.openWrite(state.path).use { it.write("new".toByteArray()) }
        dest.openWrite(state.path).use { it.write("old".toByteArray()) }
        dest.openWrite(state.thumbnail!!.path).use { it.write("old picture".toByteArray()) }
        val result = RetroArchImport.copy(source,dest,listOf(state),true)
        assertEquals(1,result.copied)
        assertEquals("new", File(dest.root,"states/Game.state").readText())
        assertFalse(File(dest.root,"states/Game.state.png").exists())
        val previous = File(dest.root,"backups").listFiles()!!.single { it.name.endsWith("Game.state.png") }
        assertEquals("old picture", previous.readText())
    }

    @Test fun deniedFileDoesNotDiscardTheRestOfTheBatch() {
        val source = DirSpace(tmp.newFolder())
        val dest = DirSpace(tmp.newFolder())
        val files = listOf(state("A.state"),state("B.state"),state("C.state"))
        files.forEach { f -> source.openWrite(f.path).use { it.write("new".toByteArray()) } }
        val denied = object : FileSpace by dest {
            override fun exists(path: List<String>): Boolean {
                if (path.last() == "B.state") throw SecurityException()
                return dest.exists(path)
            }
        }
        val seen = java.util.Collections.synchronizedList(mutableListOf<String>())
        val result = RetroArchImport.copy(source,denied,files,false,threads=2) { seen.add(it.name) }
        assertEquals(2,result.copied)
        assertEquals(listOf("states/B.state"),result.failed)
        assertEquals(files.map { it.name },seen.sorted())
        assertEquals("new",File(dest.root,"states/C.state").readText())
    }
}
