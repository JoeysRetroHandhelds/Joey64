package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Adventure counters and the first Green Garden room, one square per 100 game units. */
internal object BombBase {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val edges = c.clipBounds
        fun rect(x: Float, y: Float, w: Float, h: Float, color: Long, r: Float = 0f) {
            ink.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,r,r,ink)
        }
        fun icon(key: String, x: Float, y: Float, w: Float, h: Float = w) {
            c.drawBitmap(art.getValue(key),null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),ink)
        }
        val left = edges.left.toFloat()
        val right = edges.right.toFloat()
        rect(left,0f,right-left,1080f,0xff090c2c)
        // The perspective grid from the opening sequence extends either side.
        ink.color = 0xff343d81.toInt()
        ink.strokeWidth = 4f
        for (i in -18..18) c.drawLine(620f+60*i,0f,620f+135*i,1080f,ink)
        var row = 0f
        while (row < 1080) {
            c.drawLine(left,row,right,row,ink)
            row += 38f + row*.086f
        }

        // Only Green Garden has a verified room grid and player position.
        val garden = values.getValue("world") == 0
        if (garden) {
            rect(65f,29f,1110f,807f,0xff151833,42f)
            rect(73f,38f,1094f,778f,0xff687bbd,32f)
            rect(80f,45f,1080f,758f,0xff1b2147,24f)
            val room = art.getValue("room")
            // Preserve the ROM collision grid. A bevel marks changes in elevation.
            val pixels = IntArray(32*384)
            for (z in 0 until 32) room.getPixels(pixels,z*384,384,0,8*z+4,384,1)
            fun cell(x: Int, z: Int) = pixels[z*384 + 8*x+4]
            for (z in 0 until 32) {
                var x = 0
                while (x < 48) {
                    val color = cell(x,z)
                    val start = x++
                    while (x < 48 && cell(x,z) == color) x++
                    val l = 92f + start*22
                    val top = 72f + z*22
                    val w = (x-start)*22f
                    rect(l,top,w+1.5f,23.5f,color.toLong())
                    rect(l,top,2f,22f,0x42ffffff)
                    rect(l+w-3f,top,3f,22f,0x55001324)
                    for (column in start until x) {
                        val u = 92f+column*22
                        if (z==0 || cell(column,z-1)!=color) rect(u,top,22f,3f,0x59ffffff)
                        if (z==31 || cell(column,z+1)!=color) rect(u,top+17,22f,5f,0x66091b2c)
                    }
                }
            }
            val x = 620f + (Float.fromBits(values.getValue("px"))-2350f)*.22f
            val y = 424f + (Float.fromBits(values.getValue("pz"))-1550f)*.22f
            ink.color = 0xff11112d.toInt()
            c.drawCircle(x,y,42f,ink)
            ink.color = 0xfffadc52.toInt()
            c.drawCircle(x,y,37f,ink)
            icon("face",x,y,58f)
        }

        val top = if (garden) 848f else 442f
        // Timer uses the same eight digits as the live HUD.
        rect(59f,top,1122f,196f,0xff111532,64f)
        rect(71f,top+11f,1098f,171f,0xff465bac,53f)
        rect(84f,top+24f,1072f,145f,0xff09132e,44f)
        fun readout(key: String, digits: String, cx: Float) {
            val strip = PageStrip(c,ink)
            strip.tile(art.getValue(key),0f,top+58f,76f,76f)
            for (i in digits.indices) {
                strip.tile(art.getValue(digits[i].toString()),93f+i*48,top+54.6f,46f,82.8f)
            }
            strip.draw(cx)
        }
        readout("face",values.getValue("lives").toString(),223f)
        readout("gem",values.getValue("gems").toString(),459f)
        readout("watch",values.getValue("timer").toString().padStart(8,'0'),863f)
    }
}
