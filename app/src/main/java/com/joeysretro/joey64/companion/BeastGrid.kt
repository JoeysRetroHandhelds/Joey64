package com.joeysretro.joey64.companion

import android.graphics.*

internal object BeastGrid {
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val seconds=values.getValue("seconds")
        if(seconds !in 0..99)return
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun rect(x:Int,y:Int,w:Int,h:Int,rgb:Int) {
            p.color=rgb or -0x1000000
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        fun dial(r:Int,rgb:Int) {
            p.color=rgb or -0x1000000
            c.drawOval(620f-r,540f-r,620f+r,540f+r,p)
        }
        rect(-341,0,1922,1080,0x010b03)
        for(i in -27..27)rect(619+i*36,0,2,1080,0x146525)
        for(i in 0..30)rect(-341,36*i-1,1922,2,0x146525)
        for(y in intArrayOf(18,1038)) {
            rect(-342,y-4,1924,32,0x060a07)
            rect(-342,y,1924,24,0x54565b)
            rect(-342,y+3,1924,12,0xb9bdc0)
            rect(-342,y+4,1924,4,0xf8f9f9)
        }
        // The original selection strip is a fixed roster, without a player cursor.
        for(i in 0..7) {
            val x=if(i<4)132 else 1108
            val y=180+i%4*240
            rect(x-99,y-118,198,236,0x030704)
            rect(x-95,y-114,190,228,0x757979)
            rect(x-92,y-111,184,222,0xe3e6e4)
            rect(x-88,y-107,176,214,0x050806)
            c.drawBitmap(art.getValue("face"+i),null,RectF(x-80f,y-100f,x+80f,y+100f),p)
        }
        dial(372,0x020603)
        dial(363,0x767880)
        dial(352,0xe5e5ea)
        dial(347,0x5a5d68)
        dial(336,0x111915)
        dial(288,0x728878)
        dial(282,0x020603)
        for(i in 0 until 60) {
            c.save()
            c.rotate(6f*i,620f,540f)
            val major=i%5==0
            val active=i*99<seconds*60
            val w=if(major)16 else 10
            rect(620-w/2,if(major)214 else 221,w,if(major)32 else 18,
                if(active) if(major)0xb7ff7b else 0x48dc72 else 0x385348)
            c.restore()
        }
        val a=art.getValue((seconds/10).toString())
        val b=art.getValue((seconds%10).toString())
        val gap=32
        val left=620-(13*(a.width+b.width)+gap)/2f
        fun digit(key:Int,x:Float) {
            val pic=art["@padded/"+key] ?: art.getValue(key.toString())
            val w=pic.width*6.5f
            val h=pic.height*6.5f
            c.drawBitmap(pic,null,RectF(x-w,540-h,x+w,540+h),p)
        }
        digit(seconds/10,left+6.5f*a.width)
        digit(seconds%10,left+13*a.width+gap+6.5f*b.width)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val half=maxOf(720f,c.clipBounds.width()/2f)
        c.drawBitmap(art.getValue("sky"),null,RectF(620-half,540-half*.75f,620+half,540+half*.75f),p)
        fun strip(b:Bitmap,cy:Float) {
            val w=b.width*2.2f
            val h=b.height*2.2f
            c.drawBitmap(b,null,RectF(620-w,cy-h,620+w,cy+h),p)
        }
        strip(art.getValue("top"),246f)
        strip(mark,510f)
        strip(art.getValue("base"),794f)
    }
}
