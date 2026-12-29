package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** The bridge bout. The profile checks the stage palette and both name tiles. */
internal object StadiumBout {
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun tile(key:String,u:Int,v:Int,w:Int,h:Int,x:Float,y:Float,width:Float,height:Float) {
            c.drawBitmap(art.getValue(key),Rect(u,v,u+w,v+h),RectF(x,y,x+width,y+height),p)
        }
        c.drawColor(0xff0b0605.toInt())
        // The bridge occupies the second 48-line strip in the stage atlas.
        tile("sky",0,48,128,48,-20f,430f,1280f,480f)
        tile("faces",5,19,30,42,48f,48f,330f,462f)
        tile("faces",5,19,1,42,862f,48f,11f,462f)
        tile("faces",104,115,27,42,873f,48f,319f,462f)
        fun digit(key:String,x:Float) {
            val n=values.getValue(key)-52
            tile("clock",176+n%5*16,n/5*16,16,16,x,100f,192f,192f)
        }
        digit("tens",428f)
        digit("ones",620f)
        for(i in 0..3) {
            val x=412f+104*i
            if(values.getValue("win$i")==145) tile("frame",240,0,16,16,x,344f,104f,104f)
            else tile("won",16,0,16,16,x,344f,104f,104f)
        }
        tile("left",176,0,64,16,12f,514f,404f,101f)
        tile("right",144,0,48,16,872f,514f,308f,101f)
        for(side in 0..1) {
            c.save()
            if(side==1) {
                c.translate(1240f,0f)
                c.scale(-1f,1f)
            }
            // Both gauges fill from the centre. Stretch only the repeated centre tile.
            tile("frame",0,16,16,16,12f,874f,80f,192f)
            tile("frame",16,16,16,16,92f,874f,420f,192f)
            tile("frame",32,0,16,16,512f,874f,96f,192f)
            val hp=values.getValue(if(side==0) "lifeA" else "lifeB")
            p.color=0xff40f850.toInt()
            c.drawRect(560f-hp*4.7f,910f,560f,1006f,p)
            c.restore()
        }
    }
}
