package com.joeysretro.joey64.companion

import android.graphics.*

internal object BellPocket {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        // These sky sections overlap by a texel at each seam.
        for (i in 0..1) {
            val x=88*i
            c.drawBitmap(image,Rect(x+1,1,x+87,61),RectF(620f*i,0f,620f*i+621f,761f),p)
        }
        c.drawColor(0x488ecdf0)
        // The sea uses one repeating tile, foreshortened towards the horizon.
        val sea=Rect(0,200,32,232)
        var top=760f
        for (h in intArrayOf(25,39,58,88,130)) {
            val w=3f*h
            var x=-w/2
            while (x<1240f) {
                c.drawBitmap(image,sea,RectF(x,top,x+w+1,top+h+1),p)
                x+=w
            }
            top+=h
        }
        c.drawBitmap(image,Rect(0,62,256,200),RectF(44f,80f,1196f,701f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun landscape(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        for (i in 0..1) {
            c.drawBitmap(art.getValue("sky$i"),Rect(1,1,87,61),
                RectF(i*620f,0f,i*620f+621f,742f),p)
        }
        for (i in 0..3) landscape("meadow",310f*i,684f,311f,396f)
        // Keep the bottom of the portrait behind the flowers as the player rises.
        val rise=(Float.fromBits(v.getValue("height"))-101f).coerceIn(-20f,60f)
        fun stamp(key:String,x:Float,top:Float,w:Float,h:Float) {
            c.drawCenteredImage(art.getValue(key),null,x,top,w,h,p)
        }
        stamp("portrait${v.getValue("face")}",620f,103f-rise,736f,644f)
        for (i in 0..7) landscape("flowers",155f*i,682f,156f,84f)
        val digit=(v.getValue("digit")-0x801cfed0.toInt())/256
        stamp("heart",246f,779f,278f,278f)
        stamp("bell",620f,804f,226f,226f)
        stamp(digit.toString(),994f,779f,278f,278f)
    }
}
