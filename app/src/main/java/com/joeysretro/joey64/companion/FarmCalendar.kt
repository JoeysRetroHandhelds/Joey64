package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** One sheet per farm day. Empty pegs preserve the order of the nine bag slots. */
internal object FarmCalendar {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(l: Int, t: Int, r: Int, b: Int, color: Long, radius: Float = 0f) {
            ink.color = color.toInt()
            c.drawRoundRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), radius, radius, ink)
        }
        fun dot(x: Int, y: Int, size: Int, color: Long) {
            ink.color = color.toInt()
            c.drawCircle(x.toFloat(), y.toFloat(), size.toFloat(), ink)
        }
        fun image(key: String, x: Float, y: Float, h: Float) {
            val b = art[key] ?: return
            val half = h * b.width / (2 * b.height)
            ink.color = -1
            c.drawCenteredImage(b,null,x,y-h/2,2*half,h,ink)
        }
        fun line(text: String, x: Float, y: Float, h: Float, gap: Float = h/9) {
            fun width(ch: Char): Float {
                val b = art[ch.toString()] ?: return h * .25f
                return h * b.width / b.height
            }
            val row = PageStrip(c,ink)
            var left = 0f
            var colon: Float? = null
            for (ch in text) {
                val w = width(ch)
                if (ch == ':') colon = left+w/2
                else row.tile(art.getValue(ch.toString()),left,y-h/2,w,h)
                left += w+gap
            }
            colon?.let {
                val mid = (it+row.shift(x)).toInt()
                for (dy in intArrayOf(-13,13)) dot(mid,y.toInt()+dy,6,0xff562e1d)
            }
            ink.color = -1
            row.draw(x)
        }
        fun plank(top: Int, bottom: Int) {
            box(28, top, 1212, bottom, 0xff59301a, 19f)
            box(36, top+7, 1204, bottom-13, 0xffc57233, 14f)
            box(43, top+9, 1197, top+19, 0xffffbc60, 5f)
            box(44, bottom-27, 1196, bottom-15, 0xff91401d, 5f)
        }

        image("bg", 620f, 540f, 1446f)
        box(-360, 0, 1600, 1080, 0x402d190f)
        plank(39, 179)
        box(78, 116, 1182, 806, 0x73391d14, 18f)
        for (i in 2 downTo 0) {
            val off = 12*i
            box(78, 94+off, 1162, 764+off, 0xff784126, 15f)
            box(83, 98+off, 1157, 759+off, if (i==0) 0xffffefd1 else 0xffeac38c, 12f)
        }
        for (x in 125..1115 step 90) {
            dot(x, 130, 15, 0xff6e321b)
            box(x-10, 24, x+10, 134, 0xff483321, 10f)
            box(x-7, 27, x+6, 130, 0xffd1ad69, 7f)
            box(x-5, 31, x, 122, 0xfffff1b4, 3f)
        }

        // Calendar photograph and tear-off date.
        box(115, 168, 661, 580, 0xff9e5c32, 4f)
        image("field", 388f, 374f, 402f)
        image("logo", 388f, 340f, 248f)
        image("season" + values.getValue("season"), 910f, 230f, 115f)
        line(values.getValue("day").toString(), 910f, 382f, 148f)
        image("weekday" + values.getValue("weekday"), 910f, 526f, 102f)

        box(114, 600, 1126, 605, 0xffd49457)
        val hour = values.getValue("hour").toString().padStart(2,'0')
        val minute = values.getValue("minute").toString().padStart(2,'0')
        line("$hour:$minute", 279f, 680f, 86f)
        box(440, 628, 444, 732, 0xffd49457)
        box(796, 628, 800, 732, 0xffd49457)
        box(470, 624, 770, 730, 0xff76412b, 13f)
        line("STAMINA", 620f, 656f, 34f, 5f)
        box(487, 687, 753, 714, 0xff301f16, 6f)
        val filled = (258 * values.getValue("stamina") / values.getValue("maximum").coerceAtLeast(1)).coerceIn(0,258)
        if (filled > 0) box(491, 691, 491+filled, 710, if (filled<52) 0xffff865d else 0xffaade58, 3f)
        line(values.getValue("gold").toString()+"G", 963f, 680f, 63f, 6f)

        plank(817, 964)
        repeat(9) { i ->
            val x = 120 + 125*i
            dot(x+3, 872, 21, 0xff68381c)
            dot(x, 864, 19, 0xfff7bd6c)
            dot(x-3, 861, 13, 0xffaf5f29)
            val item = values.getValue("tool$i")
            if (item != 0) {
                box(x-4, 872, x+4, 946, 0xff573425, 4f)
                image("tool$item", x.toFloat(), 962f, 122f)
            }
        }
    }
}
