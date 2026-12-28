package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin

internal object PitWall {
    private val converted = java.util.WeakHashMap<Bitmap,Bitmap>()

    // Read the IA8 cards as I8 and take the high nibble, even when the low nibble is zero. The route and wordmark use negative masks.
    private fun mask(src: Bitmap, negative: Boolean = false) = synchronized(converted) {
        converted.getOrPut(src) {
            val pixels = IntArray(src.width*src.height)
            src.getPixels(pixels,0,src.width,0,0,src.width,src.height)
            for (i in pixels.indices) {
                val value = if (negative) 255-(pixels[i] ushr 24) else (pixels[i] ushr 28)*17
                val color = if (negative) 0x4ba7d6 else 0xffffff
                pixels[i] = (value shl 24) or color
            }
            Bitmap.createBitmap(pixels,src.width,src.height,Bitmap.Config.ARGB_8888)
        }
    }

    private val edges = java.util.WeakHashMap<Bitmap,Bitmap>()

    private fun padded(src: Bitmap, badge: Boolean = false) = synchronized(edges) {
        edges.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            if (badge) {
                // Clear the one-level I4 haze outside the oval.
                for (i in pixels.indices) if ((pixels[i] ushr 24) <= 17) pixels[i] = 0
            }
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
    }

    private fun surround(c: Canvas, p: Paint) {
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff243650.toInt(),0xff020509.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-360f,0f,1600f,1080f,p)
        p.shader = null
        for (x in -10..40) for (j in 0..2) {
            p.color = if ((x+j)%2==0) 0xffdae2ec.toInt() else 0xff111522.toInt()
            val l = (x*40).toFloat()
            val t = 40f*j
            c.drawRect(l,t,l+40,t+40,p)
            c.drawRect(l,1040-t,l+40,1080-t,p)
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        surround(c,p)
        p.shader = LinearGradient(0f,120f,0f,960f,0xff820e12.toInt(),0xff120407.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-360f,120f,1600f,960f,p)
        p.shader = null
        for (i in 0..5) {
            val y = 147f+13*i
            p.color = 0xffec4021.toInt()
            c.drawRect(-360f,y,1600f,y+7-i,p)
            c.drawRect(-360f,1080-y,1600f,1087-y-i,p)
        }
        p.color = 0xff020305.toInt()
        c.drawRect(-360f,240f,1600f,840f,p)
        fun layer(b: Bitmap, x: Float, y: Float, s: Float, color: Long? = null) {
            p.color = -1
            p.colorFilter = color?.let { PorterDuffColorFilter(it.toInt(),PorterDuff.Mode.SRC_IN) }
            val u = s*b.width/2
            val v = s*b.height/2
            c.drawBitmap(b,null,RectF(x-u,y-v,x+u,y+v),p)
        }
        layer(mask(art.getValue("halo")),620f,465f,5.3f)
        layer(padded(art.getValue("badge"),true),651.8f,465f,5.3f,0xff000000)
        layer(mask(art.getValue("bar")),620f,737f,3.75f,0xffffffff)
        layer(mask(mark,true),620f,737f,3.75f,0xff000000)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        surround(c,p)
        fun dot(x: Float, y: Float, r: Float, color: Long) {
            p.color = color.toInt()
            c.drawCircle(x,y,r,p)
        }
        val black = 0xff060c14
        p.color = black.toInt()
        c.drawRoundRect(400f,8f,840f,114f,18f,18f,p)
        for (i in -2..2) {
            val x = 620f+i*85
            dot(x,61f,37f,0xff434e5d)
            dot(x,61f,32f,0xff410c10)
            dot(x,61f,25f,0xff971d21)
            dot(x-6,52f,10f,0xffdc5143)
        }
        p.color = 0xff778aa1.toInt()
        c.drawRoundRect(34f,132f,1206f,948f,42f,42f,p)
        p.color = black.toInt()
        c.drawRoundRect(43f,141f,1197f,939f,35f,35f,p)
        p.color = 0xff112839.toInt()
        for (i in 0..27) {
            val x = 80f+40*i
            c.drawRect(x,160f,x+2,920f,p)
        }
        for (i in 0..18) {
            val y = 180f+40*i
            c.drawRect(68f,y,1172f,y+2,p)
        }
        p.color = -1
        c.drawBitmap(padded(mask(art.getValue("track"),true)),null,RectF(124f,164f,1116f,916f),p)

        // Same affine calibration as the original 1200 by 900 map, scaled to this screen.
        val px = FloatArray(12)
        val py = FloatArray(12)
        for (i in 0..11) {
            val x = 620f+(910f-Float.fromBits(values.getValue("x$i"))/38.4f)*.8f
            val y = 540f+(-980f+Float.fromBits(values.getValue("z$i"))/38.4f)*.8f
            px[i] = x
            py[i] = y
            if (i==0) continue
            for (step in 0..144) {
                val radius = 38f*((step+15)/16)
                val u = x+radius*cos(step*.3926991f)
                val v = y+radius*sin(step*.3926991f)
                if (u !in 88f..1152f || v !in 174f..906f) continue
                if ((0 until i).any { j ->
                    val dx = px[j]-u
                    val dy = py[j]-v
                    dx*dx+dy*dy < if (j==0) 2916f else 1296f
                }) continue
                px[i] = u
                py[i] = v
                if (step>0) {
                    p.color = 0xffffca44.toInt()
                    p.strokeWidth = 3f
                    p.style = Paint.Style.STROKE
                    c.drawPath(Path().apply { moveTo(x,y); lineTo(u,v) },p)
                    p.style = Paint.Style.FILL
                    dot(x,y,4f,0xffffdc73)
                }
                break
            }
        }
        for (i in 11 downTo 0) {
            val radius = if (i==0) 27f else 13f
            val x = px[i]
            val y = py[i]
            dot(x,y,radius+4,black)
            p.color = -1
            c.drawBitmap(art.getValue(if (i==0) "player" else "rival"),null,
                RectF(x-radius,y-radius,x+radius,y+radius),p)
        }
    }
}
