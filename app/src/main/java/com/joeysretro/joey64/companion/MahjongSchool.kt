package com.joeysretro.joey64.companion

import android.graphics.*

internal object MahjongSchool {
    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val scene = Rect(24,11,296,218)
        for (i in -1..1) c.drawBitmap(image,scene,RectF(i*1240f,0f,i*1240f+1240f,1080f),p)
    }

    // The last fixed sprite links to the draw only while it is on the player's rack.
    fun hand(row: Map<String,Int>): List<Int>? {
        val player = 0x800ba8a0.toInt()
        if (row["drawX"] != 234 || row["drawFace"] != player || row.getValue("cursor") !in 0..13) return null
        if ((0..12).any { row["side$it"] != player }) return null
        val tiles = List(13) { row.getValue("tile$it") } + row.getValue("draw")
        if (tiles.any { it !in 0..33 } || tiles.groupingBy { it }.eachCount().values.any { it > 4 }) return null
        return tiles
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val tiles = hand(values) ?: return
        val selected = values.getValue("cursor")
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val faces = art.getValue("faces")
        c.drawColor(0xff523523.toInt())
        for ((i,id) in tiles.withIndex()) {
            val x = 57f + (i%5)*230f + if (i >= 10) 115f else 0f
            val y = 81f + (i/5)*339f - if (i == selected) 38f else 0f
            fun box(d: Float, height: Float, color: Int) {
                p.color = color
                c.drawRoundRect(x-d,y-d,x+206+d,y+height+d,18f,18f,p)
            }
            if (i == selected) box(10f,288f,0xfff7bd57.toInt())
            box(0f,288f,0xff3357b4.toInt())
            box(0f,270f,0xfff1ecd3.toInt())
            val left = id%9*12
            val top = id/9*14
            c.drawBitmap(faces,Rect(left,top,left+12,top+14),RectF(x+7,y+8,x+199,y+262),p)
        }
    }
}
