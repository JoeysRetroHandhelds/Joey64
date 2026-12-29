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
        fun stamp(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),p)
        }
        c.drawColor(art.getValue("face0").getPixel(0,0))
        // Rise with the player's world height in the opening clearing.
        val rise=(Float.fromBits(v.getValue("height"))-101f).coerceIn(-20f,60f)*3f
        for (i in 0..3) stamp("face$i",468f+304*(i/2),352f+304*(i%2)-rise,304f,304f)
        val nose=art.getValue("nose")
        c.drawBitmap(nose,Rect(31,20,33,21),RectF(601f,338f-rise,639f,354f-rise),p)
        c.drawBitmap(nose,Rect(30,21,34,24),RectF(582f,353f-rise,658f,400f-rise),p)
        c.drawBitmap(nose,Rect(31,24,33,25),RectF(601f,399f-rise,639f,415f-rise),p)
        // The last two face tiles end on a flat seam. Continue their edge
        // down to the collar using the same final scanline.
        for (i in 0..1) for (j in 0..5) {
            val width=94f-j*j*2.8f
            val x=if(i==0)620f-width else 620f
            val y=807f-rise+j*4f
            c.drawBitmap(art.getValue(if(i==0)"face1" else "face3"),
                if(i==0)Rect(44,63,64,64) else Rect(0,63,20,64),
                RectF(x,y,x+width,y+5f),p)
        }
        stamp("bell",620f,929f-rise,176f,176f)
        stamp("heart",233f,862f,294f,294f)
        // The HUD display list points at one of ten consecutive CI8 digits.
        val digit=(v.getValue("digit")-0x801cfed0.toInt())/256
        stamp(digit.toString(),1007f,862f,294f,294f)
    }
}
