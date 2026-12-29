package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MonacoLayerTest {
    @Test fun gameOverDoesNotKeepThePausedRace() {
        for (code in listOf("NFRE","NFRP")) {
            val spec=JSONObject(listOf("debug","main").map { File("src/$it/assets/companion/$code.json") }
                .single { it.exists() }.readText())
            val plan=PagePlan.of(spec)
            val row=mutableMapOf("hud" to (if(code=="NFRE") 0x80203044 else 0x80202e34).toInt(),
                "rank" to 22,"gear" to 2,"gears" to 6,"race" to 2,"paused" to 1)
            fun signal()=PageRules.signal(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray())
            assertEquals(PageRules.HELD,signal())
            row["over"]=1
            assertNull(signal())
            row["over"]=0
            row["race"]=0
            assertNull(signal())
        }
    }

    @Test fun readsBottomUpLayersAtTheirOwnPitchAndPalette() {
        val rom=ByteBuffer.allocate(0x1000000)
        fun layer(at:Int,palette:Int,width:Int,height:Int) {
            rom.putInt(at,(width shl 16)+height)
            // Pack eight literal pixels into nine bytes at a time.
            var pos=at+4
            for (y in 0 until height) {
                for (x in 0 until width step 8) {
                    var pending=0
                    for (i in 0..7) {
                        val pixel=(x+i+y) and 255
                        val literal=256+pixel
                        rom.put(pos++,(pending or (literal ushr (1+i))).toByte())
                        pending=(literal shl (7-i)) and 255
                    }
                    rom.put(pos++,pending.toByte())
                }
            }
            for (i in 0..255) rom.putShort(palette+2*i,(i+1).toShort())
            val image=MonacoPit.decode(rom,at,pos-at,width*height)
            assertEquals(((height-1)%256+1).toShort(),image.getShort(0))
            assertEquals(1.toShort(),image.getShort(2*width*(height-1)))
            assertEquals(((width-1)%256+1).toShort(),image.getShort(image.limit()-2))
            assertThrows(IllegalArgumentException::class.java) { MonacoPit.decode(rom,at,pos-at-1,width*height) }
        }
        layer(0xb12116,0xbc062a,320,105)
        layer(0xbabce2,0xb07656,368,272)
        layer(0xd1c412,0xe97db2,336,72)
    }
}
