package com.joeysretro.joey64.companion

import android.graphics.*

internal object SumoEdit {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(Color.BLACK)
        for (y in 0..8) for (x in 0..9) {
            c.drawBitmap(image,Rect(0,88,32,112),RectF(x*128f,y*128f,x*128f+128,y*128f+128),p)
        }
        c.drawCenteredImage(image,Rect(0,0,288,84),620f,372f,1152f,336f,p)
    }

    // Each end of the meter grows away from the centre. Extract the quarter-pixel
    // rectangle coordinates only when both commands retain their original Y values.
    fun meters(v:Map<String,Int>):Pair<Int,Int>? {
        val left=v["pushLeft"] ?: return null
        val right=v["pushRight"] ?: return null
        if (left and 0x3fff != 0x7c || right and 0x3fff != 0xb0) return null
        val a=130-(left ushr 14)
        val b=((right ushr 14) and 1023)-190
        return if (a in 1..100 && b in 1..100) a to b else null
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val levels=meters(v) ?: return
        fun tint(key:String)=(v.getValue(key)-0xf00d0e0)/32
        SumoRing.board(c,art,levels,tint("leftTint") to tint("rightTint"))
    }
}
