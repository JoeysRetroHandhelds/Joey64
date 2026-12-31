package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.RectF

internal object Gridiron {
    // Give the clock's filter a transparent sample beyond each cropped edge.
    private val padded = java.util.WeakHashMap<Bitmap, Bitmap>()

    private fun digit(src: Bitmap): Bitmap = synchronized(padded) {
        padded.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            for (i in pixels.indices) {
                val alpha = pixels[i] ushr 24
                pixels[i] = if (alpha < 128) 0 else (alpha shl 24) or 0xffffff
            }
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.shader = LinearGradient(0f,0f,1240f,1080f,0xff042151.toInt(),0xff360616.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-360f,0f,1600f,1080f,p)
        p.shader = null
        p.color = 0xff96dfff.toInt()
        c.drawRect(14f,83f,1226f,997f,p)
        p.color = 0xff061930.toInt()
        c.drawRect(17f,86f,1223f,994f,p)
        c.drawBitmap(mark,null,RectF(20f,90f,1220f,990f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun image(key:String,x:Int,y:Int,w:Int,h:Int) {
            c.drawCenteredImage(art.getValue(key),null,x.toFloat(),y-h/2f,w.toFloat(),h.toFloat(),p)
        }
        fun rim(x:Int,y:Int,w:Int,h:Int,r:Int,color:Long) {
            p.color = color.toInt()
            c.drawRoundRect(x-w/2f,y-h/2f,x+w/2f,y+h/2f,r.toFloat(),r.toFloat(),p)
        }
        val width = maxOf(1440,1240-2*c.clipBounds.left)
        image("field",620,540,width,1080)
        rim(620,121,770,180,34,0xff061122)
        rim(620,121,758,168,30,0xffa9c9e4)
        rim(620,121,746,156,26,0xff080524)
        image("mark",620,121,662,100)

        for (side in 0..1) {
            val x = 620 + (if (side==0) -1 else 1) * (378+(width-1440)/5)
            val id = values.getValue(if (side==0) "left" else "right")
            image("club$id",x,520,414,244)
        }

        rim(620,853,856,280,41,0xff040517)
        rim(620,853,842,266,36,0xffc0d2ec)
        rim(620,853,828,252,30,0xff48327a)
        rim(620,853,798,222,23,0xff070819)
        val seconds = values.getValue("second")
        val keys = listOf(values.getValue("minute").toString(),"colon",(seconds/10).toString(),(seconds%10).toString())
        val cells = intArrayOf(200,84,200,200)
        var left = 0
        val strip = PageStrip(c,p)
        for ((i,key) in keys.withIndex()) {
            val glyph = digit(art.getValue(key))
            val x = left+cells[i]/2
            val u = glyph.width*3.5f
            val v = glyph.height*3.5f
            strip.tile(glyph,x-u,853-v,2*u,2*v)
            left+=cells[i]
        }
        strip.draw(620f)
    }
}
