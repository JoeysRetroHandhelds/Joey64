package com.joeysretro.joey64.companion

import android.graphics.*

/** Greece field map and the orbital title screen. */
internal object HarvestAtlas {
    // Keep the tile margins intact. The resident terrain profile carries one title bitmap.
    fun pack(layers: Map<String,Bitmap>): Bitmap {
        val pixels = IntArray(320*368)
        fun row(key: String, y: Int, columns: Int) {
            val strip = layers.getValue(key)
            for (x in 0 until columns) {
                strip.getPixels(pixels,y*320+x*32,320,0,x*32,32,32)
            }
        }
        for (i in 0..7) row("sky$i",i*32,10)
        for (i in 0..1) {
            row("world$i",240+i*32,10)
            row(if (i==0) "logo" else "logo1",304+i*32,3)
        }
        return Bitmap.createBitmap(pixels,320,368,Bitmap.Config.ARGB_8888)
    }

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val w = maxOf(720f,c.clipBounds.width()/2f)
        val h = w*.75f
        c.drawBitmap(mark,Rect(0,0,320,240),RectF(620-w,540-h,620+w,540+h),p)
        c.drawBitmap(mark,Rect(0,240,320,304),RectF(620-w,1080-.4f*w,620+w,1080f),p)
        c.drawBitmap(mark,Rect(0,304,96,368),RectF(92f,48f,1148f,752f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val terrain = art["land"]?.takeIf { values["@terrain"] == 1 }
        val w = c.clipBounds.width()/2f
        val black = 0xff080b1c.toInt()
        val lime = 0xff91ff5e.toInt()
        fun rect(l: Float, t: Float, r: Float, b: Float, color: Int) {
            p.setColor(color)
            c.drawRect(l,t,r,b,p)
        }
        fun disc(x: Float, y: Float, radius: Float, color: Int) {
            p.setColor(color)
            c.drawCircle(x,y,radius,p)
        }
        // The starting region occupies columns 32..159 of the survey.
        if (terrain != null) c.drawBitmap(terrain,Rect(32,0,160,128),RectF(-340f,-420f,1580f,1500f),p)
        c.drawColor(0xe10c0921.toInt())
        for (i in 0..53) rect(620-w,i*20f,620+w,i*20f+2,0x45080210)
        for (side in listOf(-1,1)) {
            val x = 620+side*554f
            for (y in listOf(80f,1000f)) {
                rect(620-w,y-3,620+w,y+3,0xff31284b.toInt())
                rect(620-w,y-2,620+w,y,0xff685a82.toInt())
            }
            rect(x-7,82f,x+7,998f,black)
            rect(x-3,82f,x+3,998f,0xff45606b.toInt())
            for (i in 0..12) {
                val y = 204f+i*56
                disc(x,y,13f,black)
                disc(x,y,9f,0xff267460.toInt())
                disc(x-2,y-3,4f,0xff97eaab.toInt())
            }
        }
        fun frame(d: Float, color: Int) {
            val l = 140-d
            val r = 1100+d
            val t = 60-d
            val b = 1020+d
            c.drawPath(Path().apply {
                moveTo(140f,t); lineTo(1100f,t); lineTo(r,60f); lineTo(r,1020f)
                lineTo(1100f,b); lineTo(140f,b); lineTo(l,1020f); lineTo(l,60f); close()
            },p.apply { setColor(color) })
        }
        frame(42f,black)
        frame(36f,0xff776c98.toInt())
        frame(30f,0xff322052.toInt())
        frame(17f,0xff0c4338.toInt())
        frame(12f,0xff7dbb99.toInt())
        frame(8f,black)
        if (terrain != null) {
            c.drawBitmap(terrain,Rect(32,0,160,128),RectF(140f,60f,1100f,1020f),p)
        } else {
            rect(140f,60f,1100f,1020f,0xff103331.toInt())
            for (i in 1..31) {
                val off = i*30f
                rect(140+off,60f,141+off,1020f,0xff21514b.toInt())
                rect(140f,60+off,1100f,61+off,0xff21514b.toInt())
            }
        }
        for (i in 1..7) {
            val x = 140f+i*120
            val y = 60f+i*120
            rect(x-1,60f,x+1,1020f,0x97b81430.toInt())
            rect(140f,y-1,1100f,y+1,0x97b81430.toInt())
            for (edge in listOf(36f,1044f)) {
                disc(x,edge,7f,black)
                disc(x,edge,4f,0xffbc92df.toInt())
            }
        }
        // One height sample every 256 world units. The terrain origin is (128,96).
        fun position(key: String): Float {
            val v = Float.fromBits(values.getValue(key))
            // Outside the verified crop, keep the same axes with zero at the grid centre.
            return if (terrain != null) 7.5f*(96+v/256f) else 480f+v*(432f/32768f)
        }
        val x = 140+position("px")
        val y = 60+position("pz")
        disc(x,y,38f,black)
        disc(x,y,32f,lime)
        disc(x,y,25f,black)
        disc(x,y,12f,0xffffeb50.toInt())
        for (d in listOf(-1,1)) {
            val a = x+d*37
            val b = y+d*37
            rect(a-9,y-4,a+9,y+4,black)
            rect(x-4,b-9,x+4,b+9,black)
            rect(a-7,y-2,a+7,y+2,lime)
            rect(x-2,b-7,x+2,b+7,lime)
        }
    }
}
