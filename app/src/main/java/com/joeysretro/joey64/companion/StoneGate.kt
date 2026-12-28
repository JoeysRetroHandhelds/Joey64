package com.joeysretro.joey64.companion

import android.graphics.*

internal object StoneGate {
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Color.BLACK)
        fun tile(key:String,x:Float,y:Float,scale:Float) {
            val im=art.getValue("@padded/"+key)
            val w=im.width*scale/2
            val h=im.height*scale/2
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),p)
        }
        val wall=art.getValue("arch")
        val size=maxOf(1080f*40/43,c.clipBounds.width().toFloat())
        c.drawBitmap(wall,null,RectF(620-size/2,0f,620+size/2,size*43/40),p)
        c.drawColor(0x60000000)
        val clock=values.getValue("clock").toString().padStart(2,'0')
        val left=clock[0].toString()
        val right=clock[1].toString()
        tile(left,604f-art.getValue(right).width*8.5f,163f,17f)
        tile(right,636f+art.getValue(left).width*8.5f,163f,17f)
        repeat(2) { i ->
            val y=403f+382*i
            tile(if(i==0) "W" else "V",620f,y,11f)
            val health=values.getValue(if(i==0) "warhead" else "voodoo")
            c.save()
            c.translate(620f,y+160)
            if(i==0) c.scale(-1f,1f)
            tile("green",0f,0f,9.5f)
            if (health<4096) {
                c.save()
                c.clipRect(-513f+1026f*health/4096,-68f,558f,68f)
                tile("lost",0f,0f,9.5f)
                c.restore()
            }
            tile("rim",0f,0f,9.5f)
            c.restore()
        }
    }
}
