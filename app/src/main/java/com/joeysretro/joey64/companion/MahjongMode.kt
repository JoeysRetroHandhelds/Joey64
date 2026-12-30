package com.joeysretro.joey64.companion

import android.graphics.*

internal object MahjongMode {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("felt"), null, RectF(-340f, 0f, 1580f, 1080f), paint)
        val marks = art.getValue("marks")
        val left = v.getValue("wall")
        val counter = PageStrip(c,paint)
        fun mark(x:Int, y:Int, w:Int, h:Int, at:Int) {
            val top = 177f - h*10f
            counter.tile(marks,at.toFloat(),top,w*20f,h*20f,Rect(x,y,x+w,y+h))
        }
        mark(8, 2, 8, 11, 340)
        mark(24 + left/10*8, 0, 8, 8, 540)
        mark(24 + left%10*8, 0, 8, 8, 700)
        counter.draw(620f)

        // Only the bottom rack. A drawn tile stands apart until the discard.
        val tiles = art.getValue("rack")
        val rows = Array(2) { PageStrip(c,paint) }
        for (i in 0..13) {
            val id = v.getValue("tile$i")
            if (id == 255) continue
            val x = id % 9 * 14
            val y = id / 9 * 24
            val l = 25f + i%7*168f + if (i==13) 24f else 0f
            val t = if (i<7) 340f else if (i==13) 645f else 687f
            rows[i/7].tile(tiles,l,t,168f,288f,Rect(x,y,x+14,y+24))
        }
        rows.forEach { it.draw(620f) }
    }
}
