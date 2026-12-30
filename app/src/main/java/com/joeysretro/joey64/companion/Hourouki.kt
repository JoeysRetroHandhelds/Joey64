package com.joeysretro.joey64.companion

import android.graphics.*

internal object Hourouki {
    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        for (i in -1..1) c.drawBitmap(image,null,RectF(i*1240f,0f,i*1240f+1240f,1080f),p)
    }

    data class Hand(val tiles: List<Int>, val selected: Int)

    // Only the fourteen face commands on the player's side of the table.
    fun hand(row: Map<String,Int>): Hand? {
        val cursor = row.getValue("cursor") - 0x80345f88.toInt()
        if (cursor !in 0..13*152 || cursor % 152 != 0) return null
        val tiles = List(14) {
            val address = row.getValue("tile$it")
            val second = address >= 0x803965b8.toInt()
            val offset = address - (if (second) 0x803965b8 else 0x800b9aa8).toInt()
            if (offset < 0 || offset % 2576 != 0 || offset / 2576 >= (if (second) 25 else 9)) return null
            offset / 2576 + if (second) 9 else 0
        }
        if (tiles.groupingBy { it }.eachCount().values.any { it > 4 }) return null
        return Hand(tiles,cursor / 152)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val hand = hand(values) ?: return
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float, color: Int) {
            p.color = color
            c.drawRoundRect(x,y,x+w,y+h,r,r,p)
        }
        c.drawColor(0xff153c19.toInt())
        box(-720f,0f,2680f,266f,0f,0xff381d11.toInt())
        val gold = 0xffffc052.toInt()
        box(-720f,261f,2680f,7f,0f,gold)
        val wall = values.getValue("wall")
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        p.textSize = 154f
        p.color = 0xfffff3d5.toInt()
        c.drawText(wall.toString(),165f,188f,p)
        for (i in 0 until 70) {
            val x = 308f + i % 35 * 25f
            val y = 60f + i / 35 * 76f
            box(x,y,21f,64f,5f,if (i < wall) gold else 0xff70442a.toInt())
        }
        for ((i,id) in hand.tiles.withIndex()) {
            val x = 36f + i%7 * 169f
            val y = 342f + i/7 * 380f - if (i == hand.selected) 38f else 0f
            if (i == hand.selected) box(x-9,y-9,170f,342f,24f,gold)
            box(x,y,152f,324f,15f,0xffad6b2d.toInt())
            box(x,y,152f,305f,15f,0xfffffff8.toInt())
            c.save()
            c.scale(1f,-1f)
            c.drawBitmap(art.getValue("face$id"),null,RectF(x+6,-y-292,x+146,-y-12),p)
            c.restore()
        }
    }
}
