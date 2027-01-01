package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** Yakouchuu II. Follow the script cursor through the opening welcome party. */
internal object NightSea {
    private const val SCRIPT = 0x4bffe
    private const val START = 0x38f8de
    private const val END = 0x38fa64

    fun title(c: Canvas, image: Bitmap) {
        c.drawBitmap(image, Rect(46, 0, 594, 480), RectF(0f, 0f, 1240f, 1080f), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    /** Only the decoded sea layer and two indexed sprites. The sea spans 280 source rows. */
    fun ocean(raw: ByteArray): IntArray {
        require(raw.size == 358400 + 107008 + 31232)
        fun byte(i: Int) = raw[i xor 3].toInt() and 255
        fun color(i: Int): Int {
            val v = byte(i) * 256 + byte(i + 1)
            return (if (v and 1 == 0) 0 else -0x1000000) or ((v shr 11) * 255 / 31 shl 16) or
                ((v shr 6 and 31) * 255 / 31 shl 8) or ((v shr 1 and 31) * 255 / 31)
        }
        val out = IntArray(640 * 480) { n ->
            val x = 132 + n % 640 * 376 / 640
            val y = n / 640 * 280 / 480
            color(2 * (640 * y + x)) or -0x1000000
        }
        fun stamp(palette: Int, start: Int, x: Int, y: Int, w: Int, h: Int) {
            for (v in 0 until h) for (u in 0 until w) {
                val pixel = color(palette + 2 * byte(start + v * w + u))
                if (pixel ushr 24 != 0) out[(v + y) * 640 + u + x] = pixel
            }
        }
        stamp(358400, 358912, 236, 27, 256, 416)
        stamp(465408, 465920, 201, 214, 64, 240)
        stamp(465408, 481280, 265, 214, 64, 240)
        return out
    }

    /** Four-bit glyphs are grouped in 8 by 8 sheets. Only decode words in this scene. */
    fun text(rom: ByteArray): Map<String, Bitmap> {
        val cache = mutableMapOf<Int, Bitmap>()
        val letters = mutableMapOf<String, Bitmap>()
        fun byte(i: Int) = rom[i].toInt() and 255
        var offset = 0
        while (offset < END - START) {
            val code = byte(SCRIPT + offset) * 256 + byte(SCRIPT + offset + 1)
            if (code == 0x7200) {
                offset += 4
                continue
            }
            if (code < 0xcc0) {
                val key = if (code in 0..1 || code == 0xc93 || code == 0xc97) "tail" else "letter"
                letters[key + offset] = cache.getOrPut(code) {
                    val sheet = code / 64
                    val base = when {
                        sheet < 5 -> 0xb0940 + sheet * 0x8030
                        sheet <= 34 -> 0xd9260 + (sheet - 5) * 0x8030
                        sheet == 40 || sheet == 43 || sheet == 46 -> 0xd9260 + (sheet - 6) * 0x8030
                        sheet == 50 -> 0x2605c0
                        else -> error("Unknown salon glyph sheet")
                    }
                    val start = base + (code % 64 / 8) * 4096 + code % 8 * 16
                    val pixels = IntArray(1024) { i ->
                        val pair = byte(start + i / 32 * 128 + i % 32 / 2)
                        val index = (pair shr (if (i % 2 == 0) 4 else 0)) and 15
                        val tone = index * 16
                        if (index == 0) 0 else -0x1000000 or (tone * 0x10101)
                    }
                    Bitmap.createBitmap(pixels, 32, 32, Bitmap.Config.ARGB_8888)
                }
            }
            offset += 2
        }
        return letters
    }

    internal fun cursor(value: Int): Int {
        val position = value and 0xffffff
        require(position in START + 2..END && position % 2 == 0)
        return position - START
    }

    /** Letters are two bytes: a reading between two of them shows up to the one before, and is no reason to close the page. */
    internal fun shown(value: Int): Int = cursor(value and -2)

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(key: String, x: Int, y: Int, w: Int, h: Int, crop: Rect? = null) {
            c.drawBitmap(art.getValue(key), crop, RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), p)
        }
        put("fabric", 0, 0, 1240, 1080, Rect(0, 0, 160, 352))
        p.color = 0xc4000b24.toInt()
        c.drawRect(0f, 0f, 1240f, 1080f, p)
        put("titleMark", 65, 234, 288, 468)
        put("leftText", 26, 444, 72, 270)
        put("rightText", 98, 444, 72, 270)
        val columns = mutableListOf<MutableList<String>>()
        for (offset in 0 until shown(values.getValue("reading")) step 2) {
            val key = if ("tail$offset" in art) "tail$offset" else "letter$offset"
            if (key !in art) {
                if (columns.lastOrNull()?.isNotEmpty() == true) columns.add(mutableListOf())
                continue
            }
            // Keep a trailing stop or closing quote with its preceding character.
            if (columns.isEmpty() || columns.last().size >= 14 ||
                (columns.last().size == 13 && !key.startsWith("tail"))) columns.add(mutableListOf())
            columns.last().add(key)
        }
        val visible = columns.filter { it.isNotEmpty() }.takeLast(9)
        for ((i, column) in visible.withIndex()) {
            val x = 1128 - i * 92
            if (i == visible.lastIndex) {
                p.color = 0x503672bc
                c.drawRect(x - 8f, 36f, x + 78f, 1044f, p)
            }
            for ((j, key) in column.withIndex()) put(key, x, 54 + j * 70, 70, 70)
        }
    }
}
