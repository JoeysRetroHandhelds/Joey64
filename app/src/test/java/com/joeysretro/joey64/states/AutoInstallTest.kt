package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AutoInstallTest {
    @get:Rule val tmp=TemporaryFolder()
    private val incoming=ByteArray(70000) { it.toByte() }
    private fun name(n:Int)=StateSlots.fileName("fixture",StateSlots.auto(n))
    private fun thumb(n:Int)=StateSlots.thumbnailName("fixture",StateSlots.auto(n))
    private fun path(name:String)=listOf(DataKind.States.dir,name)
    private fun create():DirSpace {
        val fs=DirSpace(tmp.newFolder())
        for(n in 1..3) for(a in listOf(name(n),thumb(n))) fs.openWrite(path(a)).use { it.write(n) }
        fs.openWrite(path(name(1)+".new")).use { it.write(incoming) }
        return fs
    }
    private fun intact(fs:FileSpace) {
        for(n in 1..3) for(a in listOf(name(n),thumb(n)))
            assertArrayEquals(byteArrayOf(n.toByte()),fs.openRead(path(a))!!.use { it.readBytes() })
    }
    @Test fun refuseEachRenameRollsBackEveryOlderStateAndPicture() {
        for(k in listOf(1,3)) for(fail in 1..2*k+1) {
            val fs=create()
            val broken=object:FileSpace by fs {
                var calls=0
                override fun rename(path:List<String>,newName:String)= ++calls!=fail && fs.rename(path,newName)
            }
            assertFalse(AutoInstall(broken,"fixture").install(k,incoming))
            intact(fs)
            assertTrue(AutoInstall(fs,"fixture").install(k,incoming))
            assertArrayEquals(incoming,fs.openRead(path(name(1)))!!.use { it.readBytes() })
            if(k==3) for(n in 2..3) for(a in listOf(name(n),thumb(n)))
                assertEquals(n-1,fs.openRead(path(a))!!.use { it.read() })
        }
    }
    @Test fun shortAndExtraReadsOnEitherSideOfFinalRenameRetainHistory() {
        for(target in listOf(name(1)+".new",name(1))) for(delta in listOf(-1,1)) {
            val fs=create()
            val broken=object:FileSpace by fs {
                override fun openRead(path:List<String>)=if(path.last()==target)
                    incoming.copyOf(incoming.size+delta).inputStream() else fs.openRead(path)
            }
            assertFalse(AutoInstall(broken,"fixture").install(3,incoming))
            intact(fs)
        }
    }
    @Test fun permissionLossDoesNotDropEarlierSlots() {
        val fs=create()
        val broken=object:FileSpace by fs {
            override fun rename(path:List<String>,newName:String):Boolean {
                if(path.last().endsWith(".new")) throw SecurityException()
                return fs.rename(path,newName)
            }
        }
        assertFalse(AutoInstall(broken,"fixture").install(1,incoming))
        intact(fs)
    }

    private fun retryCleanup(keep:Int, cold:Boolean, stamp:Boolean) {
        val fs=create()
        val blocked=(if(stamp)thumb(keep) else name(keep))+".old"
        val deny=object:FileSpace by fs {
            override fun delete(path:List<String>)=path.last()!=blocked && fs.delete(path)
        }
        fs.openWrite(path(thumb(1)+".new")).use { it.write(71) }
        assertTrue(AutoInstall(deny,"fixture").install(keep,incoming))
        assertTrue(fs.exists(path(blocked)))
        val next=if(cold) DirSpace(fs.root) else fs
        if(cold) GameStates.healCutWrites(next,"fixture",next.list(listOf(DataKind.States.dir)).map { it.name })
        val second=byteArrayOf(7,8,9)
        next.openWrite(path(name(1)+".new")).use { it.write(second) }
        next.openWrite(path(thumb(1)+".new")).use { it.write(72) }
        assertTrue(AutoInstall(next,"fixture").install(keep,second))
        assertArrayEquals(second,next.openRead(path(name(1)))!!.use { it.readBytes() })
        assertEquals(72,next.openRead(path(thumb(1)))!!.use { it.read() })
        assertFalse(next.exists(path(blocked)))
        if(keep>1) {
            assertArrayEquals(incoming,next.openRead(path(name(2)))!!.use { it.readBytes() })
            assertEquals(71,next.openRead(path(thumb(2)))!!.use { it.read() })
        }
    }
    @Test fun retryCleanup1FalseFalse() = retryCleanup(1,false,false)
    @Test fun retryCleanup1FalseTrue() = retryCleanup(1,false,true)
    @Test fun retryCleanup1TrueFalse() = retryCleanup(1,true,false)
    @Test fun retryCleanup1TrueTrue() = retryCleanup(1,true,true)
    @Test fun retryCleanup3FalseFalse() = retryCleanup(3,false,false)
    @Test fun retryCleanup3FalseTrue() = retryCleanup(3,false,true)
    @Test fun retryCleanup3TrueFalse() = retryCleanup(3,true,false)
    @Test fun retryCleanup3TrueTrue() = retryCleanup(3,true,true)

    private class PowerCut: Error()

    @Test fun coldRecoveryAfterEveryMoveDoesNotAdvanceHistoryTwice() {
        for (stale in listOf(false,true)) for (k in listOf(1,3,10)) for (cut in 1..2*minOf(k,3)+1+(if(stale && k<=3) 2 else 0)) for (after in listOf(false,true)) {
            val fs=create()
            val stage=tmp.newFolder()
            if(stale && k<=3) for(a in listOf(name(k),thumb(k))) fs.openWrite(path("$a.old")).use { it.write(99) }
            fs.openWrite(path(thumb(1)+".new")).use { it.write(55) }
            val broken=object:FileSpace by fs {
                var calls=0
                override fun rename(path:List<String>,newName:String):Boolean {
                    if (++calls==cut && !after) throw PowerCut()
                    val ok=fs.rename(path,newName)
                    if (calls==cut && after) throw PowerCut()
                    return ok
                }
            }
            try { AutoInstall(broken,"fixture",stage).install(k,incoming);fail("not interrupted k=$k cut=$cut after=$after moves=${broken.calls}") } catch (_:PowerCut) {}
            val next=DirSpace(fs.root)
            GameStates.healCutWrites(next,"fixture",next.list(listOf(DataKind.States.dir)).map { it.name })
            val cold=AutoInstall(next,"fixture",stage)
            when (cold.recover(k,incoming)) {
                null -> fail("blocked k=$k cut=$cut after=$after")
                false -> { intact(fs);assertTrue(cold.install(k,incoming)) }
                true -> assertTrue(cut==2*minOf(k,3)+1+(if(stale && k<=3) 2 else 0) && after)
            }
            assertArrayEquals(incoming,next.openRead(path(name(1)))!!.use { it.readBytes() })
            assertEquals(55,next.openRead(path(thumb(1)))!!.use { it.read() })
            if (k==3) for(n in 2..3) for(a in listOf(name(n),thumb(n)))
                assertEquals(n-1,next.openRead(path(a))!!.use { it.read() })
        }
    }

    /** Cut off in one data folder, then another is picked: the save goes in there instead of waiting for good. */
    @Test fun aJournalOfAnotherDataFolderDoesNotHoldTheSaveBack() {
        for (cut in 1..7) {
            val old=create()
            val stage=tmp.newFolder()
            val broken=object:FileSpace by old {
                var calls=0
                override fun rename(path:List<String>,newName:String):Boolean { if (++calls==cut) throw PowerCut(); return old.rename(path,newName) }
            }
            try { AutoInstall(broken,"fixture",stage,"one").install(3,incoming); fail("not interrupted") } catch (_:PowerCut) {}
            for (fresh in listOf(DirSpace(tmp.newFolder()),create())) {
                val copy=tmp.newFolder().also { stage.copyRecursively(it,overwrite=true) }
                val next=AutoInstall(fresh,"fixture",copy,"two")
                assertEquals("cut $cut",false,next.recover(3,incoming))
                fresh.openWrite(path(name(1)+".new")).use { it.write(incoming) }
                assertTrue(next.install(3,incoming))
                assertArrayEquals(incoming,fresh.openRead(path(name(1)))!!.use { it.readBytes() })
            }
            // Back in the first folder it is undone there as before.
            assertEquals(false,AutoInstall(old,"fixture",stage,"one").recover(3,incoming))
            intact(old)
        }
    }
}
