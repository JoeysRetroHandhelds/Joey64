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
        if (values.getValue("kind") == 5) {
            if (course != null) outline(c, course, 620f, 336f, 840f)
            return
        }
        if (course != null) outline(c, course, 422f, 432f, 690f)
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        fun balloon(key: String, x: Float, y: Float) {
            if (values.getValue("racers") == 1 && key == "leaf") c.drawBitmap(art.getValue(key+"Tail"), null, RectF(x-43f, y+146f, x+43f, y+300f), ink)
            c.drawBitmap(art.getValue(key), null, RectF(x-158f, y-164f, x+158f, y+166f), ink)
        }
        if (values.getValue("racers") > 1) {
            balloon("leaf", 1030f, 890f)
            balloon("blue", 952f, 537f)
            balloon("red", 1028f, 182f)
        } else {
            balloon("leaf", 1030f, 718f)
            balloon("blue", 952f, 280f)
        }
    }
}
