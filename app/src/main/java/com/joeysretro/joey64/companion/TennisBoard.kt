package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object TennisBoard {
    // The 304 x 200 cartridge still ends above the copyright line.
    // Anchor the lettering at the top and continue the court below the players.
    fun title(c: Canvas, mark: Bitmap) {
        val edges = c.clipBounds
        val left = edges.left.toFloat()
        val right = edges.right.toFloat()
        val bottom = (right-left) * 200 / 304
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(mark,null,RectF(left,0f,right,bottom),ink)
        if (bottom >= 1080) return
        ink.color = 0xff328966.toInt()
        c.drawRect(left,bottom-1,right,1080f,ink)
        ink.color = 0xfffff6ce.toInt()
        ink.strokeWidth = 10f
        c.drawLine(620f,bottom+8,620f,1080f,ink)
        for (side in intArrayOf(-1,1)) {
            val x = 620f + side * (right-left) * .36f
            c.drawLine(x,bottom+8,x+side*(1080-bottom)*.49f,1080f,ink)
        }
        ink.color = 0xff143e40.toInt()
        ink.strokeWidth = 3f
        for (x in edges.left..edges.right step 20) c.drawLine(x.toFloat(),bottom,x.toFloat(),bottom+79,ink)
        for (y in 0..80 step 16) c.drawLine(left,bottom+y,right,bottom+y,ink)
        ink.color = 0xfffff6ce.toInt()
        ink.strokeWidth = 12f
        c.drawLine(left,bottom+4,right,bottom+4,ink)
    }

    // Each of these pairs of CI8 indices distinguishes all sixteen portraits.
    // Read the indices from the player's ROM as alpha, before palette lookup.
    private val samples = intArrayOf(0x6c, 0x154, 0x254)

    private fun portrait(slot: Int, art: Map<String, Bitmap>, values: Map<String, Int>): Bitmap? {
        val index = (0..15).singleOrNull { id ->
            val data = art.getValue("indices$id")
            samples.indices.all { i ->
                val x = samples[i] % 32
                val y = samples[i] / 32
                val pair = ((data.getPixel(x, y) ushr 24) shl 8) or (data.getPixel(x+1, y) ushr 24)
                pair == values["player${slot}_$i"]
            }
        } ?: return null
        return art["portrait$index"]
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun line(x: Int, y: Int, u: Int, v: Int, width: Float, color: Long) {
            ink.color = color.toInt()
            ink.strokeWidth = width
            c.drawLine(x.toFloat(), y.toFloat(), u.toFloat(), v.toFloat(), ink)
        }
        // Court, service boxes and net behind the two timber posts.
        ink.color = 0xff328966.toInt()
        val edges = c.clipBounds
        c.drawRect(edges.left.toFloat(), 0f, edges.right.toFloat(), 1080f, ink)
        for (sign in intArrayOf(-1, 1)) {
            line(620+sign*325, 0, 620+sign*740, 1080, 11f, 0xfffff6ce)
            line(620+sign*255, 0, 620+sign*580, 1080, 11f, 0xfffff6ce)
        }
        line(17, 986, 1223, 986, 11f, 0xfffff6ce)
        line(620, 0, 620, 986, 11f, 0xfffff6ce)
        for (y in 48..154 step 15) line(edges.left,y,edges.right,y,3f,0xff143e40)
        for (x in edges.left..edges.right step 15) line(x,48,x,154,3f,0xff143e40)
        line(edges.left,48,edges.right,48,15f,0xfffff6ce)
        for (x in intArrayOf(239,1001)) {
            line(x,700,x,1080,86f,0xff573421)
            line(x-5,700,x-5,1080,60f,0xffac6933)
            line(x-22,700,x-22,1080,10f,0xffefb558)
        }

        // Keep the game's painted divider and captions. Omit the unverified sets column.
        val board = art.getValue("board")
        val bands = PageStrip(c,ink)
        fun band(top: Int, bottom: Int, y: Float, end: Float) {
            bands.tile(board,8f,y,464f,end-y,Rect(0,top,99,bottom))
            bands.tile(board,472f,y,760f,end-y,Rect(99,top,296,bottom))
        }
        band(0,28,134f,274f)
        band(28,58,274f,539f)
        band(58,96,539f,868f)
        band(96,107,868f,923f)
        bands.draw(620f)

        // Re-space the two verified captions on a clean strip of the same felt.
        c.drawBitmap(board, Rect(104,32,270,48), RectF(473f,210f,1120f,280f), ink)
        c.drawBitmap(board, Rect(146,14,201,28), RectF(502f,204f,756f,274f), ink)
        c.drawBitmap(board, Rect(210,16,266,28), RectF(818f,209f,1082f,269f), ink)

        val count = values.getValue("players")
        val faces = (0 until count).map { portrait(it,art,values) }
        if (faces.any { it == null }) return
        for (slot in faces.indices) {
            val x = if (count == 2) 241f else if (slot < 2) 155f else 327f
            val y = if (slot % 2 == 0) 402f else 714f
            val w = if (count == 2) 136f else 78f
            val portrait = faces[slot]!!
            val start = PageInk.start(portrait,x,2*w)
            c.drawBitmap(portrait, null, RectF(start,y-w*.75f,start+2*w,y+w*.75f), ink)
        }
    }
}
