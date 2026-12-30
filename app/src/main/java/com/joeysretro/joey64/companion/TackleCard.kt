package com.joeysretro.joey64.companion

import android.graphics.*

internal object TackleCard {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // The last visible tile reaches the end of the card once it has slid into view.
    fun card(lastTile:Int)=when (lastTile) {
        0xd800 -> 1
        0x2900 -> 2
        0x7a00 -> 3
        0xcb00 -> 4
        else -> error("Incomplete tackle card")
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val id=card(v.getValue("lastTile"))
        val p=Paint()
        for (y in 0..3) for (x in 0..3) {
            val tile=art.getValue("card${id}_${y*4+x}")
            val left=x*64
            val top=y*32
            c.drawBitmap(tile,null,RectF(left*6.2f,top*10.8f,
                (left+tile.width)*6.2f,(top+tile.height)*10.8f),p)
        }
    }
}
