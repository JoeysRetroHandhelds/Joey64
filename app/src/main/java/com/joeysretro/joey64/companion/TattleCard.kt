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
 * Paper Mario: what Goombario's Tattle has already said about the enemy being aimed at. Name, labels and numbers are the
 * words of that enemy's Tattle in the cartridge, and only while the game's own record of it, kept in the save, is set.
 */
internal object TattleCard {
    /** 1 while an enemy already described is aimed at; [FOE] is its kind. */
    const val KNOWN = "tattled"
    const val FOE = "foe"
    private const val SLOTS = 8
    private const val KINDS = 212
    private const val STRIDE = PagePlan.STRIDE
    private const val CHOOSING = 17
    private const val PARTNER = 0x80000
    private const val ONE_TARGET = 1
    private const val ENEMY = 0x200

    private const val BATTLE = 0xdc070
    private const val RECORD = 0xdbedc // the words around the 27 bytes from 0xdbedd
    private val STATS = Regex("(Max HP): *(\\d{1,2}),\\s*(Attack Power): *(\\d{1,2}),?\\s*(Defense Power): *(\\d{1,2})", RegexOption.IGNORE_CASE)

    /** The battle's values. A pointer is followed only while its own top byte says it is one. [first] is the first one's place. */
    fun fields(first: Int): Map<String, List<Int>> {
        val rows = linkedMapOf<String, List<Int>>()
        fun direct(name: String, at: Int, width: Int) {
            rows[name] = listOf(at, width, 0, -1, 0, -1, 0, 0, 0) + List(PagePlan.MAX_DEPTH) { 0 }
        }
        fun behind(name: String, guard: String, pointer: Int, offset: Int, width: Int) {
            val index = first + rows.keys.indexOf(guard)
            rows[name] = listOf(pointer, width, 0, -1, 0, index, 0x80, 0, 1, offset) + List(PagePlan.MAX_DEPTH - 1) { 0 }
        }
        direct("battleState", 0xdc068, 4)
        direct("battleStep", 0xdc4dc, 4)
        direct("battleFlags", BATTLE, 4)
        direct("targetFlags", BATTLE + 0x184, 4)
        repeat(7) { direct("record$it", RECORD + 4 * it, 4) }
        for ((who, at) in listOf("mario" to BATTLE + 0xd8, "partner" to BATTLE + 0xdc)) {
            direct("${who}Top", at, 1)
            repeat(3) { behind("${who}List$it", "${who}Top", at, 0x40c + 4 * it, 4) }
            behind("${who}Choice", "${who}Top", at, 0x425, 1)
            repeat(SLOTS) { behind("${who}Target$it", "${who}Top", at, 0x22c + 20 * it, 4) }
        }
        repeat(SLOTS) {
            direct("enemyTop$it", BATTLE + 0xe0 + 4 * it, 1)
            behind("enemyKind$it", "enemyTop$it", BATTLE + 0xe0 + 4 * it, 0x136, 1)
        }
        return rows
    }

    fun of(row: Map<String, Int>, book: JSONObject?): Map<String, Int> {
        val kind = aimed(row)
        val known = kind != null && recorded(row, kind) && book?.has(kind.toString()) == true
        return mapOf(KNOWN to if (known) 1 else 0, FOE to if (known) kind!! else 0)
    }

    /** The kind of the one enemy the hand points at, or null. */
    private fun aimed(row: Map<String, Int>): Int? {
        fun at(name: String) = row.getValue(name)
        if (at("mode") != 8 || at("battleState") != CHOOSING || at("battleStep") != 1) return null
        val who = if (at("battleFlags") and PARTNER == 0) "mario" else "partner"
        if (at("${who}Top") != 0x80) return null
        fun listed(i: Int) = at("${who}List${i / 4}") ushr (24 - 8 * (i % 4)) and 255
        val count = listed(0)
        val choice = at("${who}Choice")
        if (count !in 1..SLOTS || choice !in 0 until count) return null
        if (count > 1 && at("targetFlags") and ONE_TARGET == 0) return null
        val place = listed(1 + choice)
        if (place !in 0 until SLOTS) return null
        val target = at("${who}Target$place")
        // Other parts of an enemy can go by another name.
        if (target and 0xffff != 1) return null
        val enemy = (target ushr 16) - ENEMY
        if (enemy !in 0 until SLOTS || at("enemyTop$enemy") != 0x80) return null
        return at("enemyKind$enemy").takeIf { it in 0 until KINDS }
    }

    private fun recorded(row: Map<String, Int>, kind: Int): Boolean {
        val byte = 1 + kind / 8
        return row.getValue("record${byte / 4}") ushr (24 - 8 * (byte % 4)) ushr (kind % 8) and 1 == 1
    }

    /** Every enemy whose Tattle gives all three numbers: name, then label and number of each. */
    fun prepare(rom: ByteBuffer, spec: JSONObject) {
        val layout = spec.optJSONObject("tattles") ?: return
        val book = JSONObject()
        val names = layout.getString("names").toInt(16)
        val said = layout.getString("said").toInt(16)
        for (kind in 0 until KINDS) {
            val name = message(rom, layout, names + 4 * kind) ?: continue
            val m = STATS.find(message(rom, layout, said + 4 * kind) ?: continue) ?: continue
            if (name.isBlank() || name.length > 20) continue
            val words = JSONArray().put(name.trim().uppercase())
            m.groupValues.drop(1).forEach { words.put(it.uppercase()) }
            book.put(kind.toString(), words)
        }
        spec.put("tattleBook", book)
    }

    /** The letters without their dark edge, which would close them up in one dark colour. */
    fun letters(art: MutableMap<String, Bitmap>) {
        for ((key, b) in art.filterKeys { it.length == 1 }.toMap()) {
            val pixels = IntArray(b.width * b.height)
            b.getPixels(pixels, 0, b.width, 0, 0, b.width, b.height)
            for (i in pixels.indices) {
                val p = pixels[i]
                val light = (299 * (p shr 16 and 255) + 587 * (p shr 8 and 255) + 114 * (p and 255)) / 1000
                pixels[i] = if (p ushr 24 != 0 && light > EDGE) Color.WHITE else 0
            }
            art["$INK$key"] = Bitmap.createBitmap(pixels, b.width, b.height, Bitmap.Config.ARGB_8888)
        }
    }

    /** The message [id] names, or null where this copy has none there. */
    private fun message(rom: ByteBuffer, layout: JSONObject, id: Int): String? {
        val base = layout.getString("messages").toInt(16)
        fun word(at: Int) = if (at in 0..rom.limit() - 4) rom.getInt(at) else -1
        val number = word(id)
        if (number ushr 16 !in 1..46) return null
        val section = word(base + 4 * (number ushr 16))
        if (section !in 0..0x200000) return null
        val start = word(base + section + 4 * (number and 0xffff))
        if (start !in 0..0x200000) return null
        var at = base + start
        val out = StringBuilder()
        while (at in 0 until rom.limit() && out.length < 700) {
            when (val code = rom.get(at++).toInt() and 255) {
                in 0..0x5e -> out.append((code + 32).toChar())
                0xf0, 0xf7, 0xf8, 0xf9, 0xfa -> out.append(' ')
                0xfc -> at++
                0xfd -> return out.toString()
                0xff -> at += when (rom.get(at).toInt() and 255) { 0, 5 -> 2; 6 -> 5; else -> 1 }
                else -> out.append('\n')
            }
        }
        return null
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, spec: JSONObject, values: Map<String, Int>) {
        val words = spec.getJSONObject("tattleBook").getJSONArray(values.getValue(FOE).toString())
        val ink = Paint()
        fun rect(x: Int, y: Int, end: Int, bottom: Int, color: String) {
            ink.color = Color.parseColor(color)
            c.drawRect(x.toFloat(), y.toFloat(), end.toFloat(), bottom.toFloat(), ink)
        }
        fun image(key: String, x: Float, y: Float, h: Float) {
            val b = art.getValue(key)
            val box = ink(b)
            val w = h * box.width() / box.height()
            c.drawBitmap(b, box, RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2), ink)
        }
        /** One pixel of the letters is [h] / 11, less where [limit] is too narrow; capitals are centred on [y]. [side]: the
         * part of the line left of [x]. */
        fun text(s: String, x: Float, y: Float, h: Float, limit: Float, side: Float, color: String?) {
            val boxes = s.map { if (it == ' ') null else ink(art.getValue(it.toString())) }
            val columns = boxes.sumOf { it?.width() ?: 5 } + s.length - 1
            val dot = minOf(h / 11, limit / columns)
            var at = x - columns * dot * side
            val bottom = y + dot * 6
            if (color != null) ink.colorFilter = PorterDuffColorFilter(Color.parseColor(color), PorterDuff.Mode.SRC_IN)
            s.forEachIndexed { i, ch ->
                val box = boxes[i]
                if (box != null) {
                    // Bottom of the row of capitals: marks keep their own height above it.
                    val low = bottom - (BASE - box.bottom) * dot
                    c.drawBitmap(art.getValue((if (color == null) "" else INK) + ch), box, RectF(at, low - box.height() * dot, at + box.width() * dot, low), ink)
                }
                at += ((box?.width() ?: 5) + 1) * dot
            }
            ink.colorFilter = null
        }
        val brick = art.getValue("bg")
        for (x in -820 until 2060 step 160) for (y in 0 until 1080 step 160)
            c.drawBitmap(brick, null, RectF(x.toFloat(), y.toFloat(), x + 160f, y + 160f), ink)
        rect(54, 58, 1186, 1038, "#522132")
        rect(44, 44, 1196, 1024, "#fff2ca")
        for (i in -5..5) image("item23", 620f + 98 * i, 58f, 44f)
        text(words.getString(0), 620f, 245f, 112f, 980f, .5f, "#572124")
        for ((i, icon) in listOf("hp", "item4", "item25").withIndex()) {
            val y = 485f + 184 * i
            rect(126, y.toInt() + 86, 1114, y.toInt() + 90, "#d6ae76")
            image(icon, 193f, y, 105f)
            text(words.getString(1 + 2 * i), 285f, y, 57f, 660f, 0f, "#4c2b25")
            text(words.getString(2 + 2 * i), 1112f, y, 120f, 260f, 1f, null)
        }
    }

    private const val BASE = 14
    private const val EDGE = 90
    private const val INK = "@tattle/"

    private fun ink(b: Bitmap): Rect {
        val box = Rect()
        for (y in 0 until b.height) for (x in 0 until b.width)
            if (b.getPixel(x, y) ushr 24 != 0) box.union(x, y, x + 1, y + 1)
        return box
    }
}
