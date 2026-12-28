package com.joeysretro.joey64.companion

import android.graphics.*

/** The green power-check display from the intro. Sprite and number banks come from the cartridge. */
internal object HeroCheck {
    private fun sprite(c: Canvas, art: Map<String, Bitmap>, ink: Paint, key: String, x: Float, y: Float, h: Float) {
        val pic = art.getValue(key)
        val half = h*pic.width/pic.height/2
        c.drawBitmap(pic, null, RectF(x-half, y-h/2, x+half, y+h/2), ink)
    }

    fun background(c: Canvas, art: Map<String, Bitmap>) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        sprite(c, art, ink, "flare", 620f, 540f, maxOf(1080f, c.clipBounds.width()*.75f))
        sprite(c, art, ink, "craft2", 193f, 222f, 410f)
        sprite(c, art, ink, "craft1", 1052f, 228f, 416f)
        sprite(c, art, ink, "craft0", 207f, 799f, 402f)
        sprite(c, art, ink, "craft3", 985f, 851f, 424f)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(x: Float, y: Float, w: Float, h: Float, color: Long) {
            ink.color = color.toInt()
            c.drawRect(x, y, x+w, y+h, ink)
        }
        fun pic(k: String, x: Float, y: Float, h: Float, alpha: Int = 255) {
            ink.alpha = alpha
            sprite(c, art, ink, k, x, y, h)
        }
        fun digits(value: Int, count: Int, x: Float, y: Float, h: Float) {
            val text = value.toString().padStart(count, '0')
            fun bearing(ch: Char) = when (ch) {
                '1' -> 4
                '0', '7' -> 1
                else -> 0
            }
            val offset = (bearing(text.first()) - if (text.last() == '1') 2 else 0)*h/32
            text.forEachIndexed { i, ch ->
                pic(ch.toString(), x-offset+(i-(text.length-1)/2f)*h*1.02f, y, h)
            }
        }
        val mint = 0xff18e99a
        val edge = 0xff008a67
        box(-340f, 0f, 1920f, 1080f, 0xff021916)
        for (i in -340..1580 step 48) box(i.toFloat(), 0f, 2f, 1080f, 0xff04392e)
        for (i in 0..1080 step 48) box(-340f, i.toFloat(), 1920f, 2f, 0xff04392e)
        fun frame(x: Float, y: Float, w: Float, h: Float) {
            box(x, y, w, h, edge)
            box(x+4, y+4, w-8, h-8, 0xff00100e)
            for (dx in listOf(x, x+w-46)) {
                box(dx, y, 46f, 6f, mint)
                box(dx, y+h-6, 46f, 6f, mint)
            }
        }
        frame(44f, 44f, 493f, 514f)
        for (i in 1..9) {
            box(44f+i*49.3f, 50f, 2f, 502f, 0xff09583e)
            box(50f, 44f+i*51.4f, 481f, 2f, 0xff09583e)
        }
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = 4f
        ink.color = 0xff15ce80.toInt()
        for (radius in listOf(124f, 205f)) c.drawOval(290f-radius, 301f-radius, 290f+radius, 301f+radius, ink)
        ink.style = Paint.Style.FILL
        pic("craft2", 287f, 294f, 369f)
        for (i in 54..548 step 7) box(49f, i.toFloat(), 483f, 2f, 0x3519f698)
        frame(563f, 44f, 633f, 514f)
        digits(values.getValue("tens")*10, 5, 880f, 170f, 106f)
        box(597f, 295f, 565f, 3f, edge)
        val count = values.getValue("capacity")
        val size = minOf(112f, 533f/count)
        for (i in 0 until count) pic("hp", 880f+(i-(count-1)/2f)*size, 427f, size,
            if (i < values.getValue("hp")) 255 else 62)
        frame(44f, 586f, 1152f, 450f)
        for (i in 1..2) box(42f+384*i, 622f, 4f, 378f, edge)
        fun gauge(x: Float, icon: String, value: Int, places: Int) {
            pic(icon, x, 727f, 188f)
            digits(value, places, x, 935f, 96f)
        }
        gauge(236f, "gem", values.getValue("gems"), 2)
        gauge(620f, "bomb", values.getValue("bombs")+1, 1)
        gauge(1004f, "fire", values.getValue("fire")+1, 1)
    }
}
