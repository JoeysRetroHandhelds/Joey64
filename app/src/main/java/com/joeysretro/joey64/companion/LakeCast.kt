package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object LakeCast {
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p=Paint(3)
        val water=android.graphics.Rect(43,80,95,106)
        for(i in -2..1) for(j in 0..3) {
            c.save()
            val x=620f+i*480
            val y=j*270f
            c.scale(if(i%2==0) 1f else -1f,if(j%2==0) 1f else -1f,x+240,y+135)
            c.drawBitmap(mark,water,RectF(x,y,x+480,y+270),p)
            c.restore()
        }
        val w=minOf(756f,620f-c.clipBounds.left)
        val h=w*5/7
        p.color=0xff102942.toInt()
        c.drawRect(605-w,525-h,635+w,555+h,p)
        p.color=0xffe5b046.toInt()
        c.drawRect(611-w,531-h,629+w,549+h,p)
        p.color=0xff102942.toInt()
        c.drawRect(616-w,536-h,624+w,544+h,p)
        c.drawBitmap(mark,null,RectF(620-w,540-h,620+w,540+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>, plane: IntArray?) {
        if(plane==null || plane.size<1281) return
        val p=Paint(3)
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        for(i in -2..1) for(j in 0..1) {
            c.save()
            val x=620f+i*540
            val y=j*540f
            c.scale(if(i%2==0) 1f else -1f,if(j%2==0) 1f else -1f,x+270,y+270)
            tile("lake",x,y,540f,540f)
            c.restore()
        }
        tile("weed",-340f,380f,390f,780f)
        tile("grass",-95f,435f,330f,660f)
        tile("weed",990f,404f,380f,760f)
        tile("grass",1270f,280f,410f,820f)
        val side=175f-c.clipBounds.left
        c.drawCenteredImage(art.getValue("bass"),null,175f-side/2,73f,side,side*31/52,p)
        c.drawCenteredImage(art.getValue("bait"),null,1065f+side/2,73f,side,side*37/60,p)

        // The HUD uses a 48 x 56 I4 LCD. The game draws both scale and depth into it.
        val first=plane.size-1281
        val pixels=IntArray(48*56) { i ->
            val ink=(plane[first+i/8] ushr (28-4*(i%8))) and 15
            val light=15-ink
            (255 shl 24) or ((light*10) shl 16) or ((light*11) shl 8) or (light*8)
        }
        p.isFilterBitmap=false
        val lcd=Bitmap.createBitmap(pixels,48,56,Bitmap.Config.ARGB_8888)
        c.drawBitmap(lcd,null,RectF(260f,135f,980f,975f),p)
        p.isFilterBitmap=true
        fun edge(key:String,x:Float,y:Float,w:Int,h:Int) {
            c.drawBitmap(art.getValue(key),android.graphics.Rect(0,0,w,h),RectF(x,y,x+w*15,y+h*15),p)
        }
        p.color=0xff202124.toInt()
        c.drawRect(185f,1050f,1055f,1080f,p)
        edge("top",185f,15f,58,8)
        edge("left",185f,135f,5,56)
        edge("right",980f,135f,5,56)
        edge("bottom",185f,975f,58,6)
    }
}
