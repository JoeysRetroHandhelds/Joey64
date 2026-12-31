package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

/** The game's team abbreviations and scores, in the same order as the on-court HUD. */
internal object JamBoard {
    // Each three-scanline transfer swaps the halves of 64-bit words on its middle line.
    fun compose(mark:Bitmap):Bitmap {
        val px = IntArray(512*500)
        mark.getPixels(px,0,512,0,0,512,500)
        for (y in 1 until 438 step 3) for (x in 0 until 584 step 8) for (j in 0..3) {
            val i = y*584+x+j
            val tmp = px[i]
            px[i] = px[i+4]
            px[i+4] = tmp
        }
        return Bitmap.createBitmap(px,584,438,Bitmap.Config.ARGB_8888)
    }

    private fun court(c:Canvas) {
        val p = Paint()
        c.drawColor(0xff633323.toInt())
        for (i in 0..17) {
            val y = i*60f
            p.shader = LinearGradient(0f,y,0f,y+60,0xffd39251.toInt(),0xffac6038.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(-360f,y,1600f,y+57,p)
            p.shader = null
            p.color = 0xff603120.toInt()
            for (j in 0..4) {
                val x = -360f + j*480 + i%3*160
                c.drawRect(x,y,x+3,y+60,p)
            }
        }
        p.color = 0xfff6d695.toInt()
        for (y in listOf(42f,1026f)) c.drawRect(-360f,y,1600f,y+12,p)
    }

    fun title(c:Canvas,mark:Bitmap) {
        court(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.color = 0xff10192d.toInt()
        c.drawRect(24f,90f,1216f,990f,p)
        c.drawBitmap(mark,null,RectF(36f,102f,1204f,978f),p)
        // Cover the menu prompt within the top rail of the portrait.
        c.drawRect(176f,174f,664f,264f,p)
        p.color = 0xffe98134.toInt()
        for (i in 0..11) {
            val x = 188f+i*39
            c.drawRect(x,211f,x+35,227f,p)
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        fun text(key:String,n:Int) = (0 until n).map { values.getValue(key+it).toChar() }.joinToString("")
        val away = text("away",3).trimStart()
        val home = text("home",3).trimStart()
        if ((away+home).any { it !in '0'..'9' }) return
        court(c)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val filter = Paint(Paint.FILTER_BITMAP_FLAG)
        fun panel(x:Int,y:Int,w:Int,h:Int,r:Int,color:Long) {
            p.color = color.toInt()
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun line(word:String,cx:Int,cy:Int,requested:Int) {
            val letters = word.map { art.getValue("@padded/"+if (it==':') "colon" else it.toString()) }
            val width = letters.sumOf { it.width }-2
            val scale = minOf(requested, (if (cy == 284) 1060 else 482) / width)
            val row = PageStrip(c,filter)
            var x = 0f
            for (glyph in letters) {
                val y = cy-glyph.height*scale/2f
                row.tile(glyph,x,y,glyph.width*scale.toFloat(),glyph.height*scale.toFloat())
                x += glyph.width*scale
            }
            row.draw(cx.toFloat())
        }
        panel(28,96,1184,888,52,0xff111a30)
        panel(39,107,1162,866,44,0xff9bb8ce)
        panel(49,117,1142,846,36,0xff000000)
        line(text("time",5),620,284,23)
        panel(74,443,1092,8,4,0xff6083a2)
        panel(616,482,8,437,4,0xff6083a2)
        for (i in 0..1) {
            val x = 333+i*574
            panel(x-210,485,420,14,7,if (i==0) 0xffdf3043 else 0xff7758c8)
            line(text(if (i==0) "awayCode" else "homeCode",3),x,595,14)
            line(if (i==0) away else home,x,799,18)
        }
    }
}
