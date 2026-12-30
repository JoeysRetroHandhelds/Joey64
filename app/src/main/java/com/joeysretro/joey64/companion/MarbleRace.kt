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
        layer(392, 240, 132, 160, 386, 514, 468, 566)
        layer(320, 0, 264, 136, 72, 0, 1096, 564)
        layer(320, 136, 176, 72, 255, 150, 730, 299)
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
            put(player, x - 91, 32, 182, 117)
            put(name, x - 184, 156, 368, 144)
            put(ball, x - 229, 310, 458, 458)
            val number = score.toString()
            number.forEachIndexed { i, ch ->
                val u = (ch - '0') * 18
                put("digits", x - number.length * 86 + i * 172, 438, 172, 188, Rect(u, 0, u + 18, 18))
            }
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
