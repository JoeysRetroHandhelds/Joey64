package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object Hyper {
    // PACK wraps the same control stream as PageBanks.rnc2 in a little-endian header.
    private fun unpack(src:ByteBuffer,start:Int,size:Int):ByteArray {
        val header=src.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        require(header.getInt(start)==0x4b434150 && header.getInt(start+4)==size)
        val length=12+header.getInt(start+8)
        require(length in 13..src.limit()-start)
        var pos=start+12
        fun take():Int {
            require(pos<start+length)
            return src.get(pos++).toInt() and 255
        }
        var bits=0
        var left=0
        fun bit():Int {
            if(left==0) {
                bits=take()
                left=8
            }
            left--
            return (bits ushr left) and 1
        }
        val out=ByteArray(size)
        var cursor=0
        fun literals(count:Int) {
            require(count<=size-cursor)
            repeat(count) { out[cursor++]=take().toByte() }
        }
        bit()
        bit()
        while(true) {
            while(bit()==0) literals(1)
            var n=2
            if(bit()==0) {
                n=4+bit()
                if(bit()!=0) {
                    n=(n-1)*2+bit()
                    if(n==9) {
                        var run=0
                        repeat(4) { run=run*2+bit() }
                        literals((run+3)*4)
                        continue
                    }
                }
            } else if(bit()!=0) {
                n=3
                if(bit()!=0) {
                    n=take()
                    if(n==0) {
                        if(bit()!=0) continue
                        break
                    }
                    n+=8
                }
            }
            var high=0
            if(n!=2 && bit()!=0) {
                high=bit()
                if(bit()!=0) {
                    high=4+2*high+bit()
                    if(bit()==0) high=2*high+bit()
                } else if(high==0) high=2+bit()
            }
            val distance=high*256+take()+1
            require(distance<=cursor && n<=size-cursor)
            repeat(n) {
                out[cursor]=out[cursor-distance]
                cursor++
            }
        }
        require(cursor==size)

        return out
    }
    fun art(rom:ByteBuffer,title:Boolean):Map<String,Bitmap> {
        val bg=ByteBuffer.wrap(unpack(rom,if(title)0x295288 else 0x968d8,153600))
        fun channel(n:Int)=(n and 31)*255/31
        val sky=IntArray(76800) {
            val v=bg.short.toInt()
            -0x1000000 or (channel(v shr 11) shl 16) or (channel(v shr 6) shl 8) or channel(v shr 1)
        }
        if(title) {
            // The badge has a solid outline. Keep its white lettering untouched.
            fun pale(i:Int)=minOf((sky[i] shr 16) and 255,(sky[i] shr 8) and 255,sky[i] and 255)>188
            for(x in 0..319) {
                var i=x
                while(i<sky.size && pale(i)) { sky[i]=0; i+=320 }
                i=x+239*320
                while(i>=0 && pale(i)) { sky[i]=0; i-=320 }
            }
            val badge=Bitmap.createBitmap(sky,320,240,Bitmap.Config.ARGB_8888)
            return mapOf("logo" to badge,"badge" to badge,"sky" to art(rom,false).getValue("sky"))
        }
        val image=Bitmap.createBitmap(sky,320,240,Bitmap.Config.ARGB_8888)
        val result=mutableMapOf("sky" to image)
        fun sprite(src:ByteArray,stride:Int,x:Int,y:Int,size:Int):Bitmap {
            val data=ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN)
            val side=size+2
            val out=IntArray(side*side)
            for(j in 0 until size)for(i in 0 until size) {
                val at=(y+j)*stride+x+i
                val index=(src[64+at/2].toInt() shr (at%2*4)) and 15
                val v=data.getShort(20+2*index).toInt()
                if(v and 32767!=0)out[(j+1)*side+i+1]=-0x1000000 or
                    (channel(v) shl 16) or (channel(v shr 5) shl 8) or channel(v shr 10)
            }
            // Preserve the one-pixel strokes when the page is filtered.
            val expanded=IntArray(side*side*16) { i -> out[i/(side*16)*side+i/4%side] }
            return Bitmap.createBitmap(expanded,side*4,side*4,Bitmap.Config.ARGB_8888)
        }
        result["ship"]=sprite(unpack(rom,0x1108e8,192),16,0,0,16)
        val font=unpack(rom,0xccf64,2560)
        for(i in 0..9)result[i.toString()]=sprite(font,208,i*8,8,7)
        return result
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val w=maxOf(720f,c.clipBounds.width()/2f)
        c.drawBitmap(art.getValue("sky"),null,RectF(620-w,540-w*.75f,620+w,540+w*.75f),p)
        fun stamp(key:String,x:Float,y:Float,scale:Float) {
            val b=art.getValue(key)
            val r=b.width*scale/8
            val center=if(key=="1")x-scale else x
            c.drawBitmap(b,null,RectF(center-r,y-r,center+r,y+r),p)
        }
        val score=values.getValue("score").toString().padStart(7,'0')
        p.color=0xff090407.toInt()
        c.drawRect(40f,128f,1200f,348f,p)
        p.color=0xffbe390f.toInt()
        c.drawRect(40f,348f,1200f,353f,p)
        for(i in score.indices)stamp(score[i].toString(),620f+(i-3)*160,238f,17f)
        stamp("ship",400f,702f,28f)
        val count=values.getValue("ships").toString()
        p.color=0xff090407.toInt()
        c.drawOval(654f,474f,1110f,930f,p)
        stamp(count,882f,702f,35f)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val half=maxOf(720f,c.clipBounds.width()/2f)
        c.drawBitmap(art.getValue("sky"),null,RectF(620-half,540-half*.75f,620+half,540+half*.75f),p)
        val w=minOf(720f,c.clipBounds.width()/2f)
        c.drawBitmap(art.getValue("badge"),null,RectF(620-w,540-w*.75f,620+w,540+w*.75f),p)
    }
}
