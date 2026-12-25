package com.joeysretro.joey64.states

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Quit saves staged in Joey64's own storage before they go into the data folder (2026-11-14, the exit delay). */
class QuitStageTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun stagedSaveReadsBackWhole() {
        val dir = File(tmp.root, "quitsave/Conker's Bad Fur Day (USA)")
        val state = ByteArray(300_000) { (it * 13).toByte() }
        val png = ByteArray(900) { it.toByte() }
        val achv = ByteArray(700) { (it * 3).toByte() }
        assertTrue(QuitStage.write(dir, state, achv, png, 1234L, 3))
        val s = QuitStage.read(dir)!!
        assertEquals(1234L, s.savedAt)
        assertEquals(3, s.keep)
        assertArrayEquals(state, s.mem())
        assertArrayEquals(achv, s.achv())
        assertArrayEquals(png, s.picture())
        assertEquals(listOf("Conker's Bad Fur Day (USA)"), QuitStage.waitingIn(File(tmp.root, "quitsave")))
    }

    @Test fun rejectInvalidHistoryDepthAndBrokenPropertiesBeforeRotating() {
        val dir = tmp.newFolder("bad")
        File(dir,"mem").writeBytes(byteArrayOf(1))
        val info = File(dir,"info.properties")
        for (value in listOf("0","-1","2147483647","\\uWXYZ")) {
            info.writeText("saved_at=1\nkeep=$value\n")
            assertNull(QuitStage.read(dir))
        }
        info.writeText("saved_at=1\nkeep=1\n")
        assertArrayEquals(byteArrayOf(1),QuitStage.read(dir)!!.mem())
    }

    @Test fun invalidReplacementCannotClearAValidStage() {
        val dir = tmp.newFolder("valid")
        assertTrue(QuitStage.write(dir,byteArrayOf(1),null,null,1,1))
        assertEquals(false,QuitStage.write(dir,byteArrayOf(),null,null,2,1))
        assertEquals(false,QuitStage.write(dir,byteArrayOf(3),null,null,3,0))
        assertEquals(1L,QuitStage.read(dir)!!.savedAt)
    }

    @Test fun aDamagedStageIsKeptAsideAndTheNextQuitSaveGoesIn() {
        val root = tmp.newFolder("aside")
        val dir = File(root,"now"); val older = File(root,"older")
        fun put(n: Int) = QuitStage.replace(dir,older,1) { QuitStage.write(it,byteArrayOf(n.toByte(),1),null,null,n.toLong(),1) }
        assertTrue(put(1))
        File(dir,"mem").writeBytes(byteArrayOf(9))
        assertTrue(put(2))
        assertEquals(listOf(2L),QuitStage.all(dir,older).map { it.second.savedAt })
        assertArrayEquals(byteArrayOf(9),File(older,"damaged/mem").readBytes())
        assertTrue(QuitStage.setAside(dir,older))
        assertTrue(QuitStage.all(dir,older).isEmpty())
        assertArrayEquals(byteArrayOf(2,1),File(older,"damaged/mem").readBytes())
    }

    @Test fun aStageFromAnEarlierVersionStillLoads() {
        val dir = tmp.newFolder("old")
        File(dir,"mem").writeBytes(byteArrayOf(5,6))
        File(dir,"achv").writeBytes(byteArrayOf(7))
        File(dir,"info.properties").writeText("saved_at=42\nkeep=3\n")
        val st = QuitStage.read(dir)!!
        assertEquals(42L,st.savedAt)
        assertArrayEquals(byteArrayOf(5,6),st.mem())
        assertArrayEquals(byteArrayOf(7),st.achv())
        assertNull(st.vru())
    }

    @Test fun rejectTruncatedStateWhenLoadingTheStage() {
        val dir = tmp.newFolder("short")
        assertTrue(QuitStage.write(dir,byteArrayOf(1,2),null,null,1,1))
        File(dir,"mem").writeBytes(byteArrayOf(1))
        assertNull(QuitStage.read(dir))
    }

    @Test fun refuseSameSizeDamageBeforePublishingAState() {
        val dir = tmp.newFolder("damaged")
        assertTrue(QuitStage.write(dir,byteArrayOf(1,2),null,null,1,1))
        val stage = QuitStage.read(dir)!!
        File(dir,"mem").writeBytes(byteArrayOf(2,1))
        try {
            stage.mem()
            org.junit.Assert.fail("read corrupt quit save")
        } catch (_: java.io.IOException) { }
    }

    @Test fun rejectLostProgressSidecarButKeepPictureOptional() {
        val dir = tmp.newFolder("missing")
        assertTrue(QuitStage.write(dir,byteArrayOf(1),byteArrayOf(2),byteArrayOf(3),1,1,byteArrayOf(4)))
        assertTrue(File(dir,"picture.png").delete())
        assertArrayEquals(byteArrayOf(4),QuitStage.read(dir)!!.vru())
        assertTrue(File(dir,"achv").delete())
        assertNull(QuitStage.read(dir))
    }

    @Test fun whatTheGameHadWhereCheatsWroteIsKeptAndCheckedAndMayBeUnknown() {
        val dir = tmp.newFolder("cheats")
        assertTrue(QuitStage.write(dir,byteArrayOf(1),null,null,1,1,null,null,byteArrayOf(7,8)))
        assertArrayEquals(byteArrayOf(7,8),QuitStage.read(dir)!!.cheats())
        assertTrue(File(dir,"cheats").delete()); assertNull(QuitStage.read(dir))
        assertTrue(QuitStage.write(dir,byteArrayOf(1),null,null,1,1)); assertNull(QuitStage.read(dir)!!.cheats())
        val info = File(dir,"info.properties"); info.writeText(info.readLines().filter { !it.startsWith("cheats.") }.joinToString("\n"))
        assertNull(QuitStage.read(dir)!!.cheats()); assertArrayEquals(byteArrayOf(1),QuitStage.read(dir)!!.mem())
    }

    @Test fun theWidePicturesShapeIsKeptAndCheckedAndMayBeUnknown() {
        val dir = tmp.newFolder("wide")
        assertTrue(QuitStage.write(dir,byteArrayOf(1),null,null,1,1,null,byteArrayOf(2)))
        assertArrayEquals(byteArrayOf(2),QuitStage.read(dir)!!.wide())
        assertTrue(File(dir,"wide").delete()); assertNull(QuitStage.read(dir))
        assertTrue(QuitStage.write(dir,byteArrayOf(1),null,null,1,1)); assertNull(QuitStage.read(dir)!!.wide())
        // Staged by a version that had the checks but not the shape.
        val info = File(dir,"info.properties"); info.writeText(info.readLines().filter { !it.startsWith("wide.") }.joinToString("\n"))
        assertNull(QuitStage.read(dir)!!.wide()); assertArrayEquals(byteArrayOf(1),QuitStage.read(dir)!!.mem())
    }

    @Test fun noPictureIsFine() {
        val dir = File(tmp.root, "g")
        assertTrue(QuitStage.write(dir, ByteArray(10), null, null, 5L, 1))
        assertNull(QuitStage.read(dir)!!.picture())
        assertNull(QuitStage.read(dir)!!.achv())
    }

    @Test fun aStateWithoutItsInfoIsNotStaged() {
        // Cut off before the info was renamed in: not a staged save (the recovery state still covers it).
        val dir = File(tmp.root, "g").apply { mkdirs() }
        File(dir, "mem").writeBytes(ByteArray(10))
        File(dir, "info.properties.part").writeText("saved_at=1\nkeep=1\n")
        assertNull(QuitStage.read(dir))
        assertTrue(QuitStage.waitingIn(tmp.root).isEmpty())
    }

    @Test fun clearRemovesIt() {
        val dir = File(tmp.root, "g")
        QuitStage.write(dir, ByteArray(10), null, ByteArray(3), 1L, 2)
        QuitStage.clear(dir)
        assertNull(QuitStage.read(dir))
        assertTrue(!dir.exists())
    }

    @Test fun aNewStageReplacesTheOld() {
        val dir = File(tmp.root, "g")
        QuitStage.write(dir, ByteArray(10) { 1 }, ByteArray(4), ByteArray(3), 1L, 2)
        QuitStage.write(dir, ByteArray(20) { 2 }, null, null, 9L, 5)
        val s = QuitStage.read(dir)!!
        assertEquals(9L, s.savedAt); assertEquals(5, s.keep)
        assertArrayEquals(ByteArray(20) { 2 }, s.mem())
        assertNull(s.picture())
        assertNull(s.achv())
    }

    @Test fun slotsShowAsTheyWillBeOnceItsIn() {
        val auto = StateSlots.AUTO
        val a2 = StateSlots.auto(2); val a3 = StateSlots.auto(3); val a4 = StateSlots.auto(4)
        // Keep 3: Auto is the staged one, Auto 2 the folder's Auto, Auto 3 its Auto 2, Auto 4 gone.
        assertEquals(GameStates.STAGED, GameStates.folderSlotWhileStaged(auto, 3))
        assertEquals(auto, GameStates.folderSlotWhileStaged(a2, 3))
        assertEquals(a2, GameStates.folderSlotWhileStaged(a3, 3))
        assertEquals(GameStates.NONE, GameStates.folderSlotWhileStaged(a4, 3))
        // Keep 1: only the staged one.
        assertEquals(GameStates.STAGED, GameStates.folderSlotWhileStaged(auto, 1))
        assertEquals(GameStates.NONE, GameStates.folderSlotWhileStaged(a2, 1))
        // Slots never move.
        for (s in 1..StateSlots.COUNT) assertEquals(s, GameStates.folderSlotWhileStaged(s, 3))
        // Keep 10: Auto 10 is the folder's Auto 9.
        assertEquals(StateSlots.auto(9), GameStates.folderSlotWhileStaged(StateSlots.auto(10), 10))
    }

    @Test fun twoStagedShowFirstThenTheFolder() {
        // Two quits while the data folder was out of reach, keep 4: Auto and Auto 2 staged, Auto 3-4 the folder's Auto 1-2.
        assertEquals(GameStates.STAGED, GameStates.folderSlotWhileStaged(StateSlots.AUTO, 4, 2))
        assertEquals(GameStates.STAGED - 1, GameStates.folderSlotWhileStaged(StateSlots.auto(2), 4, 2))
        assertEquals(StateSlots.AUTO, GameStates.folderSlotWhileStaged(StateSlots.auto(3), 4, 2))
        assertEquals(StateSlots.auto(2), GameStates.folderSlotWhileStaged(StateSlots.auto(4), 4, 2))
        assertEquals(GameStates.NONE, GameStates.folderSlotWhileStaged(StateSlots.auto(5), 4, 2))
    }

    @Test fun anEarlierStagedSaveIsKeptBehindTheNewOne() {
        val dir = File(tmp.root, "quitsave/Banjo")
        val older = File(tmp.root, "quitsave-older/Banjo")
        QuitStage.write(dir, ByteArray(5) { 1 }, null, null, 1L, 3)
        assertTrue(QuitStage.pushOlder(dir, older, 2))
        QuitStage.write(dir, ByteArray(5) { 2 }, null, null, 2L, 3)
        assertTrue(QuitStage.pushOlder(dir, older, 2))
        QuitStage.write(dir, ByteArray(5) { 3 }, null, null, 3L, 3)
        // Newest first: 3, then 2, then 1.
        assertEquals(listOf(3L, 2L, 1L), QuitStage.all(dir, older).map { it.second.savedAt })
        // A fourth with keep 3 (two older at most): the oldest goes.
        assertTrue(QuitStage.pushOlder(dir, older, 2))
        QuitStage.write(dir, ByteArray(5) { 4 }, null, null, 4L, 3)
        assertEquals(listOf(4L, 3L, 2L), QuitStage.all(dir, older).map { it.second.savedAt })
        // Only older ones left (the newest went in): still waiting.
        QuitStage.clear(dir)
        assertEquals(listOf("Banjo"), QuitStage.waitingIn(File(tmp.root, "quitsave"), File(tmp.root, "quitsave-older")))
        assertEquals(listOf(3L, 2L), QuitStage.all(dir, older).map { it.second.savedAt })
    }

    @Test fun keepOneDropsTheEarlierStagedSave() {
        val dir = File(tmp.root, "quitsave/Kirby")
        val older = File(tmp.root, "quitsave-older/Kirby")
        QuitStage.write(dir, ByteArray(5), null, null, 1L, 1)
        assertTrue(QuitStage.pushOlder(dir, older, 0))
        assertTrue(QuitStage.all(dir, older).isEmpty())
    }
}
