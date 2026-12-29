package com.joeysretro.joey64.companion

import android.graphics.*

internal object BellPocket {
    fun title(c:Canvas,image:Bitmap) {
        c.drawColor(0xff81ccf8.toInt())
        c.drawBitmap(image,null,RectF(44f,230f,1196f,851f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun stamp(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),p)
        }
        c.drawColor(art.getValue("face0").getPixel(0,0))
        // Rise with the player's world height in the opening clearing.
        val rise=(Float.fromBits(v.getValue("height"))-101f).coerceIn(-20f,60f)*3f
        for (i in 0..3) stamp("face$i",460f+320*(i/2),350f+320*(i%2)-rise,320f,320f)
        c.drawBitmap(art.getValue("nose"),Rect(30,20,34,25),RectF(580f,335f-rise,660f,416f-rise),p)
        stamp("bell",620f,850f-rise,216f,216f)
        stamp("heart",233f,862f,294f,294f)
        // The HUD display list points at one of ten consecutive CI8 digits.
        val digit=(v.getValue("digit")-0x801cfed0.toInt())/256
        stamp(digit.toString(),1007f,862f,294f,294f)
    }
}
