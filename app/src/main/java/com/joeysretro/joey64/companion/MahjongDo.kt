package com.joeysretro.joey64.companion

import android.graphics.*

internal object MahjongDo {
    fun pixels(raw: ByteArray, colors: IntArray): IntArray {
        fun byte(i: Int) = raw[i xor 3].toInt() and 255
        fun nibble(i: Int): Int {
            val v = byte(i / 2)
            return if (i % 2 == 0) v ushr 4 else v and 15
        }
        val result = IntArray(560 * 488) { i ->
            val y = i / 560
            val x = (i % 560 + (y / 80 % 2) * 80) % 160
            colors[nibble(y % 80 * 160 + x)]
        }
        fun layer(w: Int, h: Int, top: Int, color: (Int) -> Int) {
            for (i in 0 until w*h) {
                val pixel = color(i)
                if (pixel ushr 24 != 0) result[(top + i/w)*560 + (560-w)/2 + i%w] = pixel
            }
        }
        layer(320,38,144) { colors[272 + nibble(132800 + it)] }
        layer(480,125,194) { colors[16 + byte(6400 + it)] }
        return result
    }

    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        for (i in -1..1) c.drawBitmap(image,null,RectF(i*1240f,0f,i*1240f+1240f,1080f),p)
    }

    // Two high bits distinguish copies of the same tile.
    fun face(value: Int): Int {
        return when (val id = value and 63) {
            in 0..8 -> id + 7
            in 16..24 -> id
            in 32..40 -> id - 7
            in 48..54 -> id - 48
            else -> -1
        }
    }

    fun hand(row: Map<String,Int>): List<Int>? {
        val size = row.getValue("rack")
        if (size !in 13..14) return null
        val codes = MutableList(size) { row.getValue("hand$it") }
        if (size == 13 && row.getValue("discard") == 0) codes.add(row.getValue("draw"))
        if (codes.distinct().size != codes.size) return null
        return codes.map(::face).takeIf { -1 !in it }
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val tiles = hand(values) ?: return
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float, color: Int) {
            p.color = color
            c.drawRoundRect(x,y,x+w,y+h,r,r,p)
        }
        c.drawColor(0xff063f35.toInt())
        box(-720f,0f,2680f,478f,0f,0xff09284c.toInt())
        box(-720f,475f,2680f,7f,0f,0xffd6aa4c.toInt())
        p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = 69f
        for (i in 0..3) {
            val x = 29f + i*300f
            box(x,48f,282f,377f,20f,if (i==0) 0xffd6aa4c.toInt() else 0xff23598b.toInt())
            box(x+6,54f,270f,365f,16f,0xff10203b.toInt())
            c.drawBitmap(art.getValue("seat$i"),null,RectF(x+9,61f,x+273,325f),p)
            p.color = 0xffffe299.toInt()
            c.drawCenteredText((values.getValue("score$i") * 100).toString(),x+141,398f,p)
        }
        for ((i,id) in tiles.withIndex()) {
            val columns = minOf(7,tiles.size-i/7*7)
            val x = 620f - 76f + (i%7 - (columns-1)*.5f)*169f
            val y = 537f + i/7 * 259f
            if (i == 13) box(x-8,y-8,168f,245f,21f,0xffefbc54.toInt())
            box(x,y,152f,229f,14f,0xffa87e40.toInt())
            box(x,y,152f,214f,14f,0xfffff7dc.toInt())
            c.drawBitmap(art.getValue("tile$id"),null,RectF(x+4,y+6,x+148,y+204),p)
        }
    }
}
