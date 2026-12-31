package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.util.zip.Inflater

internal object Chicago {
    private fun load(rom:ByteBuffer,at:Int,size:Int):ByteBuffer {
        // All 14 compressed art blocks move together on the verified NBPP cartridge.
        val shift = if (rom.getInt(0x3b) == 0x4e425050) 0x11b0 else 0
        val source=rom.duplicate().apply { position(at+shift) }
        val block=ByteArray(minOf(65536,source.remaining()))
        source.get(block)
        val data=ByteArray(size)
        val z=Inflater()
        try {
            z.setInput(block)
            require(z.inflate(data)==size && z.finished())
        } finally { z.end() }
        return ByteBuffer.wrap(data)
    }

    fun art(rom:ByteBuffer,title:Boolean):Map<String,Bitmap> {
        fun image(w:Int,h:Int,f:(Int)->Int)=Bitmap.createBitmap(
            IntArray(w*h,f),w,h,Bitmap.Config.ARGB_8888)
        fun stamp(at:Int,w:Int=32,h:Int=32):Bitmap {
            val d=load(rom,at,16+w*h*4)
            require(d.getInt(0)==w && d.getInt(4)==h && d.getInt(8)==32)
            val visible=d.getInt(12)
            return image(visible,h) { i ->
                val v=d.getInt(16+4*(i/visible*w+i%visible))
                (v ushr 8) or (v shl 24)
            }
        }
        fun scene(at:Int,srcX:Int,w:Int,h:Int,fade:Boolean):Bitmap {
            val d=load(rom,at,157456)
            require(d.getInt(0)==328 && d.getInt(4)==240 && d.getInt(8)==16)
            return image(w,h) { i ->
                val x=i%w
                val y=i/w
                val v=d.getShort(16+2*(y*328+x+srcX)).toInt()
                fun ch(s:Int)=(v shr s and 31)*255/31
                val alpha=if(fade) minOf(255,x*18,(w-1-x)*18,y*24,(h-1-y)*17) else 255
                (alpha shl 24) or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
            }
        }
        val result=mutableMapOf("logo" to stamp(0x1b85b0,328,65),
            "street" to scene(0x21ead0,0,320,240,true),
            "wall" to scene(0x8f0150,245,74,85,false))
        if(title) return result
        result["player"]=stamp(0x172ca4)
        val digits=intArrayOf(0x1a3f68,0x1a41bc,0x1a432c,0x1a4558,0x1a47b8,
            0x1a49b0,0x1a4bfc,0x1a4e4c,0x1a4ffc,0x1a5244)
        for(i in digits.indices) result[i.toString()]=stamp(digits[i])
        return result
    }

    private fun street(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap,p:Paint,top:Float,w:Float) {
        c.drawBitmap(art.getValue("wall"),null,RectF(-340f,-564f,1580f,1644f),p)
        c.drawBitmap(art.getValue("street"),null,RectF(620-w/2,top,620+w/2,top+w*0.75f),p)
        val half=w*0.42f
        c.drawCenteredImage(mark,null,620f,top+46f,2*half,2*half*mark.height/mark.width,p)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        street(c,art,mark,Paint(Paint.FILTER_BITMAP_FLAG),48f,1312f)
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        street(c,art,art.getValue("logo"),p,12f,1040f)
        val row=PageStrip(c,p)
        row.tile(art.getValue("player"),382f,784f,260f,260f)
        val digit=art.getValue(values.getValue("lives").toString())
        row.tile(digit,638f,834f,192f,192f)
        row.draw(620f)
    }
}
