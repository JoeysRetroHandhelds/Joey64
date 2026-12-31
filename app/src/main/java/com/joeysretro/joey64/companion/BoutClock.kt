package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object BoutClock {
    // Each arena loads the clock template, round label and SHPN panel together.
    // The timer digits by themselves survive into the count and round summary.
    fun active(row: Map<String, Int>): Boolean {
        fun loaded(suffix: String) = row["clock$suffix"] == 0x30303a30 &&
            row["roundText$suffix"] == 0x5f524f55 && row["panel$suffix"] == 0x5348504e
        return loaded("") || loaded("2")
    }

    private fun ropes(c: Canvas, p: Paint) {
        val l = c.clipBounds.left.toFloat()
        val r = c.clipBounds.right.toFloat()
        fun band(y: Float,h: Float,color: Long) {
            p.color = color.toInt()
            c.drawRect(l,y,r,y+h,p)
        }
        band(0f,1080f,0xff10112a)
        for (i in 0..3) {
            val y = 96f+i*272
            val red = i%2 == 0
            band(y+16,66f,0xff040414)
            band(y,58f,if (red) 0xff7b0014 else 0xff162775)
            band(y+6,31f,if (red) 0xffce1027 else 0xff2c51ab)
            band(y+11,7f,if (red) 0xfff8615b else 0xff769ff5)
            for (x in floatArrayOf(113f,1127f)) for (j in -3..3) {
                p.color = 0xffd7d5ce.toInt()
                c.drawRect(x+12*j,y-2,x+12*j+10,y+60,p)
            }
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.color = 0xff10112a.toInt()
        c.drawRect(c.clipBounds.left.toFloat(),0f,c.clipBounds.right.toFloat(),1080f,p)
        val w = minOf(620f-c.clipBounds.left,540f*mark.width/mark.height)
        val h = w*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(620f-w,540f-h,620f+w,540f+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        ropes(c,p)
        fun plate(inset: Float,color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(52f+inset,278f+inset,1188f-inset,882f-inset,62f,62f,p)
        }
        plate(0f,0xff040410)
        plate(11f,0xffa6a7bd)
        plate(20f,0xff454761)
        plate(33f,0xff1a1b37)
        p.color = 0xff951529.toInt()
        c.drawRect(85f,380f,1155f,533f,p)
        p.color = 0xff233f8e.toInt()
        c.drawRect(85f,550f,1155f,797f,p)
        p.isFilterBitmap = false
        c.drawBitmap(art.getValue("badge"),null,RectF(400f,68f,840f,308f),p)
        fun word(text: String,x: Float,y: Float,s: Float) {
            val glyphs = text.map { art.getValue(it.toString()) }
            val bounds = PageInk()
            var advance = 0f
            for (glyph in glyphs) {
                bounds.add(glyph,advance,glyph.width*s)
                advance += (glyph.width+1)*s
            }
            var left = bounds.shift(x)
            for (a in glyphs) {
                // The game's intensity font is a mask for the scoreboard ink.
                for (j in 0 until a.height) for (i in 0 until a.width) {
                    val intensity = a.getPixel(i,j) ushr 24
                    if (intensity == 0) continue
                    p.color = (intensity shl 24) or 0xffffff
                    val u = left+i*s
                    val v = y+(j-6)*s
                    c.drawRect(u,v,u+s,v+s,p)
                }
                left += (a.width+1)*s
            }
        }
        fun digit(key: String) = (values.getValue(key)-48).toString()
        word("ROUND",478f,456f,11f)
        word(digit("round"),950f,456f,11f)
        word("0"+digit("minute")+":"+digit("ten")+digit("one"),620f,674f,19f)
    }
}
