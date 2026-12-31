package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

/** The two active shirt numbers under their HUD flags. */
internal object GoalNet {
    private fun backdrop(c:Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(0xff072242.toInt())
        for (i in 0..17) {
            val y = i*60f
            p.color = if (i%2==0) 0xff075637.toInt() else 0xff09623c.toInt()
            c.drawRect(-360f,y,1600f,y+60f,p)
        }
        p.color = 0xffa7d9ac.toInt()
        c.drawRect(616f,0f,624f,1080f,p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 8f
        c.drawCircle(620f,540f,155f,p)
        p.style = Paint.Style.FILL
        c.drawCircle(620f,540f,14f,p)
    }

    fun title(c:Canvas,mark:Bitmap) {
        backdrop(c)
        val frame = Paint(Paint.ANTI_ALIAS_FLAG)
        frame.color = 0xff080419.toInt()
        c.drawRect(-18f,150f,1258f,930f,frame)
        frame.color = 0xffe0f4ff.toInt()
        c.drawRect(-6f,162f,1246f,918f,frame)
        c.save()
        c.clipRect(0f,168f,1240f,912f)
        c.drawBitmap(mark,null,RectF(0f,168f,1240f,1098f),Paint(Paint.FILTER_BITMAP_FLAG))
        c.restore()
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        backdrop(c)
        // The teams change ends at half time, and a captain may choose an end at the toss.
        val turned = values["side"]==65027
        for (i in 0..1) {
            val left = i==0
            val blue = left!=turned
            val x = if (left) 310f else 930f
            val edge = if (blue) 0xff083aa3.toInt() else 0xff971325.toInt()
            val light = if (blue) 0xff247cf3.toInt() else 0xfff1343b.toInt()
            c.save()
            c.translate(x,0f)
            p.color = 0xff061125.toInt()
            c.drawRoundRect(-248f,48f,248f,392f,18f,18f,p)
            p.color = 0xffe0f4ff.toInt()
            c.drawRect(-234f,62f,234f,378f,p)
            val flag = art["flag${values[if (blue) "teamA" else "teamB"]}"] ?: art.getValue(if (blue) "left" else "right")
            c.drawBitmap(flag,null,RectF(-228f,68f,228f,372f),p)

            val shirt = Path().apply {
                moveTo(-75f,462f)
                quadTo(0f,556f,75f,462f)
                lineTo(173f,490f)
                lineTo(270f,606f)
                lineTo(201f,679f)
                lineTo(166f,646f)
                lineTo(166f,1006f)
                lineTo(-166f,1006f)
                lineTo(-166f,646f)
                lineTo(-201f,679f)
                lineTo(-270f,606f)
                lineTo(-173f,490f)
                close()
            }
            p.style = Paint.Style.STROKE
            p.strokeJoin = Paint.Join.ROUND
            p.strokeWidth = 22f
            c.drawPath(shirt,p)
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f,480f,0f,1006f,light,edge,Shader.TileMode.CLAMP)
            c.drawPath(shirt,p)
            p.shader = null
            val number = values.getValue(if (blue) "blue" else "red").toString()
            val row = PageStrip(c,p)
            for ((j,digit) in number.withIndex()) {
                val mid = (2*j-number.lastIndex)*74f
                row.tile(art.getValue(digit.toString()),mid-72f,641f,144f,224f)
            }
            row.draw(0f)
            c.restore()
        }
    }
}
