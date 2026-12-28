package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

internal object SteelClock {
    private fun stage(c:Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(0xff080808.toInt())
        for (side in 0..1) {
            c.save()
            if (side==1) {
                c.translate(1240f,1080f)
                c.rotate(180f)
            }
            p.shader = LinearGradient(0f,0f,0f,164f,0xff161519.toInt(),0xff070708.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(-360f,0f,1600f,164f,p)
            for (i in -4..16) {
                val x = i*104f
                p.shader = LinearGradient(x,0f,x,154f,0xffb9a694.toInt(),0xff39281f.toInt(),Shader.TileMode.CLAMP)
                c.drawRoundRect(x+4,18f,x+100,134f,6f,6f,p)
                p.shader = null
                p.color = 0xff322c2c.toInt()
                c.drawRoundRect(x+10,24f,x+94,128f,4f,4f,p)
                for (y in 40..115 step 25) {
                    p.color = 0xff988474.toInt()
                    c.drawRect(x+19,y.toFloat(),x+85,y+12f,p)
                    p.color = 0xff0c0909.toInt()
                    c.drawRect(x+19,y.toFloat(),x+85,y+9f,p)
                }
            }
            p.shader = LinearGradient(0f,148f,0f,169f,0xfff63a34.toInt(),0xff630606.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(-360f,148f,1600f,169f,p)
            c.restore()
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        stage(c)
        c.save()
        // The title plate occupies the upper part of the wide interlaced menu.
        c.clipRect(40f,230f,1200f,850f)
        c.drawBitmap(mark,null,RectF(-204f,146f,1444f,1298f),Paint(Paint.FILTER_BITMAP_FLAG))
        c.restore()
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        stage(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("stamp"),null,RectF(340f,223f,900f,463f),p)
        val time = values.getValue("timerLeft")
        val text = (time/60).toString()+":"+(time%60).toString().padStart(2,'0')
        val width = if (text.length==5) 936f else 720f
        var x = 620f-width/2
        for (digit in text) {
            val colon = digit==':'
            val w = if (colon) 72f else 168f
            val h = if (colon) 104f else 143f
            val image = art.getValue("@padded/"+(if (colon) "colon" else digit.toString()))
            c.drawBitmap(image,null,RectF(x-15f,667f-h,x+w+15f,719f+h),p)
            x += w+48f
        }
    }
}
