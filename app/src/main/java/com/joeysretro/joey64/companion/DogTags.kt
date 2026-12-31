package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect
import android.graphics.Path

@Suppress("UNUSED_PARAMETER")
internal object DogTags {
    fun compose(mark:Bitmap):Bitmap {
        val raw=IntArray(mark.width*mark.height)
        mark.getPixels(raw,0,mark.width,0,0,mark.width,mark.height)
        fun byte(x:Int,y:Int)=raw[mark.width*y+x] and 255
        fun color(index:Int,y:Int):Int {
            val v=byte(index%128*2,y+index/128)*256+byte(index%128*2+1,y+index/128)
            fun channel(k:Int)=((v shr k) and 31)*255/31
            return -0x1000000 or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        // Wild Choppers fills the first 244 columns of its 256-wide sheet.
        val wild=mark.width==256
        val w=if(wild) 244 else 200
        val h=if(wild) 166 else 120
        val palette=if(wild) 166 else 140
        val out=IntArray(w*(h+32))
        for(y in 0 until h) for(x in 0 until w) {
            val index=if(wild) byte(x,y) else byte(x+61,y+17)
            if(index!=0) out[y*w+x]=color(index,palette)
        }
        for(y in 0..31) for(x in 0..31) out[(y+h)*w+x]=color(byte(x+y%8*32,palette+4+y/8),palette+2)
        return Bitmap.createBitmap(out,w,h+32,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(3)
        val height=mark.height-32
        for(i in -3..2) for(j in 0..2) {
            val x=620+i*384f
            val y=j*384f
            c.drawBitmap(mark,Rect(0,height,32,mark.height),RectF(x,y,x+384,y+384),p)
        }
        p.color=0x8c081815.toInt()
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.color=-1
        val w=minOf(480f*mark.width/height,(c.clipBounds.right-c.clipBounds.left)/2f)
        val h=w*height/mark.width
        c.drawCenteredImage(mark,Rect(0,0,mark.width,height),620f,540-h,2*w,2*h,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(3)
        for(i in -3..2) for(j in 0..2) {
            val x=620+i*384f
            val y=j*384f
            c.drawBitmap(art.getValue("ground"),null,RectF(x,y,x+384,y+384),p)
        }
        p.color=0xc0101519.toInt()
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.color=0xff929483.toInt()
        c.drawRect(196f,26f,1044f,874f,p)
        p.color=-1
        c.drawBitmap(art.getValue("terrain"),null,RectF(204f,34f,1036f,866f),p)
        // HUD positions are relative to the screen center, with positive Y up.
        fun field(key:String)=Float.fromBits(values.getValue(key))
        for(i in 0..12) {
            val x=620+(field("east$i")-101)*13
            val y=450-(field("north$i")+66)*13
            p.color=0xff101010.toInt()
            c.drawCircle(x,y,16f,p)
            p.color=when {
                i==12 -> 0xff5bff32.toInt()
                i<9 -> 0xffff3824.toInt()
                else -> -1
            }
            c.drawCircle(x,y,12f,p)
            if(i==12) {
                val dx=field("sin")
                val dy=field("cos")
                val tip=Path()
                tip.moveTo(x-35*dx,y-35*dy)
                tip.lineTo(x+12*dy,y-12*dx)
                tip.lineTo(x-12*dy,y+12*dx)
                tip.close()
                c.drawPath(tip,p)
            }
        }
        p.color=-1
        val gauge = art.getValue("gauge")
        val left = PageInk.start(gauge,620f,1120f)
        c.drawBitmap(gauge,null,RectF(left,895f,left+1120,1055f),p)
        val fuel=values.getValue("fuel")
        p.color=0xffff4900.toInt()
        c.drawRect(left+60,935f,left+60+9.6f*fuel,1015f,p)
    }
}
