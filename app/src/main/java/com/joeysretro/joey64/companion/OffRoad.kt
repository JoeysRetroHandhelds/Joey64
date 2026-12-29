package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object OffRoad {
    fun art(rom:ByteBuffer,title:Boolean):Map<String,Bitmap> {
        // After cartridge verification, NOFP uses the same artwork 128 bytes later.
        val shift = if (rom.getInt(0x3b) == 0x4e4f4650) 0x80 else 0
        fun color(pal:Int,index:Int):Int {
            val v=rom.getShort(shift+pal+2*index).toInt()
            fun ch(s:Int)=(v shr s and 31)*255/31
            return -0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
        }
        fun image(w:Int,h:Int,f:(Int)->Int)=Bitmap.createBitmap(
            IntArray(w*h,f),w,h,Bitmap.Config.ARGB_8888)
        fun tile(a:Int,p:Int,x:Int,y:Int,w:Int,h:Int,pad:Int=0)=image(w+2*pad,h+2*pad) { i ->
            val u=i%(w+2*pad)-pad
            val v=i/(w+2*pad)-pad
            if(u !in 0 until w || v !in 0 until h) 0 else {
                val b=rom.get(shift+a+(y+v)*128+(x+u)/2).toInt()
                val idx=(if((x+u)%2==0) b shr 4 else b) and 15
                if(idx==0 && pad>0) 0 else color(p,idx)
            }
        }
        // Two CI8 strips in right-to-left order. Keep the truck and lettering shadows inside the black matte.
        fun sample(x:Int,y:Int):Int {
            val offset=if(x<160) 0x2672f0 else 0x25f0f0
            return rom.get(shift+offset+y*256+x%160).toInt() and 255
        }
        val mark=image(266,116) { i ->
            val x=i%266+28
            val y=i/266+14
            val index=sample(x,y)
            val shadow=y in 21..125 && (x-1 downTo 28).any { sample(it,y)>6 } &&
                (x+1..293).any { sample(it,y)>6 }
            if(index<=6 && !shadow) 0 else color(0x240cf0,index)
        }
        val result=mutableMapOf("logo" to mark,
            // Mojave course card above its printed track name.
            "track" to image(150,100) { i ->
                color(0x2d80e0,rom.get(shift+0x31f3e0+(6+i/150)*256+11+i%150).toInt() and 255)
            })
        if(title) return result
        result["label"]=tile(0x13c198,0x139278,199,0,48,18,1)
        for(i in 0..9) result[i.toString()]=if(i==0)
            tile(0x137760,0x1364e0,0,0,24,36,1)
            else tile(0x136560,0x1364e0,264-24*i,0,if(i==1) 14 else 24,36,1)
        return result
    }

    private fun backdrop(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        c.drawBitmap(art.getValue("track"),null,RectF(-340f,-100f,1580f,1180f),p)
        p.color=0x55000000
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.alpha=255
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art,p)
        val half=570f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(50f,540-half,1190f,540+half),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art,p)
        c.drawBitmap(art.getValue("logo"),null,RectF(50f,50f,1190f,547f),p)
        c.drawBitmap(art.getValue("label"),null,RectF(370f,570f,870f,770f),p)
        val row=values.getValue("time").toString().map { art.getValue(it.toString()) }
        val scale=7f
        var x=620f-row.sumOf { it.width }*scale/2
        for(tile in row) {
            val end=x+tile.width*scale
            c.drawBitmap(tile,null,RectF(x,771f,end,1037f),p)
            x=end
        }
    }
}