package com.joeysretro.joey64.companion

import android.graphics.*

internal object StageMeter {
    private val lights=arrayOf("pink","green","light")

    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // This mode shows the judgement, with no numeric score in the HUD.
    fun judgement(v:Map<String,Int>):Int? {
        for (i in 0..6) if (v["segment$i"]==0x8033c5e8.toInt()) {
            return when(v["result$i"]) {
                0x06002200 -> 0
                0x060022f8 -> 1
                0x060023f0 -> 2
                0x060025e0 -> 3
                else -> null
            }
        }
        return null
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("night"),null,RectF(0f,0f,1240f,1080f),p)
        fun tile(key:String,l:Float,t:Float,w:Float,h:Float) {
            c.save()
            c.translate(l,t+h)
            c.scale(1f,-1f)
            c.drawBitmap(art.getValue(key),null,RectF(0f,0f,w,h),p)
            c.restore()
        }
        for (i in 0..3) {
            tile("steps",310f*i,870f,311f,210f)
            tile("truss",310f*i,156f,311f,110f)
        }
        for (i in 0..7) tile(lights[i%3],48f+152*i,189f,80f,80f)
        tile("speaker",0f,742f,338f,338f)
        tile("speaker",902f,742f,338f,338f)
        c.drawColor(0x580e0937)
        // The original gauge has 26 positions, eight source pixels each.
        c.drawBitmap(art.getValue("rim"),Rect(10,0,128,20),RectF(30f,20f,1210f,160f),p)
        val bar=art.getValue("meter")
        val w=v.getValue("level")*8
        p.alpha=62
        c.drawBitmap(bar,Rect(0,0,208,11),RectF(100f,58f,1140f,113f),p)
        p.alpha=255
        c.drawBitmap(bar,Rect(0,0,w,11),RectF(100f,58f,100f+w*5,113f),p)
        fun arrow(i:Int,mask:Int,x:Float,y:Float) {
            val down=v.getValue("buttons") and mask!=0
            p.alpha=if (down) 255 else 190
            val r=if (down) 153f else 132f
            c.drawBitmap(art.getValue(i.toString()),null,RectF(x-r,y-r,x+r,y+r),p)
        }
        arrow(0,2,168f,607f)
        arrow(1,8,620f,348f)
        arrow(2,4,620f,872f)
        arrow(3,1,1072f,607f)
        p.alpha=255
        judgement(v)?.let { i ->
            val mark=art.getValue("mark$i")
            val w=mark.width*4.5f
            tile("mark$i",PageInk.start(mark,620f,w),548f,w,117f)
        }
    }
}
