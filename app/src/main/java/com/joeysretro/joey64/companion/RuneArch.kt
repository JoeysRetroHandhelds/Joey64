package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.*

internal object RuneArch {
    private class Window(val c:Canvas,val art:Map<String,Bitmap>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun ink(rgb:Int):Paint {
            p.color=rgb or -0x1000000
            return p
        }
        fun rect(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),ink(rgb))
        }
        fun poly(rgb:Int,vararg xy:Int) {
            val path=Path()
            path.moveTo(xy[0].toFloat(),xy[1].toFloat())
            for(i in 2 until xy.size step 2) path.lineTo(xy[i].toFloat(),xy[i+1].toFloat())
            path.close()
            c.drawPath(path,ink(rgb))
        }
        fun sprite(name:String,x:Int,y:Int,h:Int,alpha:Int=255) {
            val image=art[name] ?: return
            val scale=h.toFloat()/image.height
            val bitmap=art["@padded/"+name] ?: image
            val w=bitmap.width*scale/2
            val dy=bitmap.height*scale/2
            p.alpha=alpha
            c.drawBitmap(bitmap,null,RectF(x-w,y-dy,x+w,y+dy),p)
            p.alpha=255
        }
        val dark=0x100b09
        val iron=0x483125
        val lip=0xa37247

        fun slab(x:Int,y:Int,w:Int,h:Int) {
            val l=x-w/2
            val r=x+w/2
            val t=y-h/2
            val b=y+h/2
            rect(l,t,r,b,dark)
            rect(l+4,t+4,r-4,b-4,lip)
            rect(l+7,t+8,r-7,b-6,iron)
            rect(l+13,t+14,r-13,b-14,0x27170e)
            rect(l+16,t+17,r-16,b-18,0x0c0806)
        }
        // Opaque columns in the eight-pixel console font, including the shadow.
        fun columns(g:Char)=when(g) {
            '1' -> 4
            '5','7' -> 6
            else -> 7
        }
        fun span(value:String,unit:Int)=(value.sumOf { columns(it) }+2*(value.length-1))*unit
        fun number(value:String,x:Int,y:Int,unit:Int) {
            var left=x-span(value,unit)/2
            for(g in value) {
                val inset=when(g) { '/' -> 0; '1','5','7' -> 2; else -> 1 }
                sprite(g.toString(),left+(4-inset)*unit,y,8*unit)
                left+=(columns(g)+2)*unit
            }
        }
        fun arch(x:Int,key:String,n:Int) {
            for(i in 0..3) {
                val w=146-i*7
                val y=346+i*10
                val t=y+88
                val b=760-i*7
                val color=when(i) { 0->dark; 1->lip; 2->iron; else->0x100a07 }
                poly(color,x,y,x+w,t,x+w,b,x-w,b,x-w,t)
            }
            for(s in intArrayOf(-1,1)) {
                val a=x+135*s
                for(y in 461..701 step 80) {
                    rect(a-9,y-4,a+9,y+4,dark)
                    rect(a-9,y+3,a+9,y+5,lip)
                }
            }
            sprite(key,x,536,154)
            number(n.toString(),x,672,8)
        }
        fun room(v:Map<String,Int>) {
            for(y in 0..6) for(i in -6..6) sprite("rock",620+i*180,90+y*180,181)
            p.color=0x710f0702
            c.drawRect(-342f,0f,1582f,1080f,p)
            for(y in intArrayOf(18,319,788,1062)) {
                rect(-342,y-14,1582,y+14,dark)
                rect(-342,y-10,1582,y+7,iron)
                rect(-342,y-10,1582,y-7,lip)
            }
            if(c.clipBounds.width()>=1740) for(x in intArrayOf(-153,1393)) {
                for(y in 0..6) slab(x,90+180*y,172,180)
                sprite("rune",x,450,124)
                sprite("rune",x,810,124)
            }
            val hp=v.getValue("hp")
            val gear=v.getValue("gear")
            val face=when {
                gear and 0x180000==0x180000 -> 7
                gear and 0x400000!=0 -> 8
                gear and 0x080000!=0 -> 5
                gear and 0x100000!=0 -> 6
                else -> 4-min(4,hp/20)
            }
            val armor=v.getValue("armor")
            val mail=when {
                gear and 0x8000!=0 -> "mail3"
                gear and 0x4000!=0 -> "mail2"
                else -> "mail1"
            }
            slab(273,168,492,236)
            slab(967,168,492,236)
            slab(620,168,184,188)
            sprite("rune",620,168,148)
            fun stat(x:Int,key:String,n:Int,opacity:Int) {
                val text=n.toString()
                val half=span(text,9)/2
                sprite(key,x-half-12,168,164,opacity)
                number(text,x+94,168,9)
            }
            stat(273,"face"+face,hp,255)
            stat(967,mail,armor,if(armor==0) 140 else 255)
            listOf("shells","nails","rockets","cells").forEachIndexed { i,key ->
                arch(176+i*296,key,v.getValue(key))
            }
            for(x in intArrayOf(320,920)) {
                val kills=x==320
                slab(x,925,580,220)
                sprite(if(kills) "killMark" else "secretMark",x,879,60)
                val current=v.getValue(if(kills) "kills" else "secrets")
                val total=v.getValue(if(kills) "enemies" else "hidden")
                number("$current/$total",x,969,8)
            }
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        Window(c,art).room(values)
    }

    private val backgrounds=java.util.WeakHashMap<Bitmap,Bitmap>()

    private fun stone(mark:Bitmap):Bitmap {
        val src=IntArray(320*240)
        mark.getPixels(src,0,320,0,0,320,240)
        fun cover(left:Int,right:Int) {
            for(y in 184..232) for(x in left..right) {
                val a=minOf(x-left,right-x,y-184,232-y,8)
                val i=y*320+x
                val u=if(x in 71..127) 141-x else x
                val sample=src[(368-y)*320+u]
                fun blend(shift:Int):Int {
                    val u=src[i] ushr shift and 255
                    val v=sample ushr shift and 255
                    return ((u*(8-a)+v*a)/8) shl shift
                }
                src[i]=blend(24) or blend(16) or blend(8) or blend(0)
            }
        }
        cover(8,127)
        cover(257,312)
        // Mirror the stone inside the bevel, from top to bottom, for wide displays.
        val pixels=IntArray(432*240) { i ->
            val x=i%432-56
            val u=when {
                x<6 -> 11-x
                x>=314 -> 627-x
                else -> x
            }
            src[i/432*320+u]
        }
        return Bitmap.createBitmap(pixels,432,240,Bitmap.Config.ARGB_8888)
    }

    @Suppress("UNUSED_PARAMETER")
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        if(mark.width!=320 || mark.height!=240) return
        val image=synchronized(backgrounds) { backgrounds.getOrPut(mark) { stone(mark) } }
        c.drawBitmap(image,null,RectF(-352f,0f,1592f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
