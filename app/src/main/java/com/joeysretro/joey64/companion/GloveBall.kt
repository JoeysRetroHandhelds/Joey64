package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Glover's title meadow and the star rings from his file menu. */
internal object GloveBall {
    private val padded = WeakHashMap<Bitmap, Bitmap>()

    // Clear sampling border around the cartridge's tightly packed glyphs.
    private fun stamp(c: Canvas, p: Paint, src: Bitmap, x: Float, y: Float, scale: Float) {
        val b = padded.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
        val w = b.width*scale/2
        val h = b.height*scale/2
        c.drawBitmap(b,null,RectF(x-w,y-h,x+w,y+h),p)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val sky = art.getValue("clouds")
        val half = maxOf(960f,c.clipBounds.width()/2f+1)
        c.drawBitmap(sky,null,RectF(620-half,0f,620+half,765f),p)
        fun hill(x: Float, y: Float, tint: Int) {
            p.color = 0xff000000.toInt() or tint
            c.drawOval(x-1360,y,x+1360,y+960,p)
        }
        hill(90f,626f,0x65b425)
        hill(1290f,652f,0x489616)
        fun pine(x: Float, y: Float, h: Float) {
            p.color = 0xff62351a.toInt()
            c.drawRect(x-h*.048f,y-h*.27f,x+h*.048f,y,p)
            for (sign in listOf(-1,1)) {
                val face = Path().apply {
                    moveTo(x,y-h)
                    lineTo(x+sign*h*.24f,y-h*.22f)
                    lineTo(x,y-h*.16f)
                    close()
                }
                p.color = if (sign<0) 0xff286f18.toInt() else 0xff12420c.toInt()
                c.drawPath(face,p)
            }
        }
        if (c.clipBounds.width()>=1800) {
            pine(-178f,791f,336f)
            pine(1400f,770f,385f)
        }
        pine(126f,718f,168f)
        pine(1102f,754f,192f)

        hill(330f,725f,0x7bc824)
        hill(1130f,845f,0x58af16)
        stamp(c,p,mark,620f,320f,1100f/mark.width)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val half = c.clipBounds.width()/2f+1
        p.color = 0xff060831.toInt()
        c.drawRect(620-half,0f,620+half,1080f,p)
        p.color = 0xff0b2369.toInt()
        for (r in listOf(1000f,789f,606f,463f)) {
            c.drawCircle(620f,510f,r,p)
            p.color = 0xff060831.toInt()
            c.drawCircle(620f,510f,r-45,p)
            p.color = 0xff0b2369.toInt()
        }
        val star = Path().apply {
            for (i in 0..9) {
                val radius = if (i%2==0) 363f else 173f
                val angle = Math.PI*i/5
                val x = 620f+radius*kotlin.math.sin(angle).toFloat()
                val y = 510f-radius*kotlin.math.cos(angle).toFloat()
                if (i==0) moveTo(x,y) else lineTo(x,y)
            }
            close()
        }
        c.drawPath(star,p)
        for (j in -1..1) {
            val key = if (j+1<values.getValue("health")) "heart" else "empty"
            if (key=="empty") {
                p.alpha = 108
                stamp(c,p,art.getValue("heart"),627f+260*j,151f+66*j*j,14f)
                p.alpha = 255
            }
            stamp(c,p,art.getValue(key),627f+260*j,151f+66*j*j,14f)
        }
        for (side in listOf(-1,1)) {
            stamp(c,p,art.getValue("ball"),620f+side*498,497f,8.5f)
        }
        fun line(text: String, y: Float, scale: Float, gap: Float, withHand: Boolean = false) {
            val glyphs = text.map { art.getValue(it.toString()) }
            val prefix = if (withHand) 288f else 0f
            val width = prefix+glyphs.sumOf { it.width }*scale+gap*(glyphs.size-1)
            var x = 620f-width/2
            if (withHand) {
                stamp(c,p,art.getValue("hand"),x+130,y,10f)
                x += prefix
            }
            for (b in glyphs) {
                val w = b.width*scale
                stamp(c,p,b,x+w/2,y,scale)
                x += w+gap
            }
        }
        line("x"+values.getValue("lives"),501f,7.4f,22f,true)
        line("SCORE",748f,5.5f,14f)
        line(values.getValue("score").toString(),932f,6.2f,14f)
    }
}
