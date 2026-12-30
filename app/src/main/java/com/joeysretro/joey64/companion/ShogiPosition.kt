package com.joeysretro.joey64.companion

import android.graphics.*

internal object ShogiPosition {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // The search board can contain trial moves. Read the game's circular list of
    // piece sprites instead. It draws squares in row order, then the two hands.
    fun pieces(v:Map<String,Int>):Map<Int,Int>? {
        val head=v.getValue("shogiHead")
        if (head !in 1..99) return null
        val result=mutableMapOf<Int,Int>()
        var last=81
        for (step in 1..41) {
            val slot=(head+98-step)%99+1
            val x=v.getValue("x$slot")
            val y=v.getValue("y$slot")
            if (x !in 320..896) {
                if (result.isEmpty()) continue
                if (step!=41) return null
                break
            }
            // Leave a moving piece to the game until it reaches its square.
            if (x !in 352..864 || y !in 104..712 || (x-352)%64!=0 || (y-104)%76!=0) return null
            val square=(y-104)/76*9+(x-352)/64
            if (step==41) {
                if (square<last) return null
                break
            }
            if (square>=last) return null
            val offset=v.getValue("tile$slot")-0xc10
            if (offset !in 0 until 30*192 || offset%192!=0) return null
            result[square]=offset/192
            last=square
        }
        if (result.size !in 2..40) return null
        if (result.values.count { it==7 || it==14 }!=1) return null
        if (result.values.count { it==22 || it==29 }!=1) return null
        return result
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val board=pieces(v) ?: return
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("board"),Rect(77,14,242,208),RectF(0f,0f,1240f,1080f),p)
        for ((square,piece) in board) {
            val left=(10+16*(square%9))*1240f/165
            val top=(12+19*(square/9))*1080f/194
            c.drawBitmap(art.getValue("piece$piece"),null,
                RectF(left,top,left+16*1240f/165,top+18*1080f/194),p)
        }
    }
}
