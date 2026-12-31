package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONObject
import kotlin.math.min

/** The folder, seal, stamp, words and numerals come from the mission file's cartridge. */
internal object MatchScores {
    fun draw(c: Canvas, art: Map<String, Bitmap>, row: Map<String, Int>, words: JSONObject) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val box = RectF()
        fun rect(l: Int, t: Int, r: Int, b: Int, colour: Int) {
            ink.color = colour or (255 shl 24)
            c.drawRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), ink)
        }
        fun paper(key: String, l: Int, t: Int, r: Int, b: Int, tint: Int = 0xffffff) {
            ink.colorFilter = PorterDuffColorFilter(tint or (255 shl 24), PorterDuff.Mode.MULTIPLY)
            box.set(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat())
            c.drawBitmap(art.getValue(key), null, box, ink)
            ink.colorFilter = null
        }
        fun line(text: String, x: Int, y: Int, height: Int, limit: Int, colour: Int = 0x352d2a,
                 pair: PageInk? = null, offset: Float = 0f) {
            fun width(ch: Char) = when (ch) {
                ' ', '-' -> .5f
                else -> art.getValue(ch.toString()).let { it.width.toFloat()/it.height }
            }
            val units = text.fold(0f) { total, ch -> total + width(ch) + .057f } - .057f
            val h = min(height.toFloat(), limit/units)
            val bounds = PageInk()
            var advance = 0f
            for (ch in text) {
                val w = width(ch)*h
                when (ch) {
                    '-' -> bounds.add(advance,w,PageInk.Edges(0f,1f))
                    ' ' -> Unit
                    else -> bounds.add(art.getValue(ch.toString()),advance,w)
                }
                advance += w+h*.057f
            }
            var cursor = bounds.shift(x.toFloat()) + offset
            if (pair != null) {
                pair.include(bounds,cursor)
                return
            }
            ink.color = colour or (255 shl 24)
            ink.colorFilter = PorterDuffColorFilter(ink.color, PorterDuff.Mode.SRC_IN)
            for (ch in text) {
                val end = cursor + width(ch)*h
                if (ch == '-') {
                    c.drawRect(cursor, y-h*.055f, end, y+h*.055f, ink)
                } else if (ch != ' ') {
                    box.set(cursor, y-h/2, end, y+h/2)
                    c.drawBitmap(art.getValue(ch.toString()), null, box, ink)
                }
                cursor = end + h*.057f
            }
            ink.colorFilter = null
        }
        paper("folder", -340, 0, 1580, 1080, 0x48372c)
        rect(-189, 17, 1440, 1072, 0x30241e)
        paper("folder", -201, 8, 1424, 1060, 0xdaaf71)
        rect(29, 78, 1238, 1036, 0x745334)
        paper("paper", 15, 59, 1225, 1018, 0xfff9df)
        paper("seal", 176, 102, 360, 286, 0x453327)
        paper("clipArt", 59, 28, 171, 252)
        line(words.getString("multiplayer"), 690, 169, 72, 625)
        val seconds = row.getValue("ticks") / 60
        val clock = (seconds/60).toString().padStart(2, '0') + ":" + (seconds%60).toString().padStart(2, '0')
        fun timer(pair: PageInk?, offset: Float) {
            line(words.getString("time"), 556, 252, 43, 174, pair=pair, offset=offset)
            line(clock, 793, 252, 49, 265, pair=pair, offset=offset)
        }
        val timerBounds = PageInk()
        timer(timerBounds,0f)
        timer(null,timerBounds.shift(690f))
        rect(68, 311, 1172, 314, 0x705b42)
        rect(68, 320, 1172, 322, 0x705b42)
        line(words.getString("scores"), 620, 378, 55, 650, 0x933a30)
        val count = row.getValue("players")
        for (i in 0 until count) {
            val x = if (count == 3 && i == 2) 620 else 350 + i%2*540
            val y = if (count == 2) 680 else 556 + i/2*249
            ink.style = Paint.Style.STROKE
            ink.strokeWidth = 2f
            rect(x-255, y-116, x+255, y+110, 0x7a5d46)
            ink.style = Paint.Style.FILL
            rect(x-249, y-110, x-130, y+104, 0x343637)
            line(words.getString("player")+(i+1), x-189, y-3, 49, 104, 0xfff5d4)
            val digits = row.getValue("score$i").toString()
            line(digits, x+64, y-4, if (digits.length < 3) 142 else 112, 350, 0x242930)
        }
        paper("stampL", 863, 945, 1000, 992, 0xa52e26)
        paper("stampR", 1000, 945, 1137, 992, 0xa52e26)
    }
}
