package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object MarbleRace {
    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun layer(u: Int, v: Int, w: Int, h: Int, x: Int, y: Int, width: Int, height: Int) {
            c.drawBitmap(image, Rect(u, v, u + w, v + h),
                RectF(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()), p)
        }
        layer(0, 0, 320, 188, 0, 0, 1240, 1080)
        layer(0, 240, 216, 240, -46, 420, 594, 660)
        layer(216, 240, 176, 240, 766, 420, 484, 660)
        c.drawCenteredImage(image,Rect(392,240,524,400),620f,514f,468f,566f,p)
        c.drawCenteredImage(image,Rect(320,0,584,136),620f,0f,1096f,564f,p)
        c.drawCenteredImage(image,Rect(320,136,496,208),620f,150f,730f,299f,p)
    }

    // Estimate course progress from active ticks. The opening countdown precedes the start line.
    internal fun marker(elapsed: Int): Float =
        ((elapsed - 300) / (4528 - 300).toFloat()).coerceIn(0f, 1f)

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(key: String, x: Int, y: Int, w: Int, h: Int, src: Rect? = null) {
            c.drawBitmap(art.getValue(key), src,
                RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), p)
        }
        put("sky", 0, 0, 1240, 840)
        for (i in 0..4) for (j in 0..1) put("turf", i * 256, 840 + j * 128, 256, 128)
        fun side(x: Int, player: String, name: String, ball: String, score: Int) {
            c.drawCenteredImage(art.getValue(player),null,x.toFloat(),32f,182f,117f,p)
            c.drawCenteredImage(art.getValue(name),null,x.toFloat(),156f,368f,144f,p)
            c.drawCenteredImage(art.getValue(ball),null,x.toFloat(),310f,458f,458f,p)
            val number = score.toString()
            val digits = PageStrip(c,p)
            number.forEachIndexed { i, ch ->
                val u = (ch - '0') * 18
                digits.tile(art.getValue("digits"),i*172f,438f,172f,188f,Rect(u,0,u+18,18))
            }
            digits.draw(x.toFloat())
        }
        side(309, "human", "egg", "marble", values.getValue("left"))
        side(931, "cpu", "gamma", "ruby", values.getValue("right"))
        // Both textures face down on the course signs.
        c.save()
        c.scale(1f, -1f)
        put("start", 12, -1016, 256, 128)
        put("goal", 972, -1016, 256, 128)
        c.restore()
        p.color = 0xff241531.toInt()
        c.drawRect(267f, 936f, 973f, 968f, p)
        val progress = 277f + 686 * marker(values.getValue("elapsed"))
        p.color = 0xffffc830.toInt()
        c.drawRect(277f, 944f, progress, 960f, p)
        put("marble", progress.toInt() - 46, 906, 92, 92)
    }
}
