package com.joeysretro.joey64.companion

import android.graphics.*

internal object KingInning {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(240,0,272,16),RectF(0f,0f,1240f,1080f),p)
        c.drawCenteredImage(image,Rect(0,0,240,160),620f,140f,1200f,800f,p)
        for (i in 0..11) {
            val x=50f+(i%6)*196
            val y=if (i<6) 18f else 902f
            c.drawBitmap(image,Rect(i*24,160,i*24+24,184),RectF(x,y,x+160,y+160),p)
        }
    }

    // The game puts a number of two digits in the place of one.
    fun digits(value:Int)=value.toString().map { "d$it" }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint()
        val dst=RectF()
        fun put(key:String,x:Float,y:Float,w:Float,h:Float) {
            dst.set(x,y,x+w,y+h)
            c.drawBitmap(art.getValue(key),null,dst,p)
        }
        put("halo",0f,0f,1240f,1080f)
        for (x in 0..3) put("field",x*310f,770f,310f,310f)
        for (i in 0..5) {
            val y=if (i<3) 156f else 636f
            put("panel$i",20f+(i%3)*400f,y,400f,if (i<3) 480f else 240f)
        }
        fun PageStrip.number(value:Int,x:Float,y:Float,size:Float) {
            val keys=digits(value)
            val w=size/keys.size
            keys.forEachIndexed { i,key -> tile(art.getValue(key),x+i*w,y,w,size) }
        }
        val header=PageStrip(c,p)
        header.number(v.getValue("inning")+1,272f,174f,232f)
        header.tile(art.getValue("round"),506f,174f,232f,232f)
        if (v.getValue("half")==0) header.tile(art.getValue("top"),754f,174f,232f,232f)
        else {
            header.tile(art.getValue("last0"),754f,174f,116f,232f)
            header.tile(art.getValue("last1"),870f,174f,116f,232f)
        }
        header.draw(620f)
        put("club${v.getValue("awayClub")}",68f,438f,288f,288f)
        put("club${v.getValue("homeClub")}",884f,438f,288f,288f)
        val score=PageStrip(c,p)
        score.number(v.getValue("away"),348f,460f,216f)
        score.tile(art.getValue("dash"),566f,460f,108f,216f)
        score.number(v.getValue("home"),676f,460f,216f)
        score.draw(620f)
    }
}
