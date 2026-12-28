package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Path

/** The six lands in the sky. The four clouds follow controller order, not board position. */
internal object PartyIslands {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val edges = c.clipBounds
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val sky = art.getValue("islands")
        val half = maxOf(720f, 620f-edges.left, edges.right-620f)
        c.drawBitmap(sky, null, RectF(620-half,540-half*.75f,620+half,540+half*.75f),ink)
        ink.color = 0x26031a4c
        c.drawRect(edges.left.toFloat(),0f,edges.right.toFloat(),1080f,ink)

        val board = values.getValue("board")
        val banner = art.getValue("land$board")
        ink.alpha = 255
        c.drawBitmap(banner, null, RectF(412f,16f,828f,208f),ink)

        fun stamp(key: String, x: Float, y: Float, size: Float) {
            val r = size / 2
            c.drawBitmap(art.getValue(key),null,RectF(x-r,y-r,x+r,y+r),ink)
        }
        for (slot in 0..3) {
            val x = if (slot % 2 == 0) 222f else 1018f
            val y = if (slot < 2) 171f else 648f
            // Overlapping lobes leave a clear centre for the board artwork.
            for (dy in intArrayOf(13,6,0)) {
                ink.color = when (dy) {
                    13 -> 0xff275091.toInt()
                    6 -> 0xffabcff9.toInt()
                    else -> 0xff203767.toInt()
                }
                c.drawCircle(x,y+dy,142f,ink)
                c.drawCircle(x-108,y+128+dy,99f,ink)
                c.drawCircle(x+108,y+128+dy,99f,ink)
                c.drawCircle(x,y+146+dy,108f,ink)
            }
            val face = art.getValue("face"+values.getValue("face$slot"))
            ink.color = 0xffffcd46.toInt()
            c.drawCircle(x,y-20,101f,ink)
            c.save()
            c.clipPath(Path().apply { addCircle(x,y-20,94f,Path.Direction.CW) })
            if (slot % 2 == 1) c.scale(-1f,1f,x,y)
            c.drawBitmap(face,null,RectF(x-94,y-114,x+94,y+74),ink)
            c.restore()
            // Centre the actual run, including the variable number of digits.
            val stars = values.getValue("stars$slot").toString()
            val coins = values.getValue("coins$slot").toString()
            val digit = 43f
            val icon = 59f
            var left = x - (2*icon + 36 + digit*(stars.length+coins.length))/2
            fun counter(key: String, number: String) {
                stamp(key,left+icon/2,y+139,icon)
                left += icon + 6
                for (ch in number) {
                    stamp(ch.toString(),left+digit/2,y+139,digit)
                    left += digit
                }
            }
            counter("star",stars)
            left += 24
            counter("coin",coins)
        }
        ink.color = 0xffffd359.toInt()
        c.drawRoundRect(244f,940f,996f,1056f,58f,58f,ink)
        ink.color = 0xff152959.toInt()
        c.drawRoundRect(252f,948f,988f,1048f,50f,50f,ink)
        val label = listOf("TURN",values.getValue("turn"),"OF",values.getValue("total")).joinToString(" ")
        var left = 620f - (label.length * 57 - 3 * 27) / 2f
        for (ch in label) {
            if (ch == ' ') left += 30
            else {
                stamp(ch.toString(),left+28.5f,998f,57f)
                left += 57
            }
        }
    }
}
