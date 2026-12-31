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

    private fun outline(c: Canvas, map: Bitmap, center: Float, y: Float, size: Float): Float {
        val scale = min(size / map.width, size / map.height)
        val w = map.width * scale / 2
        val h = map.height * scale / 2
        val x = PageInk.start(map,center,2*w)+w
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
        return x-center
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        coast(c, art)
        val course = art["course" + values.getValue("course")]
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        fun sprite(b: Bitmap, x: Float, y: Float, h: Float) {
            val half = h * b.width / (2 * b.height)
            c.drawCenteredImage(b,null,x,y-h/2,2*half,h,ink)
        }

        fun digits(text: String, x: Float, y: Float, h: Float, gap: Float = 0f) {
            val strip = PageStrip(c,ink)
            text.forEachIndexed { i, ch ->
                val tile = art.getValue(ch.toString())
                val w = h*tile.width/tile.height
                strip.tile(tile,i*(h+gap)-w/2,y-h/2,w,h)
            }
            strip.draw(x)
        }

        if (values.getValue("kind") == 5) {
            if (course != null) outline(c, course, 620f, 336f, 840f)
            val y = if (values.getValue("course") == 0) 823f else 513f
            sprite(art.getValue("balloon"), 620f, y, 407f)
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
            val shift = outline(c, course, 422f, 432f, 690f)
            c.restore()
            CourseRacers.draw(c, art, values, course, mirror, if (mirror) -shift else shift)
        }

        val solo = values.getValue("racers") == 1
        fun balloon(key: String, x: Float, y: Float) {
            if (solo && key == "leaf") sprite(art.getValue("leafTail"), x, y+222f, 154f)
            sprite(art.getValue(key), x, y, 330f)
        }
        if (!solo) {
            balloon("red", 1028f, 183f)
            val label = PageStrip(c,ink)
            val scale = 51f / 28
            var x = 0f
            for (ch in "PLACE") {
                val b = art.getValue(ch.toString())
                label.tile(b,x,89.5f,b.width*scale,51f)
                x += b.width * scale
            }
            label.draw(1028f)
            digits(values.getValue("highlight").toString(), 1028f, 217f, 133f)
        }
        val lapY = if (solo) 281f else 538f
        balloon("blue", 952f, lapY)
        sprite(art.getValue("lap"), 952f, lapY-49f+63f/24, 63f)
        digits("${values.getValue("current")}/${values.getValue("limit")}", 952f, lapY+49f, 66f, -4f)
        val fruitY = if (solo) 719f else 891f
        balloon("leaf", 1030f, fruitY)
        sprite(art.getValue("fruit"), 1030f, fruitY-55f, 92f)
        digits(values.getValue("fruit").toString(), 1030f, fruitY+61f, 91f, -4f)
    }

    /** What a second and a third red balloon turn the held one into. */
    fun pickups(c: Canvas, art: Map<String, Bitmap>) {
        coast(c, art)
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        val pointer = art.getValue("pointer")
        listOf("rocket", "homing", "volley").forEachIndexed { step, item ->
            val x = 218f + step*384f
            val high = 293f + step*45f
            val bottom = 575f - step*43f
            val side = 215f + step*25f
            val boxTop = 668f - step*43f
            val tail = art.getValue("redTail")
            val tailHeight = boxTop + 12f - bottom + 38f
            c.drawBitmap(tail, null, RectF(x-tailHeight*tail.width/tail.height/2, bottom-38f,
                x+tailHeight*tail.width/tail.height/2, boxTop+12f), ink)
            val balloon = art.getValue("red")
            c.drawCenteredImage(balloon, null, x, bottom-high, high*balloon.width/balloon.height, high, ink)
            val number = art.getValue((step+1).toString())
            c.drawCenteredImage(number, null, x, bottom-high*.42f-54f, 108f*number.width/number.height, 108f, ink)
            c.drawCenteredImage(art.getValue(item), null, x, boxTop, side, side, ink)
            if (step < 2) {
                val middle = x + 192f + 6f
                val y = boxTop + side/2 - 18f
                c.save()
                c.rotate(90f, middle, y)
                c.drawBitmap(pointer, null, RectF(middle-33f, y-65f, middle+33f, y+65f), ink)
                c.restore()
            }
        }
    }
}
