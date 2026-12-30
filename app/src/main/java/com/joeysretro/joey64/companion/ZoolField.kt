package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object ZoolField {
    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image, Rect(0, 0, 320, 240), RectF(0f, 0f, 1240f, 1080f), p)
        c.drawBitmap(image, Rect(320, 0, 576, 160), RectF(124f, 110f, 1116f, 730f), p)
    }

    // The text box moves to the other side of the cursor near the map edges.
    internal val destinations = mapOf(
        (41 to 109) to (17 to 92), (53 to 73) to (29 to 58),
        (68 to 148) to (42 to 167), (119 to 68) to (95 to 52),
        (145 to 55) to (121 to 39), (150 to 98) to (126 to 82),
        (128 to 128) to (128 to 121), (187 to 60) to (180 to 42),
        (252 to 104) to (244 to 88)
    )

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        c.drawBitmap(art.getValue("town"), null, RectF(0f, 0f, 1240f, 1080f), p)
        val key = values.getValue("x") to values.getValue("y")
        for ((id, point) in destinations) {
            val x = point.first * 1240f / 288
            val y = point.second * 1080f / 224
            p.color = 0xff391e10.toInt()
            c.drawCircle(x, y, 16f, p)
            p.color = 0xffffe692.toInt()
            c.drawCircle(x, y, 10f, p)
        }
        val (tx, ty) = destinations[key] ?: return
        val x = (tx * 1240f / 288).coerceIn(100f, 1140f)
        val y = ty * 1080f / 224 - 44f
        p.color = 0xff391e10.toInt()
        c.drawCircle(x, y, 96f, p)
        p.color = 0xffffd458.toInt()
        c.drawCircle(x, y, 86f, p)
        p.color = 0xff432014.toInt()
        c.drawCircle(x, y, 77f, p)
        c.drawBitmap(art.getValue("hero"), null, RectF(x-88f, y-91f, x+88f, y+85f), p)
    }
}
