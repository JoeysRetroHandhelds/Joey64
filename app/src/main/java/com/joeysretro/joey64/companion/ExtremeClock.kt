package com.joeysretro.joey64.companion

import android.graphics.*

internal object ExtremeClock {
    private class Stage(val c: Canvas) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun box(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            p.color = rgb or Color.BLACK
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun frame(l:Int,t:Int,r:Int,b:Int) {
            box(l-17,t-17,r+17,b+17,0x090617)
            box(l-12,t-12,r+12,b+12,0x524676)
            box(l-8,t-8,r+8,b+8,0x9998c0)
            box(l-4,t-4,r+4,b+4,0x332758)
            box(l,t,r,b,0x05040b)
            for (x in listOf(l-8,r+8)) for (y in listOf(t-8,b+8)) {
                p.color = Color.rgb(33,30,47)
                c.drawCircle(x.toFloat(),y.toFloat(),5f,p)
            }
        }
        fun ring() {
            box(-360,0,1600,1080,0x170b2e)
            val fence=Path()
            for (i in -1500..2800 step 54) {
                fence.moveTo(i.toFloat(),0f)
                fence.lineTo(i+1080f,1080f)
                fence.moveTo(i.toFloat(),0f)
                fence.lineTo(i-1080f,1080f)
            }
            p.color=Color.rgb(58,31,83)
            p.style=Paint.Style.STROKE
            p.strokeWidth=5f
            c.drawPath(fence,p)
            p.style=Paint.Style.FILL
            for (y in listOf(253,529,805)) {
                box(-360,y,1600,y+29,0x040409)
                box(-360,y+4,1600,y+9,0x544873)
                box(-360,y+10,1600,y+16,0x272233)
            }
        }
    }

    fun title(c:Canvas,mark:Bitmap) = with(Stage(c)) {
        ring()
        // The menu is 512 by 240 displayed at 4:3. Restore its pixel aspect.
        fun strip(src: Rect, top:Int, width:Int, height:Int) {
            val left=620-width/2
            frame(left-10,top-10,left+width+10,top+height+10)
            // Continue the menu fence underneath the omitted animated cursor.
            if (top == 181) {
                c.drawBitmap(mark,Rect(112,90,153,98),RectF(225f,748f,364f,792f),p)
            }
            c.drawBitmap(mark,src,RectF(left.toFloat(),top.toFloat(),left+width.toFloat(),top+height.toFloat()),p)
        }
        strip(Rect(30,13,484,27),64,1090,54)
        strip(Rect(147,27,381,140),181,790,611)
        strip(Rect(28,141,491,185),854,1100,167)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) = with(Stage(c)) {
        ring()
        frame(86,115,1154,536)
        val stamp=art.getValue("@padded/stamp")
        c.drawBitmap(stamp,null,RectF(100f,124f,1140f,524f),p)
        frame(86,633,1154,965)
        val seconds=values.getValue("seconds")
        val label=(seconds/60).toString().padStart(2,'0')+":"+(seconds%60).toString().padStart(2,'0')
        for (i in label.indices) {
            val colon=i==2
            val im=art.getValue("@padded/"+if (colon) "colon" else label[i].toString())
            val x=620f+(i-2)*204
            val w=im.width*8f
            val h=im.height*11f
            c.drawBitmap(im,null,RectF(x-w,799f-h,x+w,799f+h),p)
        }
    }
}
