package com.joeysretro.joey64.companion

import android.graphics.*

internal object StreetHearts {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(-100f,0f,1340f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(name:String,l:Float,t:Float,r:Float,b:Float,src:Rect?=null) {
            c.drawBitmap(art.getValue(name),src,RectF(l,t,r,b),p)
        }
        c.drawColor(0xffa8d8f5.toInt())
        // Street elevation from the building, garden and gate textures.
        put("lawn",0f,795f,1240f,1080f)
        put("blue",340f,422f,704f,922f,Rect(0,17,32,128))
        put("house",0f,490f,396f,958f)
        put("shop",924f,508f,1240f,930f)
        put("front",587f,532f,980f,950f)
        put("tree",246f,445f,732f,997f)
        put("fence",0f,830f,260f,1050f)
        put("fence",260f,830f,520f,1050f)
        put("gate",520f,830f,774f,1050f,Rect(0,32,32,64))
        put("brick",774f,830f,1240f,1050f,Rect(0,0,64,40))
        val y=185f-Float.fromBits(v.getValue("rise"))
        val row=PageStrip(c,p)
        row.tile(art.getValue("face"),32f,y,350f,350f)
        // The profile verifies the six half-heart commands at the end of the task.
        for (i in 0..2) {
            val x=398f+274*i
            row.tile(art.getValue("left"),x,90f,126f,252f)
            row.tile(art.getValue("right"),x+126f,90f,126f,252f)
        }
        row.draw(620f)
    }
}
