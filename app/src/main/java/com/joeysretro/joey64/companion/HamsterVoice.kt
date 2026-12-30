package com.joeysretro.joey64.companion

import android.graphics.*

internal object HamsterVoice {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // The game draws the hand on either side of the hamster in depth order.
    fun slots(v:Map<String,Int>):Pair<String,String>? {
        val front=v["order"]==0x26c8
        val pet=if(front) "middle" else "last"
        if (front && v["lastId"]!=0x2e18 || !front && v["middleId"]!=0x2078) return null
        val bank=when(v["${pet}Id"]) {
            0x45c8,0xc618 -> 0x8036
            0xa758 -> 0x8037
            else -> return null
        }
        if (v["${pet}Bank"]!=bank) return null
        return pet to if(front) "last" else "first"
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val (pet,hand)=slots(v) ?: return
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(key:String,src:Rect?,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),src,RectF(x,y,x+w,y+h),p)
        }
        c.save()
        c.scale(1240f/272,1080f/192)
        put("cage",null,0f,0f,256f,192f)
        for(i in 0..2) put("e$i",Rect(0,0,16,64),256f,i*64f,16f,64f)
        put("water",Rect(32,0,64,56),186f,13f,32f,56f)
        put("food",Rect(0,24,48,48),105f,159f,58f,29f)
        fun marker(key:String,slot:String,tile:Int) {
            val x=v.getValue("${slot}X")/4f-22f
            val y=v.getValue("${slot}Y")/4f-24f
            put(key,Rect(tile,0,tile+32,32),x-4,y-4,42f,42f)
        }
        fun cursor()=marker("cursor",hand,v.getValue("${hand}Tile"))
        if(hand=="first") cursor()
        marker("pet",pet,0)
        if(hand=="last") cursor()
        c.restore()
    }
}
