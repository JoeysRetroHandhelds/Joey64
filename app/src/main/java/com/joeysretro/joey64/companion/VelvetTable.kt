package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF

internal object VelvetTable {
    // Lobby artwork is stored as 150 32x16 tiles with swapped words on odd rows.
    fun compose(mark:Bitmap):Bitmap {
        val src=IntArray(320*240)
        mark.getPixels(src,0,512,0,0,512,150)
        val pixels=IntArray(src.size) { i ->
            val x=i%320
            val y=i/320
            val offset=(y/16*10+x/32)*512+y%16*32+x%32
            src[if (y%2==0) offset else offset xor 4]
        }
        return Bitmap.createBitmap(pixels,320,240,Bitmap.Config.ARGB_8888)
    }

    private fun felt(c:Canvas) {
        c.drawColor(0xff032521.toInt())
        val p=Paint()
        for (y in 0..8) for (x in -8..7) {
            if ((x+y)%2==0) continue
            p.color=0xff08322b.toInt()
            c.drawRect(620+x*120f,y*120f,740+x*120f,120+y*120f,p)
        }
        p.color=0xffd79738.toInt()
        for (y in listOf(35f,1039f)) c.drawRect(-340f,y,1580f,y+6,p)
    }

    fun title(c:Canvas,mark:Bitmap) {
        felt(c)
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        p.color=0xfff0b84e.toInt()
        c.drawRect(20f,88f,1220f,992f,p)
        c.drawBitmap(mark,null,RectF(28f,96f,1212f,984f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        felt(c)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val ink=Paint()
        val gold=0xfff1ba51.toInt()
        val cream=0xffffefd2.toInt()
        p.color=gold
        c.drawRoundRect(38f,336f,1202f,744f,56f,56f,p)
        p.color=0xff071d1b.toInt()
        c.drawRoundRect(48f,346f,1192f,734f,48f,48f,p)
        fun line(text:String,y:Float,limit:Float,color:Int) {
            val glyphs=text.map { art.getValue(it.toString()) }
            val width=glyphs.sumOf { it.width+1 }-1
            val s=minOf(limit,1080f/width)
            var x=620-width*s/2
            ink.colorFilter=PorterDuffColorFilter(color,PorterDuff.Mode.SRC_IN)
            for (b in glyphs) {
                val bottom=y+maxOf(2.5f,b.height/2f)*s
                c.drawBitmap(b,null,RectF(x,bottom-b.height*s,x+b.width*s,bottom),ink)
                x+=(b.width+1)*s
            }
        }
        val cents=values.getValue("cash")
        val amount="$"+(cents/100)+"."+(cents%100).toString().padStart(2,'0')
        line("CASH",188f,32f,gold)
        line(amount,540f,34f,cream)
        for ((i,suit) in "dchs".withIndex()) {
            val x=242f+252*i
            p.color=gold
            c.drawCircle(x,892f,103f,p)
            p.color=cream
            c.drawCircle(x,892f,95f,p)
            val color=if (i%2==0) 0xffb12e28.toInt() else 0xff102125.toInt()
            ink.colorFilter=PorterDuffColorFilter(color,PorterDuff.Mode.SRC_IN)
            c.drawBitmap(art.getValue(suit.toString()),null,RectF(x-56,836f,x+56,948f),ink)
        }
    }
}
