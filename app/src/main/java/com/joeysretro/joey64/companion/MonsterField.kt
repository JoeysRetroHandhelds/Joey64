package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.floor

/** The island is a textured model. Project its triangles once when the title bank arrives. */
internal object MonsterField {
    private const val W = 576
    private const val H = 500
    private class Point(val x:Float,val y:Float,val depth:Float,val s:Float,val t:Float)
    fun landscape(raw:ByteArray):IntArray {
        require(raw.size==6392+68448+76800)
        fun u(a:Int)=raw[a xor 3].toInt() and 255
        fun word(a:Int)=u(a)*256+u(a+1)
        fun signed(a:Int)=word(a).toShort().toInt()
        fun address(a:Int)=6392+(u(a+5)*65536+word(a+6))-0x22f910
        fun rgb(v:Int)=-0x1000000 or ((v shr 11)*255/31 shl 16) or
            ((v shr 6 and 31)*255/31 shl 8) or ((v shr 1 and 31)*255/31)
        val output=IntArray(W*H) {
            val y=it/W
            if (y<245) 0xff0099d5.toInt()+y*90/245*256+y*40/245
            else 0xff23789d.toInt()
        }
        val depths=FloatArray(output.size)
        var palette=0
        var source=0
        var width=0
        var height=0
        var bits=0
        var vertex=0
        fun point(index:Int):Point {
            val a=vertex+index*8
            val depth=1f/(1500-signed(a+4))
            return Point(288f+signed(a)*670*depth,158f+(405-signed(a+2))*670*depth,
                depth,signed(a+8)*depth/64,signed(a+10)*depth/64)
        }
        fun triangle(i:Int) {
            val a=point(u(i))
            val b=point(u(i+1))
            val c=point(u(i+2))
            val area=(b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x)
            if (kotlin.math.abs(area)<0.001f) return
            val left=minOf(a.x,b.x,c.x).toInt().coerceAtLeast(0)
            val right=maxOf(a.x,b.x,c.x).toInt().coerceAtMost(W-1)
            val top=minOf(a.y,b.y,c.y).toInt().coerceAtLeast(0)
            val bottom=maxOf(a.y,b.y,c.y).toInt().coerceAtMost(H-1)
            for (y in top..bottom) for (x in left..right) {
                val v=((x-a.x)*(c.y-a.y)-(y-a.y)*(c.x-a.x))/area
                val w=((b.x-a.x)*(y-a.y)-(b.y-a.y)*(x-a.x))/area
                val q=1-v-w
                if (minOf(q,v,w)<-0.0001f) continue
                val z=q*a.depth+v*b.depth+w*c.depth
                val pixel=y*W+x
                if (z<depths[pixel]) continue
                val s=floor((q*a.s+v*b.s+w*c.s)/z+0.5f).toInt() and (width-1)
                val t=floor((q*a.t+v*b.t+w*c.t)/z+0.5f).toInt() and (height-1)
                val n=t*width+s
                val color=when(bits) {
                    16 -> word(source+n*2)
                    8 -> word(palette+u(source+n)*2)
                    else -> {
                        val pair=u(source+n/2)
                        word(palette+2*(if (n%2==0) pair shr 4 else pair and 15))
                    }
                }
                if (color and 1==0) continue
                output[pixel]=rgb(color)
                depths[pixel]=z
            }
        }
        for (i in 0 until 6392 step 8) when (u(i)) {
            4 -> vertex=address(i)
            253 -> {
                if (u(i+8)==232) {
                    palette=address(i)
                    continue
                }
                source=address(i)
                bits=when(u(i+41)) { 64 -> 4; 72 -> 8; else -> 16 }
                width=if (u(i+3)==63) 64 else (word(i+53) shr 6)+1
                height=if (u(i+3)==63) 64 else (word(i+54) and 4095)/4+1
            }
            177 -> { triangle(i+1); triangle(i+5) }
            191 -> triangle(i+5)
        }
        for (y in 0 until 320) for (x in 0 until 480) {
            val color=word(74840+2*(y/2*240+x/2))
            if (color and 1!=0) output[(y+36)*W+x+48]=rgb(color)
        }
        return output
    }

    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun picture(key:String,x:Int,y:Int,w:Int,h:Int) {
            c.drawBitmap(art.getValue(key),null,RectF(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat()),p)
        }
        for (j in 0..3) for (i in -4..7) picture("paper",i*320,j*320,320,320)
        c.drawCenteredImage(art.getValue("heading"),null,620f,12f,916f,141f,p)
        fun PageStrip.label(key:String,x:Int,y:Int) {
            val strip=art.getValue(key)
            for (i in 0 until strip.height/24) {
                val step=if (key=="food46") 59f else if (key=="element") 44f else 72f
                val start=x+i*step
                tile(strip,start,y.toFloat(),step*1.33f,84f,Rect(0,i*24,32,i*24+24))
            }
        }
        fun column(center:Float,content:PageStrip.()->Unit) {
            PageStrip(c,p).apply(content).draw(center)
        }
        p.color=0xee331921.toInt()
        c.drawRect(68f,163f,1172f,1050f,p)
        column(214f) { label("day",0,166); label("dayTail",72,166) }
        column(659f) { label("meal",0,166) }
        column(1028f) { label("element",0,166) }
        for (day in 0..6) {
            val y=256+day*112
            p.color=if (day%2==0) 0xe116165f.toInt() else 0xdb252585.toInt()
            c.drawRect(76f,y.toFloat(),1164f,y+110f,p)
            column(214f) { label("day$day",0,y+12) }
            val id=values.getValue("meal$day")
            column(659f) {
                if (id!=0) tile(art.getValue("item$id"),-113f,y+4f,104f,104f)
                label("food$id",0,y+12)
                if (id==1) {
                    label("coinMiddle",72,y+12)
                    label("coinEnd",144,y+12)
                }
            }
            if (id!=0) column(1028f) { label("element$id",0,y+12) }
        }
    }
}
