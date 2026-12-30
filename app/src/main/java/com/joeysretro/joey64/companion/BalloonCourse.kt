package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import kotlin.math.min

/** Aerial course with the race HUD's balloon sprites. */
internal object BalloonCourse {
    fun background(c: Canvas, art: Map<String, Bitmap>) {
        coast(c, art)
        outline(c, art.getValue("course3"), 620f, 540f, 920f)
    }

    private fun coast(c: Canvas, art: Map<String, Bitmap>) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        val water = art.getValue("water")
        for (y in 0..3) for (x in -2..5) {
            c.drawBitmap(water, null, RectF(x*310f, y*270f, (x+1)*310f, (y+1)*270f), ink)
        }
        c.drawColor(0x77074778)
        for (side in 0..1) {
            c.save()
            if (side == 1) {
                c.translate(1240f, 1080f)
                c.scale(-1f, -1f)
            }
            c.translate(minOf(0, c.clipBounds.left).toFloat(), 0f)
            c.drawBitmap(art.getValue("leaves"), null, RectF(-72f,-87f,245f,155f), ink)
            c.drawBitmap(art.getValue("tree"), null, RectF(-142f,825f,160f,1127f), ink)
            c.drawBitmap(art.getValue("tree"), null, RectF(68f,991f,284f,1207f), ink)
            c.restore()
        }
    }

    private fun outline(c: Canvas, map: Bitmap, x: Float, y: Float, size: Float) {
        val scale = min(size / map.width, size / map.height)
        val w = map.width * scale / 2
        val h = map.height * scale / 2
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        fun stroke(color: Int, spread: Float, offset: Float) {
            ink.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
            repeat(8) { step ->
                val angle = step * Math.PI / 4
                val cx = x + spread * kotlin.math.cos(angle).toFloat()
                val cy = y + offset + spread * kotlin.math.sin(angle).toFloat()
                c.drawBitmap(map, null, RectF(cx-w, cy-h, cx+w, cy+h), ink)
            }
        }
        stroke(0xff174c58.toInt(), 27f, 15f)
        stroke(0xffffcc59.toInt(), 26f, 0f)
        stroke(0xff57b331.toInt(), 15f, 0f)
        stroke(0xff213f24.toInt(), 4f, 0f)
        ink.colorFilter = null
        c.drawBitmap(map, null, RectF(x-w, y-h, x+w, y+h), ink)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        coast(c, art)
        val course = art["course" + values.getValue("course")]
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        fun sprite(b: Bitmap, x: Float, y: Float, h: Float) {
            val half = h * b.width / (2 * b.height)
            c.drawBitmap(b, null, RectF(x-half, y-h/2, x+half, y+h/2), ink)
        }

        // Transparent columns before and after the ink in each 16-pixel HUD digit.
        fun left(ch: Char) = when (ch) {
            '1' -> 3
            '6', '7', '9' -> 2
            else -> 1
        }
        fun right(ch: Char) = if (ch == '1' || ch == '5') 3 else 2
        fun digits(text: String, x: Float, y: Float, h: Float, gap: Float = 0f) {
            val step = h + gap
            val correction = (right(text.last()) - left(text.first())) * h / 32
            val start = x + correction - (text.length - 1) * step / 2
            text.forEachIndexed { i, ch -> sprite(art.getValue(ch.toString()), start + i*step, y, h) }
        }

        if (values.getValue("kind") == 5) {
            if (course != null) outline(c, course, 620f, 336f, 840f)
            val y = if (values.getValue("course") == 0) 823f else 513f
            sprite(art.getValue("balloon"), 628.5f, y, 407f)
            digits(values.getValue("balloons").toString(), 620f, y-8.5f, 144f)
            return
        }
        if (course != null) {
            val mirror = CourseRacers.mirrored(values)
            c.save()
            if (mirror) {
                c.translate(844f, 0f)
                c.scale(-1f, 1f)
            }
            outline(c, course, 422f, 432f, 690f)
            c.restore()
            CourseRacers.draw(c, art, values, course, mirror)
        }

        // The painted bodies span columns 1..40 in the 44-pixel sprites.
        val solo = values.getValue("racers") == 1
        fun balloon(key: String, x: Float, y: Float) {
            if (solo && key == "leaf") sprite(art.getValue("leafTail"), x, y+222f, 154f)
            sprite(art.getValue(key), x+330f/46, y, 330f)
        }
        if (!solo) {
            balloon("red", 1028f, 183f)
            // PLACE occupies columns [1,92) in the five adjacent glyphs.
            val scale = 51f / 28
            var x = 1028f - 46.5f * scale
            for (ch in "PLACE") {
                val b = art.getValue(ch.toString())
                sprite(b, x + b.width*scale/2, 115f, 51f)
                x += b.width * scale
            }
            digits(values.getValue("highlight").toString(), 1028f, 217f, 133f)
        }
        val lapY = if (solo) 281f else 538f
        balloon("blue", 952f, lapY)
        sprite(art.getValue("lap"), 952f+2.5f*63/12, lapY-49f+63f/24, 63f)
        digits("${values.getValue("current")}/${values.getValue("limit")}", 952f, lapY+49f, 66f, -4f)
        val fruitY = if (solo) 719f else 891f
        balloon("leaf", 1030f, fruitY)
        sprite(art.getValue("fruit"), 1030f+92f/52, fruitY-55f, 92f)
        digits(values.getValue("fruit").toString(), 1030f, fruitY+61f, 91f, -4f)
    }
}
