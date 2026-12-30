package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.cos
import kotlin.math.sin

internal object StarOrbit {
    private val night = 0xff180e25.toInt()
    private fun floor(c: Canvas, p: Paint) {
        val edge = c.clipBounds
        p.color = night
        c.drawRect(edge.left.toFloat(),0f,edge.right.toFloat(),1080f,p)
        for (i in -10..10) {
            for (j in 0..9) {
                val x = 620f+i*112
                val y = j*112f
                p.color = if ((i+j)%2==0) 0xff361740.toInt() else 0xff52214c.toInt()
                c.drawRect(x,y,x+111,y+111,p)
            }
        }
        for (y in intArrayOf(58,1022)) {
            p.color = night
            c.drawRect(edge.left.toFloat(),y-31f,edge.right.toFloat(),y+31f,p)
            for (i in -18..18) {
                p.color = if (i%2==0) 0xffffc72e.toInt() else 0xffe0448c.toInt()
                c.drawCircle(620+i*61f,y.toFloat(),10f,p)
            }
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val left = art["saeki"]
        val right = art["pielle"]
        if (left != null && right != null) {
            c.drawColor(night)
            c.drawBitmap(left, null, RectF(-95f, 0f, 670f, 1080f), p)
            c.drawBitmap(right, null, RectF(620f, 0f, 1385f, 1080f), p)
            val halfHeight = 532f * mark.height / mark.width
            c.drawBitmap(mark, null, RectF(88f, 776f-halfHeight, 1152f, 776f+halfHeight), p)
            return
        }
        floor(c,p)
        p.color = night
        c.drawCircle(620f,540f,416f,p)
        p.color = 0xff983777.toInt()
        c.drawCircle(620f,540f,392f,p)
        p.color = night
        c.drawCircle(620f,540f,372f,p)
        c.drawRoundRect(54f,286f,1186f,794f,56f,56f,p)
        val half = 546f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(74f,540-half,1166f,540+half),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        floor(c,p)
        val star = art.getValue("star")
        fun disc(x: Float, y: Float, r: Float, color: Int) {
            p.color = color
            c.drawCircle(x,y,r,p)
        }
        for (j in 0..1) {
            val x = 321f+598*j
            val team = if (j==0) 0xffe04970.toInt() else 0xff41bbe8.toInt()
            disc(x,437f,275f,night)
            disc(x,437f,260f,team)
            disc(x,437f,245f,night)
            disc(x,437f,216f,team)
            disc(x,437f,209f,night)
            disc(x,437f,143f,team)
            disc(x,437f,132f,night)
            val score = values.getValue("score$j")
            for (i in 0..6) {
                val angle = 2*Math.PI*i/7
                val sx = x+212f*sin(angle).toFloat()
                val sy = 437f-212f*cos(angle).toFloat()
                disc(sx,sy,54f,night)
                disc(sx,sy,46f,if (i<score) 0xff83361a.toInt() else 0xff48334e.toInt())
                if (i<score) {
                    c.drawBitmap(star,null,RectF(sx-42,sy-42,sx+42,sy+42),p)
                } else {
                    disc(sx,sy,35f,night)
                }
            }
            p.color = team
            c.drawRoundRect(x-271,770f,x+271,925f,38f,38f,p)
            p.color = night
            c.drawRoundRect(x-262,779f,x+262,916f,30f,30f,p)
        }
    }
}
