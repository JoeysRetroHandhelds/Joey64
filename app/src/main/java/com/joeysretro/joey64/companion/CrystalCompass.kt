package com.joeysretro.joey64.companion

import android.graphics.*

internal object CrystalCompass {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(166,0,326,94),RectF(0f,0f,1240f,900f),p)
        // The opening camera looks across the meadow at two rows of cliff tiles.
        for (i in 0..4) {
            val x=248f*i
            c.drawBitmap(image,Rect(128,278,192,342),RectF(x,880f,x+249f,1080f),p)
        }
        val ridge=intArrayOf(545,480,565,698,680,736,718)
        val w=1240f/6
        val upper=Rect(0,278,64,342)
        val lower=Rect(64,278,128,342)
        c.save()
        c.clipRect(0f,0f,1240f,902f)
        for (i in 0..5) {
            c.save()
            c.translate(i*w,ridge[i].toFloat())
            c.skew(0f,(ridge[i+1]-ridge[i])/w)
            c.scale(1f,-1f)
            c.drawBitmap(image,upper,RectF(0f,-205f,w+1f,0f),p)
            c.drawBitmap(image,lower,RectF(0f,-432f,w+1f,-204f),p)
            c.restore()
        }
        c.restore()
        c.drawCenteredImage(image,Rect(0,160,344,278),620f,75f,1152f,394f,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        // Forest clearing from the same bank as the live compass.
        fun scene(key:String,x:Float,top:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,top,x+w,top+h),p)
        }
        scene("canopy",0f,0f,1240f,772f)
        for (i in 0..4) {
            scene(if (i%2==0) "grove" else "brush",248f*i,498f,249f,256f)
            scene("grass",248f*i,752f,249f,328f)
        }
        scene("rocks",0f,492f,280f,262f)
        scene("rocks",960f,492f,280f,262f)
        c.drawBitmap(art.getValue("dial"),null,RectF(44f,44f,1196f,716f),p)
        c.drawBitmap(art.getValue("star"),null,RectF(764f,212f,1052f,500f),p)
        c.save()
        c.translate(320f,356f)
        c.rotate(v.getValue("heading").toFloat())
        c.drawBitmap(art.getValue("hand"),null,RectF(-48f,-144f,48f,144f),p)
        c.restore()
        val line=PageStrip(c,p)
        line.tile(art.getValue("gem"),0f,751f,288f,288f)
        // The counter is always three places, even before the first pickup.
        v.getValue("crystals").toString().padStart(3,'0').forEachIndexed { i,ch ->
            val y=ch.digitToInt()*16
            val x=302f+i*208f
            line.tile(art.getValue("digits"),x,791f,208f,208f,Rect(0,y,16,y+16))
        }
        line.draw(620f)
    }
}
