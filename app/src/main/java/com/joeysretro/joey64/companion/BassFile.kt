package com.joeysretro.joey64.companion

import android.graphics.*

internal object BassFile {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun clock(seconds: Int): String {
        val hour = seconds / 3600
        val minute = seconds / 60 % 60
        return hour.toString().padStart(2, '0') +
            ":" + minute.toString().padStart(2, '0')
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, v: Map<String, Int>) {
        val brush = Paint(Paint.FILTER_BITMAP_FLAG)
        fun tile(key: String, x: Float, y: Float, w: Float, h: Float) {
            c.drawBitmap(art.getValue(key), null, RectF(x, y, x+w, y+h), brush)
        }
        // The shore texture runs from the water up to the ridge.
        c.drawColor(0xff426363.toInt())
        c.save()
        c.translate(0f, 540f)
        c.scale(1f, -1f)
        tile("shore", -100f, 0f, 1440f, 540f)
        c.restore()
        tile("shore", -100f, 540f, 1440f, 540f)
        c.drawColor(0x33082739)
        brush.color = 0x88033246.toInt()
        c.drawRect(0f, 540f, 1240f, 1080f, brush)
        brush.color = 0xe0172852.toInt()
        c.drawRoundRect(90f, 102f, 1150f, 435f, 58f, 58f, brush)
        val seconds = v.getValue("seconds")
        val time = clock(seconds)
        val digits = PageStrip(c,brush)
        time.forEachIndexed { i, ch ->
            digits.tile(art.getValue("digit$ch"), i*180f, if (ch == ':') 110f else 142f, 248f, 248f)
        }
        digits.draw(620f)
        c.drawCenteredImage(art.getValue("lure"),null,620f,477f,760f,608f,brush)
    }
}
