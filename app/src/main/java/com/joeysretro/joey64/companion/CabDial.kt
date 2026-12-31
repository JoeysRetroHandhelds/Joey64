package com.joeysretro.joey64.companion

import android.graphics.*

internal object CabDial {
    fun title(c:Canvas,image:Bitmap) {
        // Keep the train and the entire mark above the flashing start prompt.
        c.drawBitmap(image,Rect(26,12,548,296),RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun image(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        c.drawColor(Color.BLACK)
        c.drawCenteredImage(art.getValue("dial"),null,620f,-10f,704f,704f,p)
        // The simulation stores metres per second. The dial spans 0..120 km/h.
        val speed=Float.fromBits(v.getValue("speed"))*3.6f
        c.save()
        c.translate(620f,342f)
        c.rotate((speed-60f)*2.25f)
        p.color=Color.BLACK
        c.drawRect(-9f,-213f,9f,-92f,p)
        c.restore()

        val distance=PageStrip(c,p)
        distance.tile(art.getValue("pass"),108f,699f,448f,112f)
        distance.tile(art.getValue("left"),636f,699f,112f,112f)
        v.getValue("meters").toString().reversed().forEachIndexed { i,ch ->
            distance.tile(art.getValue(ch.toString()),969f-64f*i,699f,56f,112f)
        }
        distance.tile(art.getValue("m"),1020f,699f,112f,112f)
        distance.draw(620f)

        fun clock(label:String,prefix:String,ticks:Int,cx:Float,width:Float) {
            image(label,cx-width/2,863f,width,48f)
            val seconds=ticks/20
            val row=PageStrip(c,p)
            var x=0f
            for (unit in intArrayOf(3600,60,1)) {
                if (unit!=3600) {
                    row.tile(art.getValue(prefix+"10"),x,944f,36f,72f)
                    x+=36f
                }
                val pair=seconds/unit%60
                row.tile(art.getValue(prefix+(pair/10)),x,944f,72f,72f)
                row.tile(art.getValue(prefix+(pair%10)),x+72f,944f,72f,72f)
                x+=144f
            }
            row.draw(cx)
        }
        clock("next","n",v.getValue("due"),328f,336f)
        clock("now","y",v.getValue("clock"),912f,240f)
    }
}
