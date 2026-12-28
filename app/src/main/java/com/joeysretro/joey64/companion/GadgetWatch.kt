package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.cos
import kotlin.math.sin

internal object GadgetWatch {
    fun title(c: Canvas, mark: Bitmap) {
        val edges = c.clipBounds
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        // Keep the lettering at bottom right and the faces at left on screen.
        val left = maxOf(-100f,edges.left-97f)
        c.drawBitmap(mark,null,RectF(left,0f,left+1440,1080f),ink)
        if (edges.left < left) {
            c.save()
            c.scale(-1f,1f,left,0f)
            c.drawBitmap(mark,Rect(0,0,12,240),RectF(left,0f,edges.right-1240+2*left,1080f),ink)
            c.restore()
        }
        if (edges.right > left+1440) {
            for (i in 0..2) {
                val x = left+1440+i*90
                c.save()
                if (i%2==0) c.scale(-1f,1f,x+45,0f)
                c.drawBitmap(mark,Rect(300,0,320,240),RectF(x,0f,x+90,1080f),ink)
                c.restore()
            }
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        val edges = c.clipBounds
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float, color: Long) {
            ink.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,r,r,ink)
        }
        fun disk(r: Float, color: Long) {
            ink.color = color.toInt()
            c.drawCircle(620f,540f,r,ink)
        }
        box(edges.left.toFloat(),0f,(edges.right-edges.left).toFloat(),1080f,0f,0xff050d18)
        for (y in -60..1080 step 93) {
            box(edges.left.toFloat(),y.toFloat(),(edges.right-edges.left).toFloat(),2f,0f,0xff112334)
        }
        for (sign in intArrayOf(-1,1)) {
            val x = 620f + sign*514f
            for (y in intArrayOf(349,654)) {
                box(x-39,y.toFloat(),78f,77f,13f,0xff76899c)
                box(x-39,y+8f,78f,22f,6f,0xffc5d2dc)
            }
        }
        box(1126f,481f,75f,118f,14f,0xffa5b3bc)
        for (y in 488..590 step 11) box(1134f,y.toFloat(),67f,5f,0f,0xff435468)
        disk(526f,0xff17202b)
        disk(518f,0xff9fb1bf)
        disk(510f,0xff516377)
        disk(499f,0xff142637)
        disk(451f,0xff8b9fac)
        disk(445f,0xff071621)
        disk(436f,0xff12344b)
        disk(432f,0xff061f31)
        // Fixed minute indices surround a separate 100-step stunner gauge.
        for (i in 0 until 60) {
            val angle = i * Math.PI / 30
            val dx = sin(angle).toFloat()
            val dy = -cos(angle).toFloat()
            val major = i%5==0
            val r = if (major) 459f else 475f
            ink.strokeWidth = if (major) 10f else 4f
            ink.color = if (major) 0xffc5eafa.toInt() else 0xff6489a4.toInt()
            c.drawLine(620+dx*r,540+dy*r,620+dx*489,540+dy*489,ink)
        }
        for (i in 0 until 100) {
            val angle = (139.5 - i)*Math.PI/180
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            ink.strokeWidth = 4f
            ink.color = if (i < values.getValue("charge")) 0xff49f7df.toInt() else 0xff34546b.toInt()
            c.drawLine(620+dx*376,540+dy*376,620+dx*407,540+dy*407,ink)
        }
        for (y in intArrayOf(302,696)) box(346f,y.toFloat(),548f,3f,0f,0xff4188a3)
        for (y in intArrayOf(352,552)) box(579f,y-34f,82f,68f,17f,0xff175879)
    }
}
