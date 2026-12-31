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
    fun prepare(rom: ByteBuffer, data: ByteBuffer, layout: JSONObject, art: MutableMap<String, Bitmap>,
                text: ByteBuffer = data): JSONObject {
        val pal = layout.has("englishBank")
        val table = layout.getInt("stars")
        val font = layout.getInt("font")
        val levels = layout.getInt("levelIndex")
        require(table in 0..text.limit() - 4 * STARS * 15)
        val result = JSONObject()
        var longest = 0f
        for (code in listOf(COLLECTED, MISSING)) glyph(data, font, code, art, pal)
        for (level in 4..36) {
            val course = rom.get(levels + level).toInt() and 255
            if (course !in 1..15) continue
            val names = JSONArray()
            repeat(STARS) { star ->
                val name = JSONArray()
                var at = target(text, table + 4 * ((course - 1) * STARS + star), if (pal) 25 else 2)
                while (true) {
                    val code = text.get(at++).toInt() and 255
                    if (code == END) break
                    require(name.length() < 64)
                    if (code != SPACE) glyph(data, font, code, art, pal)
                    name.put(code)
                }
                longest = maxOf(longest, width(name, art))
                names.put(name)
            }
            result.put(level.toString(), JSONObject().put("course", course).put("names", names))
        }
        return result.put("longest", longest.toDouble())
    }

    // Japanese courses and missions share an upright one-bit dialog atlas.
    // Prefix marks belong to the following kana and never advance on their own.
    internal fun kanaLine(data: ByteBuffer, start: Int): List<Int> {
        var at = start
        val codes = mutableListOf<Int>()
        while (true) {
            val code = data.get(at++).toInt() and 255
            if (code == END) return codes
            require(codes.size < 64)
            if (code == 240 || code == 241) {
                val base = data.get(at++).toInt() and 255
                require(base != SPACE && base < 240)
                codes.add(base + (code - 239) * 256)
            } else codes.add(code)
        }
    }

    fun prepareKana(rom: ByteBuffer, data: ByteBuffer, layout: JSONObject,
                    art: MutableMap<String, Bitmap>, profile: JSONObject) {
        val font = layout.getInt("font")
        val levels = layout.getInt("levelIndex")
        val courses = layout.getInt("table")
        val stars = layout.getInt("stars")
        val titles = JSONObject()
        val missions = JSONObject()
        var longest = 0f
        fun letter(code: Int, title: Boolean): String {
            if (code == SPACE) return " "
            // Private-use keys select a cartridge tile, never a system font.
            val id = if (title) (0xe000 + code).toChar().toString() else key(code)
            if (id in art) return id
            val base = target(data, font + 4 * (code and 255))
            val mark = if (code < 256) null else target(data, font + 4 * (239 + code / 256))
            val pixels = IntArray(14 * CELL)
            val ink = if (title) 0xfffff461.toInt() else -1
            for (y in 0 until CELL) for (x in 0..11) {
                val column = x * 8 / 12
                val row = if (y == 0) 0 else data.get(base + y - 1).toInt()
                val accent = if (mark != null && y < 3) data.get(mark + 6 + y).toInt() ushr 2 else 0
                if ((row or accent) and (128 ushr column) != 0) pixels[y * 14 + x + 1] = ink
            }
            require(pixels.any { it != 0 })
            art[id] = Bitmap.createBitmap(pixels, 14, CELL, Bitmap.Config.ARGB_8888)
            return id
        }
        letter(COLLECTED, false)
        letter(MISSING, false)
        for (level in 4..36) {
            val course = rom.get(levels + level).toInt() and 255
            if (course == 0 || course == 25) continue
            require(course in 1..24)
            val start = target(data, courses + 4 * (course - 1)) + 3
            val title = kanaLine(data, start).joinToString("") { letter(it, true) }
            require(title.isNotBlank())
            titles.put(level.toString(), title)
            if (course > 15) continue
            val names = JSONArray()
            repeat(STARS) { star ->
                val name = JSONArray()
                val pointer = stars + 4 * ((course - 1) * STARS + star)
                for (code in kanaLine(data, target(data, pointer))) {
                    letter(code, false)
                    name.put(code)
                }
                longest = maxOf(longest, width(name, art))
                names.put(name)
            }
            missions.put(level.toString(), JSONObject().put("course", course).put("names", names))
        }
        profile.put("courseNames", titles)
        profile.put("starNames", missions.put("longest", longest.toDouble()))
    }

    private fun target(data: ByteBuffer, at: Int, segment: Int = 2): Int {
        val pointer = data.getInt(at)
        require(pointer ushr 24 == segment && pointer and 0xffffff < data.limit())
        return pointer and 0xffffff
    }

    // The European atlas stores one bit per pixel. Both atlases use the same orientation.
    fun alpha(data: ByteBuffer, font: Int, code: Int, pal: Boolean): IntArray {
        val start = target(data, font + 4 * code)
        val bits = if (pal) 1 else 4
        require(start <= data.limit() - 16 * bits)
        return IntArray(128) { i ->
            val offset = i * bits
            val byte = data.get(start + offset / 8).toInt()
            val value = byte ushr (8 - bits - offset % 8)
            // The lowest of four bits is the opacity, the others are brightness.
            (value and 1) * 15
        }
    }

    /** Double the ink columns like the other title punctuation. Keep a pixel on
     * before and two after for the title's negative tracking and all 16 rows for alignment. */
    fun apostrophe(alpha: IntArray): IntArray {
        val ink = alpha.indices.filter { alpha[it] != 0 }
        val right = ink.min() / CELL
        val left = ink.max() / CELL
        val width = (left - right + 1) * 2 + 3
        return IntArray(width * CELL) { i ->
            val x = i % width
            if (x == 0 || x >= width - 2) 0
            else alpha[(left - (x - 1) / 2) * CELL + CELL - 1 - i / width]
        }
    }

    /** One letter without its empty columns. The atlas stores it turned a quarter. */
    private fun glyph(data: ByteBuffer, font: Int, code: Int, art: MutableMap<String, Bitmap>, pal: Boolean) {
        if (key(code) in art) return
        val samples = alpha(data, font, code, pal)
        val alpha = IntArray(8 * CELL)
        for (i in alpha.indices) {
            alpha[(CELL - 1 - i % CELL) * 8 + 7 - i / CELL] = 17 * samples[i]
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
        fun run(start: Float, bounds: PageInk?) {
            var x = start
            fun put(code: Int) {
                val step = advance(code, art) * unit
                if (code != SPACE) {
                    val center = x + step / 2
                    if (bounds == null) draw(key(code), center, row.getInt(2).toFloat(), h)
                    else bounds.centered(art.getValue(key(code)), center, h)
                }
                x += step
            }
            put(if (collected) COLLECTED else MISSING)
            x += WORD_GAP * unit
            for (i in 0 until name.length()) put(name.getInt(i))
        }
        val bounds = PageInk()
        run(0f, bounds)
        run(bounds.shift(row.getInt(1).toFloat()), null)
    }

    /** Keep the first of the eight coin slots fixed in both orientations. */
    fun coins(row: JSONArray, values: Map<String, Int>, draw: (String, Float, Float, Float) -> Unit) {
        val count = values.getValue("redCoins").coerceIn(0, 8)
        val step = row.getInt(4)
        for (i in 0 until count) {
            val along = (i - 3.5f) * step
            val down = row.optBoolean(5)
            draw("redCoin", row.getInt(1) + if (down) 0f else along, row.getInt(2) + if (down) along else 0f, row.getInt(3).toFloat())
        }
    }
}
