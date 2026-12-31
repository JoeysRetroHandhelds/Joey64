package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import java.nio.ByteBuffer
import java.util.zip.Inflater
import org.json.JSONArray
import org.json.JSONObject

/**
 * Killer Instinct Gold: a fighter's moves as the cartridge lists them for its training mode, in the same parts and
 * order, with the game's own letters and arrows. The arrows are for a fighter who faces right, as in the game.
 */
internal object MoveBook {
    private const val FIGHTERS = 10
    private const val PARTS = 5
    private const val BUTTONS = 16
    private const val MOTIONS = 27
    private const val INK = "move/"
    private const val LONGER = 0xef // the next step's motion is from the table's second part
    private val ARROWS = mapOf(0x82 to '→', 0x83 to '↘', 0x84 to '↓', 0x85 to '↙', 0x86 to '←')

    fun prepare(rom: ByteBuffer, spec: JSONObject) {
        val layout = spec.optJSONObject("moveBook") ?: return
        val text = ByteArray(layout.getInt("size"))
        val packed = ByteArray(layout.getInt("length"))
        rom.duplicate().apply { position(layout.getString("offset").toInt(16)) }.get(packed)
        val inflater = Inflater(true)
        try {
            inflater.setInput(packed)
            var n = 0
            while (n < text.size) n += inflater.inflate(text, n, text.size - n).also { require(it > 0) }
        } finally {
            inflater.end()
        }
        val words = ByteBuffer.wrap(text)
        val base = layout.getString("base").toLong(16).toInt()
        fun byte(at: Int) = text[at].toInt() and 255
        fun pointer(at: Int) = (words.getInt(at) - base).also { require(it in text.indices) }
        fun string(from: Int): String {
            val out = StringBuilder()
            var at = from
            while (byte(at) != 0) {
                require(out.length < 48)
                // Sounds and pauses sit between the letters as bytes below a space.
                ARROWS[byte(at)]?.let(out::append) ?: if (byte(at) in 32..126) out.append(byte(at).toChar()) else Unit
                at++
            }
            return out.toString()
        }
        fun table(name: String, count: Int) = layout.getString(name).toInt(16).let { at -> List(count) { pointer(at + 4 * it) } }
        // Each entry of the two tables opens with a byte that isn't lettering.
        val motions = table("motions", MOTIONS).map { string(it + 1).trim() }
        val buttons = table("buttons", BUTTONS).map(::string)
        fun move(from: Int): JSONArray {
            val keys = StringBuilder()
            var at = from
            while (byte(at) != 255) {
                require(at - from < 12)
                var code = byte(at++)
                var second = 0
                if (code == LONGER) {
                    code = byte(at++)
                    second = 16
                }
                val motion = motions[(code and 15) + second]
                for (part in listOf(motion, buttons[code shr 4])) if (part.isNotBlank()) {
                    if (keys.isNotEmpty()) keys.append("  ")
                    keys.append(part)
                }
            }
            at++
            val name = StringBuilder()
            while (byte(at) >= 32) {
                require(name.length < 32)
                name.append(byte(at++).toChar())
            }
            require(keys.isNotBlank() && name.isNotEmpty())
            return JSONArray().put(name.toString()).put(keys.toString())
        }
        val book = JSONObject()
        table("lists", FIGHTERS).forEachIndexed { i, start ->
            val list = JSONArray()
            var at = start
            while (byte(at) != 0) {
                require(byte(at) <= PARTS && byte(at + 1) in 1..16 && list.length() < 8)
                val count = byte(at + 1)
                list.put(JSONArray().put(byte(at)).put(JSONArray().apply {
                    for (k in 1..count) put(move(pointer(at + 4 * k)))
                }))
                at += 4 + 4 * count
            }
            require(list.length() > 0)
            book.put("${i + 1}", list)
        }
        spec.put("moveLists", book)
        spec.put("moveParts", JSONArray(table("parts", PARTS).map(::string)))
    }

    /** The two arrows the game draws as the mirror images of others. */
    fun mirror(art: MutableMap<String, Bitmap>) {
        for ((from, to) in listOf("→" to "←", "↘" to "↙")) {
            val image = art.getValue(INK + from)
            val w = image.width
            val pixels = IntArray(w * image.height)
            image.getPixels(pixels, 0, w, 0, 0, w, image.height)
            for (y in 0 until image.height) pixels.reverse(y * w, y * w + w)
            art[INK + to] = Bitmap.createBitmap(pixels, w, image.height, Bitmap.Config.ARGB_8888)
        }
    }

    /** The fighters people play: both where the picture is wide enough, else the first player's. Two players with the
     * same fighter read one list. The low bit of the game's flag is set for the computer; training sets the top one
     * while it shows a move. */
    fun fighters(values: Map<String, Int>, wide: Boolean): List<Int> = listOf("left", "right")
        .filter { values.getValue(it + "Cpu") and 1 == 0 }.map { values.getValue(it + "ID") }
        .distinct().take(if (wide) 2 else 1)

    private class Row(val part: String?, val name: String, val keys: String)

    fun draw(c: Canvas, art: Map<String, Bitmap>, spec: JSONObject, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        GoldBlades.backdrop(c, p, 70f / 180)
        val room = c.clipBounds.let { it.right - it.left }.toFloat()
        val shown = fighters(values, room >= 1700)
        val wide = room / maxOf(1, shown.size)
        val lists = shown.map { id ->
            val parts = spec.getJSONObject("moveLists").getJSONArray(id.toString())
            (0 until parts.length()).map { i ->
                val part = parts.getJSONArray(i)
                val moves = part.getJSONArray(1)
                listOf(Row(spec.getJSONArray("moveParts").getString(part.getInt(0) - 1), "", "")) +
                    (0 until moves.length()).map { moves.getJSONArray(it).let { m -> Row(null, m.getString(0), m.getString(1)) } }
            }
        }
        fun arrow(ch: Char) = ch in ARROWS.values
        fun glyph(ch: Char) = art.getValue(INK + ch)
        // A picture has a clear edge all round, so its letter is two smaller. Letters stand one apart, as in the game.
        fun width(text: String, s: Float, k: Float) = text.sumOf { ch ->
            (if (ch == ' ') 4 * s else (glyph(ch).width - 1) * if (arrow(ch)) k else s).toDouble() }.toFloat() - s
        fun keys(s: Float, line: Float) = minOf(s * .86f, (line - 3) / 18)
        // One size of line and letter for both lists, so that they can be compared.
        var line = 48f
        var s = 3.2f
        for (list in lists) {
            line = minOf(line, (BOTTOM - TOP - GAP * (list.size - 1)) / list.sumOf { it.size })
            s = minOf(s, line / 12.6f)
        }
        fun columns(list: List<List<Row>>): Pair<Float, Float> {
            val moves = list.flatten().filter { it.part == null }
            return moves.maxOf { width(it.name, s, s) } to moves.maxOf { width(it.keys, s, keys(s, line)) }
        }
        while (lists.any { l -> columns(l).let { it.first + it.second + 16 * s } > wide - 60 }) s *= .97f
        val row = PageStrip(c, p)
        fun write(text: String, x: Float, y: Float, k: Float, tint: Int, center: Boolean) {
            p.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.MULTIPLY)
            var left = if (center) 0f else x
            for (ch in text) {
                if (ch == ' ') {
                    left += 4 * s
                    continue
                }
                val b = glyph(ch)
                val size = if (arrow(ch)) k else s
                val top = if (arrow(ch)) y - b.height * size / 2 else y - 5.5f * size
                if (center) row.tile(b, left - size, top, b.width * size, b.height * size)
                else c.drawBitmap(b, null, android.graphics.RectF(left - size, top, left + (b.width - 1) * size, top + b.height * size), p)
                left += (b.width - 1) * size
            }
            if (center) row.draw(x)
            p.colorFilter = null
        }
        lists.forEachIndexed { i, list ->
            val middle = 620f + (i - (lists.size - 1) / 2f) * wide
            val name = art.getValue("padfighter${shown[i]}")
            row.tile(name, 0f, 19f, 5f * name.width, 5f * name.height)
            row.draw(middle)
            val (first, second) = columns(list)
            val x = middle - (first + second + 16 * s) / 2
            var y = TOP + line / 2
            if (lists.size == 1) y += (BOTTOM - TOP - line * list.sumOf { it.size } - GAP * (list.size - 1)) / 2
            for (part in list) {
                for (move in part) {
                    if (move.part != null) write(move.part, middle, y, s, 0xffff9110.toInt(), true)
                    else {
                        write(move.name, x, y, s, 0xffffff00.toInt(), false)
                        write(move.keys, x + first + 16 * s, y, keys(s, line), 0xffffffff.toInt(), false)
                    }
                    y += line
                }
                y += GAP
            }
        }
    }

    private const val TOP = 100f
    private const val BOTTOM = 1004f
    private const val GAP = 10f
}
