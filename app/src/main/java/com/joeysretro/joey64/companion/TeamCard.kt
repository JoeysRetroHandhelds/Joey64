package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import java.nio.ByteBuffer
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pokemon Stadium 2: the kinds of move that hit the Pokemon on the team screen's card hardest, worked out from the
 * cartridge's own table of types and each species' own two.
 */
internal object TeamCard {
    private const val SPECIES = 251
    private const val RECORD = 22
    private const val TYPES = 6 // within a species' record
    private const val PLAIN = 10
    private const val CENTRE = 597f
    private const val FIRST = 288f

    /** For each species, the types at twice or four times and how often, strongest first, then in the game's order. */
    fun prepare(rom: ByteBuffer, spec: JSONObject) {
        val layout = spec.optJSONObject("weaknesses") ?: return
        fun byte(at: Int) = rom.get(at).toInt() and 255
        val chart = HashMap<Int, Int>()
        var at = layout.getString("chart").toInt(16)
        while (byte(at) != 255) {
            require(chart.size < 128)
            chart[byte(at) shl 8 or byte(at + 1)] = byte(at + 2)
            at += 3
        }
        val ids = layout.getJSONArray("types")
        val types = linkedMapOf<Int, String>()
        at = layout.getString("names").toInt(16)
        for (i in 0 until ids.length()) {
            val word = StringBuilder()
            while (byte(at) != 0) {
                require(word.length < 12)
                word.append(byte(at++).toChar())
            }
            at++
            types[ids.getInt(i)] = word.toString()
        }
        val book = JSONObject()
        val records = layout.getString("species").toInt(16)
        for (kind in 1..SPECIES) {
            val own = setOf(byte(records + RECORD * (kind - 1) + TYPES), byte(records + RECORD * (kind - 1) + TYPES + 1))
            require(types.keys.containsAll(own))
            val rows = types.mapNotNull { (type, name) ->
                val times = own.fold(1) { n, it -> n * (chart[type shl 8 or it] ?: PLAIN) } / if (own.size == 2) PLAIN else 1
                if (times >= 2 * PLAIN) name to times / PLAIN else null
            }.sortedByDescending { it.second }
            book.put(kind.toString(), JSONArray().apply { rows.forEach { put(it.first).put(it.second) } })
        }
        spec.put("weakBook", book)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, spec: JSONObject, values: Map<String, Int>) {
        val kind = values.getValue("cardSpecies")
        val rows = spec.getJSONObject("weakBook").getJSONArray(kind.toString())
        val name = spec.getJSONArray("captions").getJSONObject(0).getJSONObject("decoded").getString(kind.toString())
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        field(c, art, ink)

        fun image(key: String, x: Float, y: Float, tall: Float, wide: Float) {
            val b = art.getValue(key)
            val box = seen(b)
            val h = minOf(tall, wide * box.height() / box.width())
            val w = h * box.width() / box.height()
            c.drawBitmap(b, box, RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2), ink)
        }
        /** [h] is a capital's height, less where [limit] is too narrow. */
        fun text(s: String, x: Float, y: Float, h: Float, limit: Float, color: String) {
            val boxes = s.map { if (it == ' ') null else seen(art.getValue(it.toString())) }
            val tall = seen(art.getValue("E")).let { it.height() to it.bottom }
            val columns = boxes.sumOf { it?.width() ?: 7 } + s.length - 1
            val dot = minOf(h / tall.first, limit / columns)
            fun line(dx: Float, dy: Float, tint: String) {
                ink.colorFilter = PorterDuffColorFilter(Color.parseColor(tint), PorterDuff.Mode.MULTIPLY)
                var left = x - columns * dot / 2 + dx
                val base = y + tall.first * dot / 2 + dy
                s.forEachIndexed { i, ch ->
                    boxes[i]?.let {
                        val low = base + (it.bottom - tall.second) * dot
                        c.drawBitmap(art.getValue(ch.toString()), it, RectF(left, low - it.height() * dot, left + it.width() * dot, low), ink)
                    }
                    left += ((boxes[i]?.width() ?: 7) + 1) * dot
                }
                ink.colorFilter = null
            }
            for ((dx, dy) in listOf(-1f to 3f, 9f to 3f, 4f to 12f, 4f to -1f, 8f to 11f, 0f to 11f)) line(dx, dy, "#10122e")
            line(0f, 0f, color)
        }

        text(name, 620f, 130f, 104f, 1066f, "#ffffff")
        image("face${kind - 1}", 272f, 595f, 478f, 440f)
        val count = rows.length() / 2
        val step = if (count < 2) 0f else minOf(231f, 690f / (count - 1))
        val first = maxOf(FIRST, CENTRE - (count - 1) / 2f * step)
        for (i in 0 until count) {
            val y = first + i * step
            image("arrow3", 554f, y, 82f, 82f)
            text(rows.getString(2 * i), 818f, y, 62f, 421f, "#fffcec")
            text("${rows.getInt(2 * i + 1)}X", 1133f, y, 76f, 173f, "#ffff67")
        }
    }

    /** The stadium field, dimmed for the words on it. */
    private fun field(c: Canvas, art: Map<String, Bitmap>, ink: Paint) {
        val edges = c.clipBounds
        val grass = art.getValue("grass")
        val side = 1240f / 7
        val down = side * grass.height / grass.width
        var y = 524f
        while (y < 1080f) {
            for (i in Math.floorDiv(edges.left, side.toInt()) - 1..edges.right / side.toInt() + 1)
                c.drawBitmap(grass, null, RectF(i * side, y, (i + 1) * side + 1, y + down + 1), ink)
            y += down
        }
        for (half in -1..2) {
            // Each side goes on as its own mirror image.
            val key = if (half == -1 || half == 0) "west" else "east"
            val at = half * 620f
            c.save()
            if (half == -1 || half == 2) c.scale(-1f, 1f, at + 310f, 0f)
            c.drawBitmap(art.getValue(key), null, RectF(at, 0f, at + 621f, 524f), ink)
            c.restore()
        }
        c.drawColor(0x6b000000)
    }

    /** The part of a picture that can be seen. */
    private fun seen(b: Bitmap): Rect {
        val pixels = IntArray(b.width * b.height)
        b.getPixels(pixels, 0, b.width, 0, 0, b.width, b.height)
        var (left, top) = b.width to b.height
        var (right, bottom) = 0 to 0
        for (i in pixels.indices) if (pixels[i] ushr 24 > 64) {
            val x = i % b.width
            val y = i / b.width
            if (x < left) left = x
            if (y < top) top = y
            if (x >= right) right = x + 1
            if (y >= bottom) bottom = y + 1
        }
        return Rect(left, top, right, bottom)
    }
}
