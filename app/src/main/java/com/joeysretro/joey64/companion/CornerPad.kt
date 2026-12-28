package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object CornerPad {
    private fun ring(c: Canvas, p: Paint) {
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float, color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,r,r,p)
        }
        val bounds = c.clipBounds
        box(bounds.left.toFloat(),0f,(bounds.right-bounds.left).toFloat(),1080f,0f,0xff0b1723)
        box(32f,32f,1176f,1016f,22f,0xff336b85)
        box(60f,60f,1120f,960f,16f,0xff95d7e9)
        for (i in 0..2) {
            val d = 59f+24*i
            box(d,d,1240-2*d,1080-2*d,19f,0xff0c1e31)
            box(d+5,d+5,1230-2*d,1070-2*d,15f,0xff486581)
            box(d+9,d+9,1222-2*d,1062-2*d,12f,0xff95d7e9)
        }
        for (i in 0..3) {
            val x = if (i%2==0) 22f else 1076f
            val y = if (i<2) 22f else 916f
            val color = when (i) {
                0 -> 0xff215eb6
                3 -> 0xffb52b39
                else -> 0xffd8e3e4
            }
            box(x,y,142f,142f,34f,0xff122435)
            box(x+8,y+8,126f,126f,26f,color)
            box(x+20,y+19,102f,12f,6f,0x66ffffff)
            box(x+18,y+108,106f,14f,7f,0x48000000)
        }
        p.alpha = 255
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        ring(c,p)
        val h = 459f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(161f,540-h,1079f,540+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        ring(c,p)
        val time = values.getValue("minutes").toString().padStart(2,'0')+":"+
            values.getValue("seconds").toString().padStart(2,'0')
        for ((i,ch) in time.withIndex()) {
            val x = 620f+(i-2)*156
            c.drawBitmap(art.getValue(if (ch==':') "padColon" else "pad$ch"),null,
                RectF(x-84,456f,x+84,624f),p)
        }
        for (i in 0..1) {
            val key = if (i==0) "blue" else "red"
            val v = values.getValue(key)
            val y = 213f+504*i
            c.drawBitmap(art.getValue(key),null,RectF(150f,y,1090f,y+150),p)
            val w = v*6f
            val x = if (i==0) 430f else 810f-w
            p.color = when {
                v<30 -> 0xff21d2d9
                v<50 -> 0xff4ee480
                v<70 -> 0xffb3e63f
                else -> 0xffffac2e
            }.toInt()
            c.drawRect(x,y+80,x+w,y+108,p)
        }
    }
}
