package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object ShelterDoor {
    fun ink(source: Bitmap): Bitmap {
        require(source.width==16 && source.height==7)
        val pixels = IntArray(112)
        source.getPixels(pixels,0,16,0,0,16,7)
        for (i in pixels.indices) {
            // Navy backing reaches 41 red. Keep the brighter metal strokes.
            if (((pixels[i] ushr 16) and 255)<60) pixels[i] = 0
        }
        return Bitmap.createBitmap(pixels,16,7,Bitmap.Config.ARGB_8888)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val bg = art.getValue("@title/wall")
        val half = maxOf(620f*bg.width/bg.height,c.clipBounds.right-620f)
        val height = half*bg.height/bg.width
        val center = 1240f-height
        c.drawBitmap(bg,null,RectF(620-half,center-height,620+half,center+height),p)
        // The original wall uses saturated highlights around the top light.
        // Keep the title bright while letting the wall recede behind it.
        val edges = c.clipBounds
        for (y in 0 until 320 step 2) {
            p.color = (176*(320-y)/320) shl 24
            c.drawRect(edges.left.toFloat(),y.toFloat(),edges.right.toFloat(),y+2f,p)
        }
        p.color = 0xffffffff.toInt()
        val dy = 524f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(96f,298-dy,1144f,298+dy),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val black = 0xff0f1011.toInt()
        val gray = 0xff53524a.toInt()
        val gold = 0xfff4b721.toInt()
        fun box(x: Int, y: Int, w: Int, h: Int, color: Int) {
            p.color = color
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        val edges = c.clipBounds
        val w = edges.right-edges.left
        box(edges.left,0,w,1080,gray)
        for (i in -10..10) {
            val x = 620+120*i
            box(x,0,8,1080,black)
            box(x+8,0,5,1080,0xff797971.toInt())
        }
        for (y in intArrayOf(12,992)) {
            box(edges.left,y-8,w,92,black)
            p.color = gold
            for (i in -9..9) {
                val x = 620f+i*136
                val t = y.toFloat()
                c.drawPath(Path().apply {
                    moveTo(x,t)
                    lineTo(x+68,t)
                    lineTo(x+13,t+76)
                    lineTo(x-55,t+76)
                    close()
                },p)
            }
        }
        fun panel(x: Int, y: Int, width: Int, height: Int) {
            box(x-8,y-8,width+16,height+16,black)
            box(x,y,width,height,0xffa09b83.toInt())
            box(x+5,y+5,width-10,height-10,0xff3b3a34.toInt())
            box(x+20,y+20,width-40,height-40,black)
        }
        panel(64,138,534,310)
        panel(642,138,534,310)
        for (x in intArrayOf(331,909)) {
            box(x-190,254,380,4,gold)
        }
        panel(64,494,1112,444)
        for (y in intArrayOf(650,782)) box(112,y,1016,2,gray)
        box(620,534,4,364,gray)
        for (x in intArrayOf(31,1209)) {
            for (y in intArrayOf(170,419,526,905)) {
                p.color = black
                c.drawCircle(x.toFloat(),y.toFloat(),17f,p)
                p.color = 0xffa09b83.toInt()
                c.drawCircle(x.toFloat(),y.toFloat(),12f,p)
                box(x-9,y-2,18,4,gray)
            }
        }
    }
}
