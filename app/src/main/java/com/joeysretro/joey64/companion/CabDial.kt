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
        image("dial",268f,-10f,704f,704f)
        // The simulation stores metres per second. The dial spans 0..120 km/h.
        val speed=Float.fromBits(v.getValue("speed"))*3.6f
        c.save()
        c.translate(620f,342f)
        c.rotate((speed-60f)*2.25f)
        p.color=Color.BLACK
        c.drawRect(-9f,-213f,9f,-92f,p)
        c.restore()

        image("pass",108f,699f,448f,112f)
        image("left",636f,699f,112f,112f)
        v.getValue("meters").toString().reversed().forEachIndexed { i,ch ->
            image(ch.toString(),969f-64f*i,699f,56f,112f)
        }
        image("m",1020f,699f,112f,112f)

        fun clock(label:String,prefix:String,ticks:Int,cx:Float,width:Float) {
            image(label,cx-width/2,863f,width,48f)
            val seconds=ticks/20
            var x=cx-252f
            for (unit in intArrayOf(3600,60,1)) {
                if (unit!=3600) {
                    image(prefix+"10",x,944f,36f,72f)
                    x+=36f
                }
                val pair=seconds/unit%60
                image(prefix+(pair/10),x,944f,72f,72f)
                image(prefix+(pair%10),x+72f,944f,72f,72f)
                x+=144f
            }
        }
        clock("next","n",v.getValue("due"),328f,336f)
        clock("now","y",v.getValue("clock"),912f,240f)
    }
}
