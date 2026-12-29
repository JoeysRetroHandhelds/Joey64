package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object IceTime {
    fun art(
        rom:ByteBuffer, title:Boolean, menuStart:Int, hudStart:Int,
        hudLength:Int, hudShift:Int, panelShift:Int
    ):Map<String,Bitmap> {
        require(hudStart >= 0 && hudLength in 1..0x4c5b0 && hudLength <= rom.limit()-hudStart)
        require(hudShift in 0..0x10000 && panelShift in 0..0x10000)
        // LSB-first LZSS, absolute 12-bit ring index with origin 1.
        fun decode(start:Int,end:Int,size:Int):ByteBuffer {
            val data=ByteArray(size)
            var i=start
            var n=0
            fun byte():Int { require(i<end); return rom.get(i++).toInt() and 255 }
            while(n<size) {
                val flags=byte()
                for(bit in 0..7) {
                    if(n==size) break
                    if(flags and (1 shl bit)!=0) data[n++]=byte().toByte()
                    else {
                        val high=byte()
                        val k=((high and 240) shl 4) or byte()
                        var j=n-1-((n-k) and 4095)
                        require(j>=0)
                        repeat(minOf((high and 15)+2,size-n)) { data[n++]=data[j++] }
                    }
                }
            }
            return ByteBuffer.wrap(data)
        }
        fun bitmap(w:Int,h:Int,get:(Int,Int)->Int):Bitmap {
            val pixels=IntArray(w*h) { i ->
                val v=get(i%w,h-1-i/w)
                fun rgb(s:Int)=(v shr s and 31)*255/31
                if(v and 1==0) 0 else -0x1000000 or (rgb(11) shl 16) or (rgb(6) shl 8) or rgb(1)
            }
            return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
        val menu=decode(menuStart,menuStart+0xea8f,0x25950)
        val art=mutableMapOf("logo" to bitmap(320,240) { x,y ->
            val index=if(x<256) y*256+x else 256*240+y*64+x-256
            menu.getShort(0x150+2*index).toInt()
        })
        val pixels=IntArray(320*240)
        art.getValue("logo").getPixels(pixels,0,320,0,0,320,240)
        for(i in pixels.indices) {
            val x=i%320
            val y=i/320
            val edge=minOf(x,319-x,239-y)
            val color=pixels[i]
            val light=maxOf(color shr 16 and 255,color shr 8 and 255,color and 255)
            val alpha=if(x>282 && y<90) (319-x)*255/38 else maxOf((edge*255/38).coerceAtMost(255),minOf(255,light*3))
            pixels[i]=(color and 0xffffff) or (alpha shl 24)
        }
        art["logo"]=Bitmap.createBitmap(pixels,320,240,Bitmap.Config.ARGB_8888)
        val hud=decode(hudStart,hudStart+hudLength,0x4c5b0+panelShift)
        val crowd=IntArray(384*76)
        for(i in crowd.indices) {
            val x=i%384
            val base=hudShift+0x151d0+x/128*0x39c0
            val idx=hud.get(base+(75-i/384)*128+x%128).toInt() and 255
            val v=hud.getShort(hudShift+0x17cd0+2*idx).toInt()
            fun shade(s:Int)=(v shr s and 31)*4
            crowd[i]=-0x1000000 or (shade(11) shl 16) or (shade(6) shl 8) or shade(1)
        }
        art["stands"]=Bitmap.createBitmap(crowd,384,76,Bitmap.Config.ARGB_8888)
        if(title) return art
        for(i in 0..10) art[i.toString()]=bitmap(8,10) { x,y ->
            val pixel=if(y in 1..8) hud.getShort(hudShift+0xeb30+128*i+16*(y-1)+2*x).toInt() else 0
            // Replace dim segments with the clock tile's opaque black.
            if(pixel==0x2941) 1 else pixel
        }
        for(i in 1..3) art["period$i"]=bitmap(22,12) { x,y ->
            if(x in 1..20 && y in 1..10) hud.getShort(hudShift+0x6680+400*(i-1)+40*(y-1)+2*(x-1)).toInt()
            else 0
        }
        art["panel"]=bitmap(64,26) { x,y ->
            val packed=hud.get(panelShift+0x4c190+32*y+x/2).toInt()
            val idx=(packed shr (4-4*(x%2))) and 15
            hud.getShort(panelShift+0x4c590+idx*2).toInt()
        }
        return art
    }
    private fun stands(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        for(i in 0..2) {
            val y=i*380f
            c.drawBitmap(art.getValue("stands"),null,RectF(-340f,y,1580f,y+380f),p)
        }
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        stands(c,art,p)
        c.drawBitmap(art.getValue("logo"),null,RectF(140f,0f,1100f,720f),p)
        fun tile(key:String,x:Int,y:Int,w:Int,h:Int) {
            val l=620f+14f*(x-32)
            val t=700f+14f*y
            c.drawBitmap(art.getValue(key),null,RectF(l,t,l+14*w,t+14*h),p)
        }
        tile("panel",0,0,64,26)
        tile("period"+values.getValue("period"),24,0,22,12)
        val time=Float.fromBits(values.getValue("clock")).toInt()
        val digits=intArrayOf(if(time>=600) time/600 else 10,if(time>=60) time/60%10 else 10,time/10%6,time%10)
        for(i in digits.indices) tile(digits[i].toString(),15+8*i+(if(i>=2)2 else 0),14,8,10)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        stands(c,art,p)
        c.drawBitmap(mark,null,RectF(-44f,0f,1284f,996f),p)
    }
}