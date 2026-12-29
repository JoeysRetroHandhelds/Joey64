package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import java.nio.ByteBuffer

/** Selection cells, HUD tiles and the 36 stage records in the Japanese cartridge. */
internal object StadiumArt {
    private fun ByteBuffer.word(at:Int)=getShort(at).toInt() and 65535
    private fun ByteBuffer.byte(at:Int)=get(at).toInt() and 255
    private fun ByteBuffer.color(at:Int):Int {
        val v=word(at)
        if(v and 1==0) return 0
        fun ch(shift:Int)=((v ushr shift) and 31)*255/31
        return -0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
    }

    private fun bitmap(w:Int,h:Int,read:(Int,Int)->Int)=Bitmap.createBitmap(
        IntArray(w*h){read(it%w,it/w)},w,h,Bitmap.Config.ARGB_8888)

    private class Tiles(val data:ByteBuffer) {
        val cells=data.getInt(4)
        val colors=data.getInt(8)
        val pixels=data.getInt(12)
        val stride=data.byte(16)*256
        fun pixel(id:Int,x:Int,y:Int,w:Int):Int {
            val desc=cells+8*id
            require(id>=0 && desc+8<=colors)
            val u=data.word(desc)+if(data.word(desc+6) and 1==0) x else w-1-x
            val v=data.word(desc+2)+y
            val pair=data.byte(pixels+(v*stride+u)/2)
            val index=if(u%2==0) pair ushr 4 else pair and 15
            return data.color(colors+2*(data.word(desc+4)+index))
        }
    }

    // The last column continues at x=104 in the lower half of the selection sheet.
    fun portrait(rom:ByteBuffer,id:Int):Pair<Int,Int> {
        val entry=0xe0ccc+id*16
        val x=rom.word(entry)-15
        val y=rom.word(entry+2)-114
        require(x in 5..253 && y in listOf(19,62))
        return x to y
    }

    private fun panorama(data:ByteBuffer):Bitmap? {
        val tiles=Tiles(data)
        val cols=data.byte(20)
        val rows=data.byte(21)
        val w=data.byte(22)
        val h=data.byte(23)
        require(cols in 1..64 && rows in 1..15 && w in 16..32 && h in 16..32)
        val start=data.getInt(0)
        require(start==24 && (start+cols*rows*2+7)/8*8==tiles.cells)
        fun cell(x:Int,y:Int)=data.word(start+2*(y*cols+x))
        val active=(0 until rows).filter { y -> (0 until cols).any { cell(it,y)!=0 } }
        if(active.isEmpty()) return null
        // Keep a single repeat of the horizon and skip the transparent rows.
        val first=active.first()
        val height=(active.last()-first+1)*h
        val width=minOf(cols*w,3*height)
        val offset=if(cols==64) 0 else (cols*w-width)/2
        var visible=false
        val image=bitmap(width,height) { i,j ->
            val x=i+offset
            val id=cell(x/w,first+j/h)
            val color=if(id==0) 0 else tiles.pixel(id,x%w,j%h,w)
            if(color!=0) visible=true
            color
        }
        return image.takeIf { visible }
    }

    fun load(rom:ByteBuffer,art:MutableMap<String,Bitmap>) {
        val faces=ByteBuffer.wrap(TempleTitle.unpack(rom,0x8e8a30,32037,68720))
        val hud=Tiles(ByteBuffer.wrap(TempleTitle.unpack(rom,0x8c6c80,30428,72304)))
        fun strip(id:Int,count:Int)=bitmap(count*16,16) { x,y -> hud.pixel(id+x/16,x%16,y,16) }
        for(id in 0..20) {
            val entry=0x91b2c+id*4
            val length=rom.word(entry)
            if(length==0) continue // random selection
            require(length in 1..4)
            val name=rom.word(entry+2)
            art["name$id/$name"]=strip(name,length)
            val (left,top)=portrait(rom,id)
            art["face$id"]=bitmap(30,42) { x,y ->
                val u=left+x
                val pos=if(u<256) (top+y)*256+u else (top+y+96)*256+104+u-256
                faces.color(faces.getInt(8)+2*faces.byte(faces.getInt(12)+pos))
            }
        }
        for(id in 52..61) art["digit$id"]=strip(id,1)
        for(id in 490..497) art["round$id"]=strip(id,1)
        art["round145"]=strip(145,1)
        art["frame"]=bitmap(48,32) { x,y ->
            val pos=(144+y)*256+x
            val pair=hud.data.byte(hud.pixels+pos/2)
            hud.data.color(hud.colors+0x1c0+2*(if(x%2==0) pair ushr 4 else pair and 15))
        }
        val banks=mutableMapOf<Int,Bitmap?>()
        for(i in 0 until 36) {
            val entry=0x108d94+i*148
            val at=rom.getInt(entry+8)
            if(at!=0 && at !in banks) {
                val size=Integer.reverseBytes(rom.getInt(at))
                val data=TempleTitle.unpack(rom,at,rom.getInt(entry+12)-at,size,true)
                banks[at]=panorama(ByteBuffer.wrap(data))
            }
            // Stages without a painted horizon supply their own lighting colours.
            val light=rom.getInt(entry+96)
            art["stage$at/$light"]=banks[at] ?: bitmap(1,4) { _,y ->
                -0x1000000 or (rom.getInt(entry+intArrayOf(84,96,108,112)[y]) ushr 8)
            }
        }
    }
}
