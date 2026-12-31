package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONObject

/** Render the mission's currently disclosed objectives under the Rebel projection. */
internal object RebelBriefing {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, spec: JSONObject) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun rect(x: Float, y: Float, w: Float, h: Float, color: Long) {
            pen.color = color.toInt()
            c.drawRect(x, y, x+w, y+h, pen)
        }
        fun ellipse(rx: Float, ry: Float, color: Long) {
            pen.color = color.toInt()
            c.drawOval(620f-rx, 481f-ry, 620f+rx, 481f+ry, pen)
        }
        fun image(key: String, x: Float, y: Float, h: Float, alpha: Int = 255) {
            val pic = art.getValue(key)
            val half = h*pic.width/pic.height/2
            pen.alpha = alpha
            c.drawCenteredImage(pic,null,x,y-h/2,2*half,h,pen)
        }
        // The 8-pixel atlas cells include a variable right bearing.
        fun ink(ch: Char) = when (ch) {
            '\'' -> 2
            'I', 'J', '-', ',' -> 3
            'Z', '1', '7', ' ' -> 4
            'K', 'O', 'P', 'Q' -> 6
            'M', 'W' -> 7
            else -> 5
        }
        fun units(text: String) = text.sumOf { ink(it) } + (text.length-1)*1.7f
        fun label(text: String, x: Float, y: Float, maxHeight: Float, limit: Float) {
            if (text.isEmpty() || text.any { it != ' ' && it.toString() !in art }) return
            val strip = PageStrip(c,pen)
            if (text.first().code in 0xe000..0xe387) {
                val side = minOf(maxHeight, limit/text.length)
                text.forEachIndexed { i, glyph ->
                    strip.tile(art.getValue(glyph.toString()),i*side,y-side/2,side,side)
                }
                strip.draw(x)
                return
            }
            val scale = minOf(limit/units(text), maxHeight/12)
            var left = 0f
            for (ch in text) {
                if (ch != ' ') strip.tile(art.getValue(ch.toString()),left,y-6*scale,8*scale,12*scale)
                left += (ink(ch)+1.7f)*scale
            }
            strip.draw(x)
        }
        pen.shader = LinearGradient(0f, 0f, 0f, 950f, 0xff030712.toInt(), 0xff132534.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(-340f, 0f, 1580f, 1080f, pen)
        pen.shader = null
        ellipse(332f, 58f, 0xff050913)
        ellipse(328f, 47f, 0xff537582)
        ellipse(321f, 44f, 0xff172837)
        ellipse(262f, 33f, 0xff62c0c9)
        ellipse(255f, 30f, 0xff060914)
        ellipse(195f, 21f, 0xff7a2030)
        ellipse(143f, 14f, 0xffff695c)
        for (j in 0..12) {
            val y = 375f+j*8f
            val radius = 106f+j*5f
            rect(620f-radius, y, 2*radius, 4f, 0x40fe4949)
        }
        image("rebel", 620f, 283f, 355f)
        for (y in 108..458 step 7) rect(440f, y.toFloat(), 360f, 2f, 0x45080f21)
        PageCaptions.value(spec, 0, values)?.let { label(it, 620f, 62f, 66f, 1140f) }

        fun gauge(x: Float, key: String, value: String, count: Int) {
            if (key == "wing") image(key, x, 227f, 156f)
            else image(key, x, 227f+3.5f*176/64, 176f)
            label(count.toString(), x, 363f, 109f, 194f)
            label(value, x, 444f, 39f, 220f)
        }
        gauge(162f, "wing", "LIVES", values.getValue("lives"))
        if (PageRows.hasPlace(spec, values)) gauge(1078f, "torp", "AMMO", values.getValue("ammo"))

        val goals = (0 until minOf(4, values.getValue("goals"))).mapNotNull { i ->
            if (values.getValue("hidden") and (1 shl i) != 0) return@mapNotNull null
            // The Japanese cartridge already carries this goal in table 3.
            val live = i == 2 && values.getValue("mission") == 18 &&
                spec.getJSONArray("captions").optJSONObject(5)?.has("live") == true
            val table = if (live) 5 else 1+i
            PageCaptions.value(spec, table, values)
        }
        if (goals.isEmpty()) return
        val heading = 592f + (4-goals.size)*34f
        rect(58f, heading-1, 1124f, 3f, 0xff588595)
        rect(391f, heading-28, 458f, 56f, 0xff0c1826)
        label("MISSION GOALS", 620f, heading, 54f, 420f)
        val lines = goals.map { text ->
            val split = text.indices.filter { text[it]==' ' }.minByOrNull { kotlin.math.abs(it-text.length/2) }
            if (units(text) <= 211 || split == null) listOf(text)
            else listOf(text.take(split), text.drop(split+1))
        }
        val spacing = minOf(162f, (1050f-heading-36f)/goals.size)
        val height = minOf(if (goals.size == 1) 76f else 64f, spacing*.44f,
            1140f*12/lines.flatten().maxOf { units(it) })
        lines.forEachIndexed { i, row ->
            val y = heading+38f + spacing*(i+.5f) + if (goals.size == 1) 20f else 0f
            if (i > 0) rect(260f, y-spacing/2, 720f, 2f, 0x60588091)
            row.forEachIndexed { n, line -> label(line, 620f, y+(n-(row.size-1)/2f)*height*1.04f, height, 1140f) }
        }
    }
}
