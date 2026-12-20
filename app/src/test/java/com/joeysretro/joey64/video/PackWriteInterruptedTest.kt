package com.joeysretro.joey64.video
import com.joeysretro.joey64.launcher.storage.*
import java.io.*
import org.json.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder

class PackWriteInterruptedTest {
    @get:Rule val tmp=TemporaryFolder()
    private val side="joey64-packs.json"
    private val name="Game_HIRESTEXTURES.hts"
    private val original=JSONObject().put("other",JSONObject().put("shown","Must remain")).toString()
    private val destination get()=File(tmp.root,"textures/$side")
    private fun write(space:FileSpace)=updatePackMetadata(space,side){it.put(name,JSONObject().put("shown","New"))}
    @Test fun oldAlone() = interrupted(FileCopy.OLD_SUFFIX)
    @Test fun partAlone() = interrupted(FileCopy.PART_SUFFIX)
    private fun interrupted(suffix:String){
        val old=File(destination.path+suffix)
        old.parentFile.mkdirs()
        old.writeText(original)
        assertFalse(write(DirSpace(tmp.root)))
        assertFalse(destination.exists())
        assertEquals(original,old.readText())
    }
    @Test fun repeatedShortPrefix(){
        destination.parentFile.mkdirs()
        destination.writeText(original)
        val space=object:FileSpace by DirSpace(tmp.root){
           override fun openRead(path:List<String>):InputStream?= if(path.last()==side)"{}".byteInputStream() else DirSpace(tmp.root).openRead(path)
        }
        assertFalse(write(space))
        assertEquals(original,destination.readText())
        assertTrue(write(DirSpace(tmp.root)))
        assertEquals("Must remain",JSONObject(destination.readText()).getJSONObject("other").getString("shown"))
    }
}