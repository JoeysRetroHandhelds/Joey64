package com.joeysretro.joey64.companion

import android.graphics.*

internal object OrbitScore {
    private val segments = java.util.WeakHashMap<Bitmap,PageInk.Edges?>()

    // The unlit part of a digit is opaque too. Measure the red channel that
    // drives the lamp filter, at half of its full intensity of 148.
    private fun litEdges(digit:Bitmap) = synchronized(segments) {
        segments.getOrPut(digit) {
            PageInk.measure(digit.width,digit.height) { x,y ->
                if (((digit.getPixel(x,y) ushr 16) and 255) >= 74) -1 else 0
            }
        }
    }
    private val horizon=ColorMatrixColorFilter(ColorMatrix().apply { setScale(1.85f,1.85f,1.85f,1f) })
    // Only lit segments have red. Recover their mint color after bilinear filtering.
    private val lit=ColorMatrixColorFilter(floatArrayOf(
        1f,0f,0f,0f,0f,
        247f/148,0f,0f,0f,0f,
        239f/148,0f,0f,0f,0f,
        0f,0f,0f,1f,0f
    ))
    private fun sky(c:Canvas):Float {
        val width=c.clipBounds.width().toFloat()
        c.drawColor(Color.BLACK)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(190) { i ->
            p.color=Color.rgb(58+i%95,90+i%120,139+i%110)
            c.drawCircle(620-width/2+(i*787%193)/193f*width,(i*i*41%1080).toFloat(),if(i%11==0) 2.2f else 1f,p)
        }
        return width
    }

    // Keep the original mark together. Extend the empty nebula to both sides
    // and brighten it independently of the lettering on the decoder thread.
    fun compose(raw:IntArray):Bitmap {
        val pixels=IntArray(640*384) { i ->
            val x=i%640
            val y=i/640
            val space=raw[(34+y*280/384)*640+380+kotlin.math.abs(x-320)*195/320]
            val a=minOf(x-110,540-x,y-60,354-y).coerceIn(0,56)
            val mark=if (a>0) raw[(y-60)*640+x-110] else 0
            fun channel(n:Int):Int {
                val sky=minOf(255,((space ushr n) and 255)*16/5)
                return (sky*(56-a)+((mark ushr n) and 255)*a)/56
            }
            Color.rgb(channel(16),channel(8),channel(0))
        }
        return Bitmap.createBitmap(pixels,640,384,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,image:Bitmap) {
        val s=minOf(c.clipBounds.width()/360f,1080f/292)
        c.drawBitmap(image,null,RectF(620-320*s,540-192*s,620+320*s,540+192*s),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val width=sky(c)
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val top=1080-width*168/320
        p.colorFilter=horizon
        c.drawBitmap(art.getValue("moon"),null,RectF(620-width/2,top,620+width/2,1080f),p)
        p.colorFilter=null
        p.shader=LinearGradient(0f,top,0f,top+110,Color.BLACK,Color.TRANSPARENT,Shader.TileMode.CLAMP)
        c.drawRect(620-width/2,top,620+width/2,top+110,p)
        p.shader=null
        c.save()
        c.translate(620-157*3.5f,70f)
        c.scale(7f,7f)
        p.color=Color.BLACK
        c.drawRoundRect(25f,2f,152f,26f,10f,10f,p)
        c.drawRect(9f,23f,117f,39f,p)
        c.drawCircle(136f,17f,16f,p)
        c.drawBitmap(art.getValue("panel"),0f,0f,p)
        val score=values.getValue("score").toString().map { art.getValue("@padded/"+it) }
        val bounds=PageInk()
        score.forEachIndexed { i,digit ->
            litEdges(digit)?.let { bounds.add(i*9f,digit.width.toFloat(),it) }
        }
        // Centers of the two openings at the midlines of the digits.
        val left=bounds.shift(73f)
        p.colorFilter=lit
        score.forEachIndexed { i,digit ->
            c.drawBitmap(digit,left+i*9f,6f,p)
        }
        p.colorFilter=null
        val digit=art.getValue("@padded/spare"+values.getValue("spares"))
        c.drawBitmap(digit,PageInk.start(digit,137.5f,digit.width.toFloat()),12f,p)
        c.restore()
    }
}
