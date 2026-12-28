package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class InstrumentPageTest {
    @Test fun learnedOnly() {
        for (mask in 0..4095) {
            val forest=InstrumentPage.selected(false,mask shl 6)
            assertEquals(mask,forest.fold(0) { bits,i -> bits or (1 shl i) })
            val town=InstrumentPage.selected(true,mask shl 6)
            assertEquals(mask and 0x7df,town.fold(0) { bits,i ->
                bits or (1 shl if (i<5) i else i+1)
            })
        }
        assertTrue(InstrumentPage.selected(true,1 shl 24).isEmpty())
    }

    @Test fun stopPauseAndFilmTakePriority() {
        for(second in listOf(false,true)) {
            val v=mapOf("paused" to 0,"mode" to 0,"transition" to 0,"fade" to 0,
                "film" to 0,"movie" to 0,"scripted" to 1,"hud" to 2,
                "instrumentMode" to if(second) 13 else 12)
            assertTrue(InstrumentPage.active(second,v))
            for (field in listOf("paused","mode","transition","fade",if(second) "film" else "movie"))
                assertFalse(InstrumentPage.active(second,v+(field to 1)))
            for (mode in listOf(0,10,11,25,27,54,255))
                assertFalse(InstrumentPage.active(second,v+("instrumentMode" to mode)))
            assertFalse(InstrumentPage.active(second,v+(if(second) "hud" to 50 else "scripted" to 0)))
        }
    }

    @Test fun truncatedOrInvalidPromptIsRejected() {
        val buf=ByteBuffer.allocate(12)
        buf.put(3,8)
        assertEquals(8,InstrumentPage.prompts(buf,3,0).size)
        for (at in listOf(-1,4,Int.MAX_VALUE))
            assertThrows(IllegalArgumentException::class.java) { InstrumentPage.prompts(buf,at,0) }
        for (n in listOf(0,9,255)) {
            buf.put(3,n.toByte())
            assertThrows(IllegalArgumentException::class.java) { InstrumentPage.prompts(buf,3,0) }
        }
        buf.put(3,8)
        buf.put(11,5)
        assertThrows(IllegalArgumentException::class.java) { InstrumentPage.prompts(buf,3,0) }
    }
}
