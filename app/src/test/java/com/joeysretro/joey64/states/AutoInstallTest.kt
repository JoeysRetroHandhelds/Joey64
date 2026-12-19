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
}
