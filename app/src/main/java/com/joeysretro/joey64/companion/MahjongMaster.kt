package com.joeysretro.joey64.companion

import android.graphics.*

internal object MahjongMaster {
    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff00041b.toInt())
        for (i in -1..1) {
            val x = i * 1240f
            c.drawBitmap(image,Rect(0,192,320,312),RectF(x,608f,x+1240,1080f),p)
        }
        c.drawBitmap(image,Rect(0,0,224,192),RectF(217f,-4f,1023f,634f),p)
        c.drawCenteredImage(image,Rect(224,0,416,192),620f,-4f,692f,638f,p)
        c.drawCenteredImage(image,Rect(416,32,488,44),431f,413f,260f,42f,p)
        c.drawCenteredImage(image,Rect(416,0,536,32),431f,455f,441f,115f,p)
    }

    data class Hand(val tiles: List<Int>, val discards: List<Int>)

    private fun face(code: Int): Int = when (val id = code and 127) {
        in 1..9 -> id + 8
        in 17..25 -> id - 17
        in 33..41 -> id - 15
        in 49..55 -> id - 22
        else -> -1
    }

    fun hand(row: Map<String,Int>): Hand? {
        val count = row.getValue("river")
        if (count !in 0..24) return null
        val tiles = MutableList(13) { face(row.getValue("tile$it")) }
        val draw = row.getValue("draw")
        if (draw != 0) tiles.add(face(draw))
        val discards = List(count) { face(row.getValue("out$it")) }
        if (-1 in tiles || -1 in discards) return null
        if ((tiles + discards).groupingBy { it }.eachCount().values.any { it > 4 }) return null
        return Hand(tiles,discards)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val hand = hand(values) ?: return
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        c.drawColor(0xff164831.toInt())
        fun panel(x: Float, y: Float, w: Float, h: Float, r: Float, color: Int) {
            p.color = color
            c.drawRoundRect(x,y,x+w,y+h,r,r,p)
        }
        fun tile(id: Int, x: Float, y: Float, w: Float) {
            panel(x,y,w,w*1.51f,8f,0xff374fb4.toInt())
            c.save()
            c.scale(1f,-1f)
            c.drawBitmap(art.getValue("face$id"),null,RectF(x,-y-w*1.42f,x+w,-y),p)
            c.restore()
        }
        panel(-720f,0f,2680f,455f,0f,0xff072a23.toInt())
        panel(-720f,451f,2680f,5f,0f,0xffc1aa6c.toInt())
        if (hand.tiles.size == 14) {
            panel(50f,34f,262f,388f,18f,0xffffc556.toInt())
            tile(hand.tiles.last(),60f,44f,242f)
        }
        for ((i,id) in hand.discards.withIndex()) {
            val columns = minOf(8,hand.discards.size-i/8*8)
            val center = if (hand.tiles.size == 14) 776f else 620f
            val x = center + (i%8-(columns-1)*.5f)*100f - 43f
            val y = 20f + i/8*140f
            tile(id,x,y,86f)
        }
        for ((i,id) in hand.tiles.withIndex()) {
            val columns = minOf(7,hand.tiles.size-i/7*7)
            val x = 620f - 76f + (i%7-(columns-1)*.5f)*169f
            val y = 514f + i/7*277f
            if (i == 13) panel(x-9,y-9,170f,249f,14f,0xffffc556.toInt())
            tile(id,x,y,152f)
        }
    }
}
