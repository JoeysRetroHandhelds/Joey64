package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object Furry {
    fun art(rom:ByteBuffer,title:Boolean):Map<String,Bitmap> {
        val data=rom.duplicate().order(ByteOrder.BIG_ENDIAN)
        val curve=intArrayOf(0,3,6,7,9,10,11,12,13,14,15,16,17,18,19,20,21,21,22,23,24,24,25,26,26,27,28,28,29,30,30,31)
        fun color(v:Int)=curve[v and 31]*255/31
        fun mask(at:Int,i:Int)=((data.get(at+i/2).toInt() ushr (4-4*(i%2))) and 15)*17
        fun picture(start:Int,w:Int,h:Int,alpha:Int=0,flip:Boolean=false):Bitmap {
            val pixels=IntArray(w*h)
            var i=0
            data.position(start)
            fun word()=data.short.toInt() and 65535
            while(i<pixels.size) {
                val tag=word()
                val copies=if(tag and 1==1)tag ushr 1 else 1
                require(copies in 1..pixels.size-i)
                val v=if(tag and 1==1)word() else tag
                val rgb=(color(v shr 11) shl 16) or (color(v shr 6) shl 8) or color(v shr 1)
                repeat(copies) {
                    val opacity=if(alpha==0)255 else mask(alpha,i/w*48+i%w)
                    pixels[(h-1-i/w)*w+(if(flip)w-1-i%w else i%w)]=(opacity shl 24) or rgb
                    i++
                }
            }
            if(alpha==0)return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
            val framed=IntArray((w+2)*(h+2))
            for(y in 0 until h)pixels.copyInto(framed,(y+1)*(w+2)+1,y*w,(y+1)*w)
            return Bitmap.createBitmap(framed,w+2,h+2,Bitmap.Config.ARGB_8888)
        }
        if(title)return mapOf("logo" to picture(0x2e7af0,320,240))
        val result=mutableMapOf("left" to picture(0x24f0f8,40,40,0x24f7b4),
            "right" to picture(0x24b374,40,40,0x24b97c,true))
        for(n in 0..9) {
            val ox=(n+1)%8*24
            val oy=96-(n+1)/8*24
            val pixels=IntArray(24*24) { i ->
                val a=mask(0x22552c,(oy+23-i/24)*192+ox+i%24)
                (a shl 24) or 0xffff00
            }
            val ink=pixels.indices.filter { pixels[it] ushr 24!=0 }
            val x=ink.minOf { it%24 }
            val w=ink.maxOf { it%24 }-x+1
            val padded=IntArray((w+2)*26)
            for(y in 0..23)pixels.copyInto(padded,(y+1)*(w+2)+1,y*24+x,y*24+x+w)
            result[n.toString()]=Bitmap.createBitmap(padded,w+2,26,Bitmap.Config.ARGB_8888)
        }
        return result
    }
    private fun rings(c:Canvas) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        p.color=0xff4b1008.toInt()
        c.drawRect(-341f,0f,1581f,1080f,p)
        for((i,rgb) in intArrayOf(0x732209,0x983007,0xb74407,0xd6600d,0xf49016,0xffc23a).withIndex()) {
            val r=944f-i*114
            p.color=rgb or -0x1000000
            c.drawOval(620-r,540-r,620+r,540+r,p)
        }
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val seconds=Float.fromBits(values.getValue("clock")).toInt()
        if(seconds !in 0..120)return
        rings(c)
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        for(i in 0..1) {
            val x=if(i==0)346f else 894f
            p.color=0xff6c1807.toInt()
            c.drawOval(x-247,47f,x+247,541f,p)
            p.color=0xffffd254.toInt()
            c.drawOval(x-234,60f,x+234,528f,p)
            c.drawBitmap(art.getValue(if(i==0)"left" else "right"),null,RectF(x-157.5f,136.5f,x+157.5f,451.5f),p)
        }
        p.color=0xff6c1807.toInt()
        c.drawOval(119f,557f,1121f,1033f,p)
        p.color=0xff410c08.toInt()
        c.drawOval(134f,572f,1106f,1018f,p)
        val digits=seconds.toString().map { art.getValue(it.toString()) }
        val gap=28f
        val scale=15f
        var x=620-(digits.sumOf { it.width-2 }*scale+gap*(digits.size-1))/2
        for(b in digits) {
            c.drawBitmap(b,null,RectF(x-scale,600f,x+(b.width-1)*scale,990f),p)
            x+=(b.width-2)*scale+gap
        }
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        rings(c)
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val w=720f
        c.drawBitmap(mark,null,RectF(620-w,540-.75f*w,620+w,540+.75f*w),p)
    }
}
