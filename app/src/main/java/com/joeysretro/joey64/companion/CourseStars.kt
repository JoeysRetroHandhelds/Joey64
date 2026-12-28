package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer
import org.json.JSONArray
import org.json.JSONObject

/**
 * The chosen star's name under the course name, as the game's pause screen writes it (its small font, a filled star once
 * it is collected), and the red coins collected so far. Names stay codes of the game's own font: no table of letters here.
 */
internal object CourseStars {
    private const val STARS = 6
    private const val SPACE = 158
    private const val END = 255
    private const val COLLECTED = 250
    private const val MISSING = 253
    private const val CELL = 16
    private const val WORD_GAP = 5f
    private const val LETTER_GAP = 1.1f

    private fun key(code: Int) = "@star/$code"

    /** The star names of the main courses by level number, their pictures, and the width of the longest. */
    fun prepare(rom: ByteBuffer, data: ByteBuffer, layout: JSONObject, art: MutableMap<String, Bitmap>): JSONObject {
        val table = layout.getInt("stars")
        val font = layout.getInt("font")
        val levels = layout.getInt("levelIndex")
        require(table in 0..data.limit() - 4 * STARS * 15)
        val result = JSONObject()
        var longest = 0f
        for (code in listOf(COLLECTED, MISSING)) glyph(data, font, code, art)
        for (level in 4..36) {
            val course = rom.get(levels + level).toInt() and 255
            if (course !in 1..15) continue
            val names = JSONArray()
            repeat(STARS) { star ->
                val name = JSONArray()
                var at = target(data, table + 4 * ((course - 1) * STARS + star))
                while (true) {
                    val code = data.get(at++).toInt() and 255
                    if (code == END) break
                    require(name.length() < 64)
                    if (code != SPACE) glyph(data, font, code, art)
                    name.put(code)
                }
                longest = maxOf(longest, width(name, art))
                names.put(name)
            }
            result.put(level.toString(), JSONObject().put("course", course).put("names", names))
        }
        return result.put("longest", longest.toDouble())
    }

    private fun target(data: ByteBuffer, at: Int): Int {
        val pointer = data.getInt(at)
        require(pointer ushr 24 == 2 && pointer and 0xffffff < data.limit())
        return pointer and 0xffffff
    }

    /** One letter without its empty columns. The atlas stores it turned a quarter. */
    private fun glyph(data: ByteBuffer, font: Int, code: Int, art: MutableMap<String, Bitmap>) {
        if (key(code) in art) return
        val start = target(data, font + 4 * code)
        require(start <= data.limit() - 64)
        val alpha = IntArray(8 * CELL)
        for (i in alpha.indices) {
            val pair = data.get(start + i / 2).toInt()
            alpha[(CELL - 1 - i % CELL) * 8 + 7 - i / CELL] = 17 * (pair ushr (if (i % 2 == 0) 4 else 0) and 15)
        }
        val inked = (0 until 8).filter { x -> (0 until CELL).any { alpha[it * 8 + x] > 0 } }
        val left = inked.min()
        val w = inked.max() - left + 1
        // A clear rim keeps the edge smooth when the letter is enlarged.
        val pixels = IntArray((w + 2) * CELL) { i ->
            val x = i % (w + 2) - 1
            Color.argb(if (x in 0 until w) alpha[i / (w + 2) * 8 + left + x] else 0, 255, 255, 255)
        }
        art[key(code)] = Bitmap.createBitmap(pixels, w + 2, CELL, Bitmap.Config.ARGB_8888)
    }

    private fun advance(code: Int, art: Map<String, Bitmap>) =
        if (code == SPACE) WORD_GAP else art.getValue(key(code)).width - 2 + LETTER_GAP

    private fun width(name: JSONArray, art: Map<String, Bitmap>): Float {
        val star = advance(COLLECTED, art) + WORD_GAP
        return star + (0 until name.length()).sumOf { advance(name.getInt(it), art).toDouble() }.toFloat()
    }

    /** One size for all names, set by the longest, so the line doesn't change its size from star to star. */
    fun name(row: JSONArray, spec: JSONObject, values: Map<String, Int>, art: Map<String, Bitmap>,
             draw: (String, Float, Float, Float) -> Unit) {
        val stars = spec.optJSONObject("starNames") ?: return
        val course = stars.optJSONObject(values.getValue("level").toString()) ?: return
        val star = values.getValue("star")
        if (star !in 1..STARS) return
        val name = course.getJSONArray("names").getJSONArray(star - 1)
        val h = minOf(row.getInt(3).toFloat(), row.getInt(4) * CELL / stars.getDouble("longest").toFloat())
        val unit = h / CELL
        val collected = values.getValue("slot" + (course.getInt("course") - 1)) ushr (star - 1) and 1 == 1
        var x = row.getInt(1) - width(name, art) * unit / 2
        fun put(code: Int) {
            val step = advance(code, art) * unit
            if (code != SPACE) draw(key(code), x + step / 2, row.getInt(2).toFloat(), h)
            x += step
        }
        put(if (collected) COLLECTED else MISSING)
        x += WORD_GAP * unit
        for (i in 0 until name.length()) put(name.getInt(i))
    }

    /** One picture for each red coin collected, in the middle of the place for all eight. */
    fun coins(row: JSONArray, values: Map<String, Int>, draw: (String, Float, Float, Float) -> Unit) {
        val count = values.getValue("redCoins").coerceIn(0, 8)
        val step = row.getInt(4)
        for (i in 0 until count) {
            val along = (i - (count - 1) / 2f) * step
            val down = row.optBoolean(5)
            draw("redCoin", row.getInt(1) + if (down) 0f else along, row.getInt(2) + if (down) along else 0f, row.getInt(3).toFloat())
        }
    }
}
