package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object Ninth {
    private fun pixel(d:ByteBuffer,a:Int,pal:Int=0):Int {
        val n=d.getShort(if(pal==0) a else pal+2*(d.get(a).toInt() and 255)).toInt()
        fun ch(s:Int)=(n shr s and 31)*255/31
        return if(n and 1==0) 0 else -0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
    }
    fun art(rom:ByteBuffer):Map<String,Bitmap> {
        val labels=rom
        val numbers=rom.duplicate().apply { position(16416) }.slice()
        fun tile(d:ByteBuffer,x:Int,y:Int,w:Int,h:Int):Bitmap {
            val pixels=IntArray((w+2)*(h+2))
            for(j in 0 until h) for(i in 0 until w) {
                val u=x+i
                val pair=d.get(32+(y+j)*128+u/2).toInt()
                val index=(pair shr (4-4*(u%2))) and 15
                pixels[(j+1)*(w+2)+i+1]=pixel(d,index*2)
            }
            return Bitmap.createBitmap(pixels,w+2,h+2,Bitmap.Config.ARGB_8888)
        }
        // The menu photo stores every other column in a 200-byte stride.
        val photo=rom.duplicate().apply { position(32832) }.slice()
        val bat=IntArray(320*240) { pixel(photo,2*(photo.get(512+it/320*200+it%320/2).toInt() and 255)) }
        val art=mutableMapOf("bat" to Bitmap.createBitmap(bat,320,240,Bitmap.Config.ARGB_8888),
            "ball" to tile(labels,160,64,79,31),"strike" to tile(labels,0,0,80,31),
            "out" to tile(labels,81,0,79,31))
        for(i in 0..3) art[i.toString()]=tile(numbers,25*i,45,25,41)
        return art
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        p.alpha=136
        c.drawBitmap(art.getValue("bat"),null,RectF(-340f,-145f,1580f,1295f),p)
        p.alpha=255
        val count=values.getValue("count")
        fun row(label:String,n:Int,y:Float) {
            val word=art.getValue(label)
            val line=PageStrip(c,p)
            line.tile(word,86f,y-148.5f,9f*word.width,297f)
            line.tile(art.getValue(n.toString()),938f,y-172f,216f,344f)
            line.draw(620f)
        }
        row("ball",count and 15,190f)
        row("strike",count shr 4 and 3,540f)
        row("out",count shr 6,890f)
    }

    // The translucent prompt tints the jersey purple. Recover the shading from
    // its green channel and interpolate through the opaque letters and outlines.
    fun compose(pixels:IntArray):Bitmap {
        fun source(x:Int,y:Int)=pixels[y*328+x]
        fun blend(a:Int,b:Int,f:Int):Int {
            fun channel(k:Int)=((a shr k and 255)*(100-f)+(b shr k and 255)*f)/100
            return -0x1000000 or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
        fun shirt(x:Int,y:Int):Int {
            if(y<183 || y>227 || x>=132) return source(x,y)
            var sum=0
            var total=0
            for(dy in -7..7) for(dx in -4..4) {
                val u=x+dx
                val v=y+dy
                if(u !in 12..129 || v !in 184..226) continue
                val c=source(u,v)
                val green=c shr 8 and 255
                if((c and 255)<88 || (c and 255)-green<52 || green>100) continue
                val w=140/(1+3*dx*dx+dy*dy)
                total+=w
                sum+=w*green
            }
            val g=if(total>0) sum*2/total+20 else 124
            val fabric=-0x1000000 or ((g+13) shl 16) or (g shl 8) or (g+9)
            val edge=source(x.coerceAtLeast(18),if(y<205) 182 else 229)
            val original=source(x,y)
            val shade=original shr 8 and 255
            val texture=if((original and 255)-shade>=56 && shade in 20..100 && y in 184..226)
                (2*shade+20-g).coerceIn(-22,22) else 0
            val sample=blend(fabric+texture*0x10101,edge,(100-minOf((y-182)*6,(229-y)*10)).coerceIn(0,100))
            val seam=source(132,y)
            val collar=blend(source(132,(y-2).coerceAtLeast(182)),source(132,(y+2).coerceAtMost(228)),50)
            val smooth=blend(collar,seam,((x-125)*14).coerceIn(0,100))
            return blend(sample,smooth,((x-117)*100/15).coerceIn(0,100))
        }
        // Preserve the central photograph at native aspect. Reflect the
        // unobstructed outfield beyond the portrait, avoiding the smaller badge.
        val image=IntArray(400*224) { i ->
            val x=i%400-8
            val y=i/400+8
            val left=source(8+kotlin.math.abs((x+16)%54-27),8+(y-8)/2)
            val right=source(317-kotlin.math.abs((x-317+29)%58-29),8+(y-8)*2/3)
            val seam=169+(80-x)*3/5
            val edge=if(x<87 && y>=seam) {
                val cloth=shirt(75+kotlin.math.abs(x-70)%20,172+(y-seam).coerceAtMost(58))
                blend(left,cloth,minOf(100,(y-seam)*20))
            } else left
            when {
                x<69 -> edge
                x<87 -> blend(edge,shirt(x,y),(x-69)*100/18)
                x<309 -> shirt(x,y)
                x<320 && y<162 -> blend(source(x,y),right,(x-309)*9)
                x<320 -> source(x,y)
                y>215+(x-320) -> source(318-(x-320),y)
                else -> right
            }
        }
        return Bitmap.createBitmap(image,400,224,Bitmap.Config.ARGB_8888)
    }
    fun title(c:Canvas,mark:Bitmap) {
        c.drawBitmap(mark,null,RectF(-344.28f,0f,1584.28f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
