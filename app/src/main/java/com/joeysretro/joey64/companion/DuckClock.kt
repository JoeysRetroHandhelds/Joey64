package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin

internal object DuckClock {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        paint(c,art,values,null)

    private val marks = java.util.WeakHashMap<Bitmap, Bitmap>()

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        // Remove the black field of the cartridge's opaque title card.
        val cutout = synchronized(marks) {
            marks.getOrPut(mark) {
                val pixels = IntArray(mark.width*mark.height)
                mark.getPixels(pixels,0,mark.width,0,0,mark.width,mark.height)
                for (i in pixels.indices) if (pixels[i] and 0xffffff == 0) pixels[i] = 0
                val backed = pixels.copyOf()
                for (i in pixels.indices) {
                    if (pixels[i] == 0) continue
                    val x = i % mark.width
                    val y = i / mark.width
                    for (v in -4..4) for (u in -4..4) {
                        if (u*u+v*v > 16 || x+u !in 0 until mark.width || y+v !in 0 until mark.height) continue
                        val j = i+v*mark.width+u
                        if (pixels[j] == 0) backed[j] = 0xff041025.toInt()
                    }
                }
                Bitmap.createBitmap(backed,mark.width,mark.height,Bitmap.Config.ARGB_8888)
            }
        }
        paint(c,art,emptyMap(),cutout)
    }

    private fun paint(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, mark: Bitmap?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun dot(x: Float, y: Float, r: Float, color: Long) {
            p.color = color.toInt()
            c.drawCircle(x,y,r,p)
        }
        fun pic(b: Bitmap, x: Float, y: Float, h: Float) {
            val a = h*b.width/b.height/2
            p.color = -1
            c.drawBitmap(b,null,RectF(x-a,y-h/2,x+a,y+h/2),p)
        }
        fun rod(x: Float, y: Float, u: Float, v: Float, w: Float, color: Long) {
            p.color = color.toInt()
            p.style = Paint.Style.STROKE
            p.strokeWidth = w
            p.strokeCap = Paint.Cap.ROUND
            c.drawPath(Path().apply { moveTo(x,y); lineTo(u,v) },p)
            p.style = Paint.Style.FILL
        }
        val ink = 0xff061732
        val brass = 0xffe99520
        val light = 0xffffe889
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff0e2752.toInt(),0xff008bbc.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-360f,0f,1600f,1080f,p)
        p.shader = null
        for (i in 0 until 24) {
            val a = i*.2617994f
            p.color = 0x1482eaff
            c.drawPath(Path().apply {
                moveTo(620f,597f)
                lineTo(620f+1250*cos(a),597f+1250*sin(a))
                lineTo(620f+1250*cos(a+.105f),597f+1250*sin(a+.105f))
                close()
            },p)
        }
        rod(620f,105f,620f,260f,42f,ink)
        rod(620f,105f,620f,250f,24f,brass)
        rod(555f,107f,685f,107f,77f,ink)
        rod(555f,104f,685f,104f,58f,brass)
        rod(555f,91f,681f,91f,14f,light)
        for (side in listOf(-1,1)) {
            val foot = 620f+side*293
            rod(620f+side*184,834f,foot,995f,87f,ink)
            rod(620f+side*184,834f,foot,991f,62f,brass)
            rod(620f+side*184,834f,foot,983f,26f,light)
            val x = 620f+side*342
            dot(x,238f,179f,ink)
            dot(x,232f,164f,brass)
            dot(x,219f,149f,light)
            dot(x,229f,137f,0xffab4122)
            dot(x,235f,121f,0xffe85722)
        }
        dot(620f,600f,386f,ink)
        c.save()
        c.clipPath(Path().apply {
            moveTo(985f,600f)
            cubicTo(985f,802f,822f,965f,620f,965f)
            cubicTo(418f,965f,255f,802f,255f,600f)
            cubicTo(255f,398f,418f,235f,620f,235f)
            cubicTo(822f,235f,985f,398f,985f,600f)
            close()
        })
        pic(art.getValue("watch"),647f,600f,860f)
        c.restore()
        dot(620f,600f,325f,brass)
        dot(620f,600f,317f,ink)
        if (mark == null) for (i in 0 until 60) {
            val a = i*.10471976f
            val r = if (i%5==0) 292f else 302f
            rod(620+cos(a)*r,600+sin(a)*r,620+cos(a)*305,600+sin(a)*305,
                if (i%5==0) 10f else 6f,if (i%5==0) light else 0xff488ab5)
        }
        pic(art.getValue("star"),278f,209f,206f)
        pic(art.getValue("life"),972f,201f,190f)
        if (mark != null) {
            pic(mark,620f,602f,584f)
            return
        }
        rod(620f,472f,620f,728f,7f,brass)
        for (side in listOf(-1,1)) {
            val x = 620f+side*142
            val key = if (side<0) "stars" else "lives"
            val digits = values.getValue(key).toString().map { art.getValue(it.toString()) }
            val h = 119f
            val gap = 10f
            val width = digits.sumOf { it.width }*h/64 + gap*(digits.size-1)
            var left = x-width/2
            dot(x,600f,132f,0xff143862)
            dot(x,600f,123f,0xff092244)
            for (digit in digits) {
                val w = digit.width*h/64
                pic(digit,left+w/2,600f,h)
                left += w+gap
            }
        }
    }
}
