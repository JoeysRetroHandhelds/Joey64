package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object BubbleDrop {

    // Two 512-byte rows per texture line. The logo is CI8 and the checks are CI4.
    fun compose(mark:Bitmap):Bitmap {
        require(mark.width==512 && mark.height==344)
        val src=IntArray(512*344)
        mark.getPixels(src,0,512,0,0,512,344)
        fun byte(i:Int)=src[i] and 255
        fun palette(row:Int,size:Int)=IntArray(size) { i ->
            val pos=row*512+i*2
            val n=(byte(pos) shl 8) or byte(pos+1)
            fun expand(bit:Int)=((n shr bit) and 31)*255/31
            if(n and 1==0) 0 else 0xff000000.toInt() or (expand(11) shl 16) or
                (expand(6) shl 8) or expand(1)
        }
        val logo=palette(214,256)
        val grid=palette(343,16)
        val out=IntArray(480*270)
        for(y in 0..269) for(x in 0..479) {
            val pair=byte(215*512+(y%64)*1024+x%64/2)
            val bg=grid[if(x%2==0) pair shr 4 else pair and 15]
            val ink=if(x in 97..382 && y in 81..187) logo[byte((y-81)*1024+x-97)] else 0
            out[y*480+x]=if(ink!=0) ink else if(bg!=0) bg else 0xff073865.toInt()
        }
        return Bitmap.createBitmap(out,480,270,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(1)
        p.isFilterBitmap=true
        c.drawBitmap(mark,null,RectF(-340f,0f,1580f,1080f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(1)
        p.isFilterBitmap=true
        for(i in 0..107) {
            val y=10f*i
            p.color=0xff001349.toInt()+i*0x101
            c.drawRect(c.clipBounds.left.toFloat(),y,c.clipBounds.right.toFloat(),y+10,p)
        }
        fun bubble(i:Int,x:Float,y:Float,size:Float) {
            val src=art.getValue("@padded/orb"+(i and 3))
            val radius=size*9/16
            c.drawBitmap(src,null,RectF(x-radius,y-radius,x+radius,y+radius),p)
        }
        for(i in -11..10) {
            bubble(i,666f+i*92,46f,92f)
            bubble(1-i,666f+i*92,1034f,92f)
        }
        for(i in 0..7) {
            p.alpha=if(i<values.getValue("shots")) 255 else 48
            bubble(i,116f+i*144,836f,139f)
        }
    }
}
