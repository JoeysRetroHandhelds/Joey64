package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap
import kotlin.math.*

internal object BeetleDash {
    private val decoded = WeakHashMap<Bitmap, Bitmap>()

    // UVBT stores alternate scanlines with the two 32-bit halves exchanged.
    private fun frame(source: Bitmap): Bitmap = synchronized(decoded) {
        decoded.getOrPut(source) {
            val w = source.width
            val h = source.height
            // The Australian badge uses the round emblem inside the wider HSV wordmark.
            require((w in listOf(296,320) && h == 240) || (w == h && (w == 160 || w == 84)))
            val px = IntArray(w*h)
            source.getPixels(px,0,w,0,0,w,h)
            for (y in 1 until h step 2) for (x in 0 until w step 4) for (i in 0..1) {
                val k = y*w+x+i
                val tmp = px[k]
                px[k] = px[k+2]
                px[k+2] = tmp
            }
            // Clear the printed line in the black leader between the sprockets.
            if (h == 240) for (y in 23..31) px.fill(Color.BLACK,y*w+w/2-120,y*w+w/2+120)
            Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888)
        }
    }

    fun title(c: Canvas, mark: Bitmap) {
        val bounds = c.clipBounds
        val scale = maxOf(4.5f,(bounds.right-bounds.left)/320f)
        val pen = Paint(Paint.FILTER_BITMAP_FLAG)
        pen.color = Color.BLACK
        c.drawRect(bounds.left.toFloat(),0f,bounds.right.toFloat(),1080f,pen)
        // The title reader trims 12 transparent columns per side on this cartridge.
        val half = mark.width*scale/2
        c.drawBitmap(frame(mark),null,RectF(620-half,540-120*scale,620+half,540+120*scale),pen)
    }

    private val enamel = LinearGradient(0f,0f,0f,1080f,0xff194389.toInt(),0xff050a1d.toInt(),Shader.TileMode.CLAMP)
    private val rim = LinearGradient(440f,40f,800f,1040f,0xfffcffff.toInt(),0xff50627a.toInt(),Shader.TileMode.CLAMP)
    private val face = RadialGradient(620f,540f,460f,
        intArrayOf(-1,0xffdce6ee.toInt(),0xff9aaec2.toInt()),floatArrayOf(0f,.86f,1f),Shader.TileMode.CLAMP)

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val mph = values.getValue("mph") == 1
        // Same wheel rate, per-minute conversion and final calibration as the HUD.
        val rate = abs(Float.fromBits(values.getValue("wheel")))
        val speed = ((rate/60f*2.0734512090682986).toFloat()*(if (mph) 2.2369363f else 3.6f)*.83f).toInt()
        val step = if (mph) 20 else 30
        val seconds = values.getValue("elapsed")
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val ink = 0xff07162a.toInt()
        val red = 0xffd72616.toInt()
        pen.shader = enamel
        c.drawRect(-340f,0f,1580f,1080f,pen)
        pen.shader = null
        c.save()
        c.translate(620f,540f)
        c.rotate(-12f)
        for (row in -2..1) for (col in -12..11) {
            pen.color = if ((row+col)%2 == 0) 0x42ffffff else 0x7800071c
            c.drawRect(col*90f,row*90f,col*90f+90,row*90f+90,pen)
        }
        c.restore()
        fun disc(r: Float, color: Int) {
            pen.color = color
            c.drawCircle(620f,540f,r,pen)
        }
        disc(518f,ink)
        pen.shader = rim
        disc(506f,-1)
        pen.shader = null
        disc(481f,ink)
        pen.shader = face
        disc(456f,-1)
        pen.shader = null
        pen.textAlign = Paint.Align.CENTER
        pen.typeface = Typeface.DEFAULT_BOLD
        fun label(s: String,x: Float,y: Float,size: Float,color: Int) {
            pen.textSize = size
            pen.color = color
            c.drawText(s,x,y,pen)
        }
        for (i in 0..40) {
            val angle = -120f+i*6
            val major = i%5 == 0
            val width = if (major) 7f else 3f
            pen.color = if (i >= 35) red else ink
            c.save()
            c.translate(620f,540f)
            c.rotate(angle)
            c.drawRect(-width,-446f,width,if (major) -395f else -420f,pen)
            c.restore()
            if (major) {
                val rad = angle*PI.toFloat()/180
                label((i/5*step).toString(),620+345*sin(rad),556-345*cos(rad),52f,pen.color)
            }
        }
        c.save()
        c.translate(620f,540f)
        c.rotate(-120f+240f*(speed/(step*8f)).coerceAtMost(1f))
        val needle = Path().apply {
            moveTo(-17f,0f)
            lineTo(0f,-279f)
            lineTo(17f,0f)
            close()
        }
        pen.color = red
        c.drawPath(needle,pen)
        c.restore()
        disc(98f,ink)
        pen.color = -1
        c.save()
        c.clipPath(Path().apply { addCircle(620f,540f,92f,Path.Direction.CW) })
        c.drawBitmap(frame(art.getValue("badge")),null,RectF(528f,448f,712f,632f),pen)
        c.restore()
        label(speed.toString(),620f,777f,164f,ink)
        label(if (mph) "MPH" else "KM/H",620f,827f,44f,ink)
        val clock = (seconds/60).toString().padStart(2,'0')+":"+(seconds%60).toString().padStart(2,'0')
        label(clock,620f,925f,74f,0xff174898.toInt())
    }
}
