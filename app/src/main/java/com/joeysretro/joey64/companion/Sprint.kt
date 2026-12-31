package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object Sprint {
    private fun color(v:Int):Int {
        fun ch(s:Int)=(v shr s and 31)*255/31
        return if(v and 1==0) 0 else -0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
    }

    // The second resident chunk contains CI4 ribbons and stacked I4 lettering.
    fun compose(pixels:IntArray,raw:ByteArray):Bitmap {
        val japan = raw.size == 153600 + 0x5620
        val start = if (japan) 0x436ee0 else 0x436f20
        fun byte(a:Int)=raw[(153600+a-start) xor 3].toInt() and 255
        fun mix(x:Int,y:Int,ink:Int,v:Int) {
            if(v==0 || x>=320) return
            val old=pixels[y*320+x]
            fun part(k:Int)=((old shr k and 255)*(15-v)+(ink shr k and 255)*v)/15
            pixels[y*320+x]=-0x1000000 or (part(16) shl 16) or (part(8) shl 8) or part(0)
        }
        fun layer(a:Int,x:Int,y:Int,w:Int,h:Int,ink:Int=-1) {
            for(i in 0 until w*h) {
                val v=(byte(a+i/2) shr (4-4*(i%2))) and 15
                val u=x+i%w
                val t=y+i/w
                if(ink<0) {
                    val p=a+w*h/2+2*v
                    val c=color(byte(p)*256+byte(p+1))
                    if(c!=0) mix(u,t,c,15)
                } else mix(u,t,ink,v)
            }
        }
        if (japan) {
            // The Japanese mark uses two red and two black masks over the stadium.
            layer(0x4376e0,24,61,64,32)
            layer(0x436ee0,24,21,64,64,0xff0000)
            layer(0x43bd00,238,105,64,64,0x008cbe)
            layer(0x437d00,88,25,256,32,0xff0000)
            layer(0x438d00,88,57,256,32,0xff0000)
            layer(0x439d00,88,25,256,32,0)
            layer(0x43ad00,88,57,256,32,0)
        } else if(raw.size == 153600 + 0xbc00) {
            // The European title uses I4 masks over the same stadium.
            layer(0x436f20,14,19,256,64,0xffffff)
            layer(0x438f20,14,19,256,64,0x0087b9)
            layer(0x43af20,14,19,256,64,0)
            layer(0x43ff20,14,19,128,32,0xffffff)
            layer(0x43f720,79,43,128,32,0xffffff)
            for(row in 0 until 32) {
                val ink=0xff0000 or (minOf(255,48+7*row) shl 8) or maxOf(0,24-row)
                layer(0x441b20+64*row,14,24+row,128,1,ink)
                layer(0x442320+64*row,79,48+row,128,1,ink)
            }
            layer(0x440720,23,43,64,16,0xff0000)
            layer(0x440920,23,43,64,16,0xffffff)
            layer(0x43cf20,47,67,256,48,0)
            layer(0x43e720,47,68,256,32,0xffffff)
            layer(0x440b20,47,68,256,32,0xff0000)
        } else {
            layer(0x436f20,16,49,176,16)
            layer(0x4374c0,184,49,128,16)
            layer(0x4378e0,16,86,128,16)
            layer(0x437d00,184,86,128,16)
            fun letters(a:Int,b:Int,d:Int,x:Int,y:Int,w:Int,h:Int) {
                layer(a,x+1,y+1,w,h,0)
                layer(a,x,y,w,h,0xffff00)
                layer(b,x,y,w,h,0)
                layer(d,x,y,w,h,0xffffff)
            }
            letters(0x438120,0x439da0,0x438f60,16,62,176,24)
            letters(0x438960,0x43a5e0,0x4397a0,184,62,128,24)
            letters(0x43b3e0,0x43b7e0,0x43b5e0,122,83,32,16)
            for(x in intArrayOf(140,156,172))
                letters(0x43b4e0,0x43b8e0,0x43b6e0,x,83,32,16)
            layer(0x43abe0,33,49,256,8,0xffffff)
            layer(0x43b9e0,295,77,16,8,0)
        }
        // Keep the full stadium and extend the sky and the dark field at the edges.
        val wide=IntArray(496*279) { i ->
            val x=i%496-88
            val y=i/496-23
            val dx=maxOf(-x,x-319,0)
            val dy=maxOf(-y,y-239,0)
            if(dx+dy==0) pixels[y*320+x] else {
                val radius=minOf(26,1+(dx+dy)/2)
                val sx=x.coerceIn(0,319)
                val sy=y.coerceIn(0,239)
                var red=0
                var green=0
                var blue=0
                var count=0
                for(j in -radius..radius step 2) for(k in -radius..radius step 2) {
                    val u=if(dx==0) (sx+k).coerceIn(0,319) else
                        if(x<0) kotlin.math.abs(k)%8 else 319-kotlin.math.abs(k)%8
                    val v=pixels[(sy+j).coerceIn(0,239)*320+u]
                    red+=v shr 16 and 255
                    green+=v shr 8 and 255
                    blue+=v and 255
                    count++
                }
                val light=maxOf(12,100-dy*3-dx/2)
                fun level(sum:Int)=sum*light/(100*count)
                -0x1000000 or (level(red) shl 16) or (level(green) shl 8) or level(blue)
            }
        }
        return Bitmap.createBitmap(wide,496,279,Bitmap.Config.ARGB_8888)
    }

    fun art(rom:ByteBuffer):Map<String,Bitmap> {
        var offset=0
        fun tile(w:Int,h:Int,flip:Boolean=false,mirror:Boolean=false):Bitmap {
            val a=offset
            val pal=a+w*h/2
            offset=pal+32
            val pixels=IntArray(w*h*(if(mirror)2 else 1)) { j ->
                val i=if(mirror) j/(2*w)*w+minOf(j%(2*w),2*w-1-j%(2*w)) else j
                val u=if(flip) (h-1-i/w)*w+i%w else i
                val v=(rom.get(a+u/2).toInt() shr (4-4*(u%2))) and 15
                color(rom.getShort(pal+v*2).toInt())
            }
            return Bitmap.createBitmap(pixels,if(mirror) 2*w else w,h,Bitmap.Config.ARGB_8888)
        }
        val result=mutableMapOf("sign" to tile(128,32,true),"hedge" to tile(32,64,true,true),
            "track" to tile(64,64,true),"left" to tile(64,32),"right" to tile(128,32),
            "dot" to tile(16,8))
        for(i in 0..9) result[i.toString()]=tile(16,16)
        return result
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun tile(k:String,x:Int,y:Int,w:Int,h:Int) {
            c.drawBitmap(art.getValue(k),null,RectF(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat()),p)
        }
        for(x in -340 until 1580 step 320) {
            if((x+340)%640==0) tile("hedge",x,0,640,640)
            tile("track",x,640,320,320)
            tile("track",x,960,320,320)
        }
        tile("sign",44,142,1152,288)
        tile("left",8,720,582,288)
        tile("right",6,720,1154,288)
        // The seconds suffix is baked into the right half of the clock.
        val center = 494f
        val dot = art.getValue("dot")
        val left = PageInk.start(dot,center,144f)
        c.drawBitmap(dot,null,RectF(left,828f,left+144f,900f),p)
        val digits = PageStrip(c,p)
        for ((i,key) in listOf("tens","ones","tenths","hundredths").withIndex()) {
            val glyph = art.getValue(values.getValue(key).toString())
            digits.tile(glyph,i*144f+(if(i>1)72f else 0f),720f,144f,144f)
        }
        digits.draw(center)
    }
    fun title(c:Canvas,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(mark,null,RectF(-340f,0f,1580f,1080f),p)
    }
}
