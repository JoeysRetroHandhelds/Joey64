package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.abs

internal object Nagano {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        fun flag(side: String): Bitmap? {
            val team = values.getValue(side)
            if (values[side+"Roster"] != 0x802571c8.toInt()+94*team) return null
            return art["club$team"]
        }
        val left = flag("left") ?: return
        val right = flag("right") ?: return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun stamp(tile: Bitmap, x: Float, y: Float, scale: Float) {
            val w = tile.width*scale/2
            val h = tile.height*scale/2
            val start = PageInk.start(tile,x,2*w)
            c.drawBitmap(tile,null,RectF(start,y-h,start+2*w,y+h),paint)
        }
        for (i in -4..4) for (j in 0..3) {
            stamp(art.getValue("BKTILE"),620f+280*i,140f+280*j,3.5f)
        }
        stamp(art.getValue("NAGANO"),620f,283f,5.5f)
        for (x in listOf(204f,1036f)) {
            stamp(art.getValue("STORCH"),x,381f,4f)
            stamp(art.getValue("STORCH01"),x,173f,4f)
            paint.color = 0xffddb301.toInt()
            c.drawRect(x-162f,680f,x+162f,902f,paint)
            stamp(if (x<620) left else right,x,791f,6.5f)
        }
        // The scoreboard uses consecutive 32-byte sprite descriptors.
        val label = values.getValue("rinkPeriod")-0x802666b0.toInt()
        if (label !in 0..64 || label%32 != 0) return
        var seconds = 0
        for (i in 0..3) {
            val offset = values.getValue("digit"+i)-0x80266710.toInt()
            if (offset%32 != 0) return
            val digit = offset/32
            if (digit==10 && i==0) continue // blank leading minute
            if (digit !in 0..9 || (i==2 && digit>5)) return
            seconds += digit * when (i) { 0 -> 600; 1 -> 60; 2 -> 10; else -> 1 }
        }
        if (seconds>1200 || abs(seconds-Float.fromBits(values.getValue("clockBits")).toInt())>1) return
        RinkBoard.clock(c,art,label/32,seconds,paint)
    }
}
