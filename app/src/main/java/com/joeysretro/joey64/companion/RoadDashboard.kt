package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

/** Windshield and instrument cluster. The profile places the game's sign lettering and live digits. */
internal object RoadDashboard {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        scene(c, art, values.isNotEmpty(), values["@versus"] == 1)

    fun background(c: Canvas, art: Map<String, Bitmap>) {
        scene(c, art, false)
        c.drawColor(0x44000000)
    }

    private fun scene(c: Canvas, art: Map<String, Bitmap>, racing: Boolean, twoPlayers: Boolean = false) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun photo(key: String, x: Int, y: Int, w: Int, h: Int) {
            c.drawBitmap(art.getValue(key), null,
                RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), ink)
        }
        fun band(top: Int, bottom: Int, a: Int, b: Int) {
            ink.shader = LinearGradient(0f, top.toFloat(), 0f, bottom.toFloat(),
                a, b, Shader.TileMode.CLAMP)
            c.drawRect(-342f, top.toFloat(), 1582f, bottom.toFloat(), ink)
            ink.shader = null
        }
        fun road(x: Int, y: Int, u: Int, v: Int, color: Int) {
            val path = Path().apply {
                moveTo(620f - x, y.toFloat())
                lineTo(620f + x, y.toFloat())
                lineTo(620f + u, v.toFloat())
                lineTo(620f - u, v.toFloat())
                close()
            }
            ink.color = color
            c.drawPath(path, ink)
        }
        band(0, 420, 0xff197ac0.toInt(), 0xfff4f2ce.toInt())
        band(420, 615, 0xff92873e.toInt(), 0xff51401c.toInt())
        for (side in 0..1) {
            c.save()
            if (side == 1) {
                c.translate(1240f, 0f)
                c.scale(-1f, 1f)
            }
            val crest = 257f - side * 39f
            c.clipPath(Path().apply {
                moveTo(-350f, crest + 84)
                cubicTo(-220f, crest + 62, -135f, crest - 3, 0f, crest)
                cubicTo(245f, crest + 4, 295f, 354f, 625f, 416f)
                lineTo(625f, 632f)
                lineTo(-350f, 632f)
                close()
            })
            photo("slope", 0, 240 - side * 39, 625, 390 + side * 39)
            c.scale(-1f, 1f)
            photo("slope", 0, 240 - side * 39, 625, 390 + side * 39)
            c.restore()
        }
        road(21, 412, 624, 636, 0xffdbcb9e.toInt())
        road(18, 412, 533, 636, 0xff39383c.toInt())
        road(17, 412, 492, 636, 0xfff9f7df.toInt())
        road(16, 412, 474, 636, 0xff47464a.toInt())
        road(1, 415, 3, 430, 0xffffcd4b.toInt())
        road(4, 443, 8, 478, 0xffffcd4b.toInt())
        road(11, 510, 24, 598, 0xffffcd4b.toInt())

        if (racing) {
            for (side in 0..1) {
                val x = 180f + side * 848f
                ink.color = 0xff363a39.toInt()
                c.drawRect(x, 172f, x + 32, 615f, ink)
                ink.color = 0xffb7b9b8.toInt()
                c.drawRect(x + 4, 172f, x + 17, 615f, ink)
            }
            fun sign(inset: Float, color: Int) {
                ink.color = color
                val r = 32f - inset
                c.drawRoundRect(109f + inset, 46f + inset, 1131f - inset, 246f - inset, r, r, ink)
            }
            sign(0f, 0xff183335.toInt())
            sign(5f, 0xfff5f6eb.toInt())
            sign(14f, 0xff08613c.toInt())
            photo("shield", 528, 255, 184, 138)
        }

        for (offset in -1..1) photo("dash", offset * 1240, 631, 1240, 449)
        band(615, 631, 0xff08080a.toInt(), 0xff929293.toInt())
        photo("gauge", 19, 677, 495, 277)
        photo("gauge", 725, 677, 495, 277)
        if (racing && !twoPlayers) photo("gear", 550, 705, 140, 215)
    }
}
