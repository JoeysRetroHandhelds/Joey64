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

/** Only track one has a calibrated map. Keep every car's anchor on the map even when the grid is packed. */
internal object BayBridge {
    // The rank tiles touch the first or last scanline. Let filtering sample clear pixels.
    private val padded = java.util.WeakHashMap<Bitmap, Bitmap>()

    private fun glyph(src: Bitmap): Bitmap = synchronized(padded) {
        padded.getOrPut(src) {
            val w = src.width + 2
            val h = src.height + 2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(l: Int, t: Int, w: Int, h: Int, color: Long) {
            p.color = color.toInt()
            c.drawRect(l.toFloat(),t.toFloat(),(l+w).toFloat(),(t+h).toFloat(),p)
        }
        fun dot(x: Float, y: Float, radius: Float, color: Long) {
            p.color = color.toInt()
            c.drawCircle(x,y,radius,p)
        }
        fun pic(key: String, x: Float, y: Float, h: Float, row: PageStrip? = null) {
            val b = art.getValue(key)
            val a = h*b.width/b.height/2
            p.color = -1
            if (row == null) c.drawCenteredImage(b,null,x,y-h/2,2*a,h,p)
            else {
                val edge = h/b.height
                row.tile(glyph(b),x-a-edge,y-h/2-edge,2*(a+edge),h+2*edge)
            }
        }
        fun cable(x: Float, y: Float, u: Float, v: Float, w: Float, color: Long) {
            p.color = color.toInt()
            p.style = Paint.Style.STROKE
            p.strokeWidth = w
            c.drawPath(Path().apply { moveTo(x,y); lineTo(u,v) },p)
            p.style = Paint.Style.FILL
        }
        p.shader = LinearGradient(0f,0f,0f,855f,0xff052348.toInt(),0xffc07177.toInt(),Shader.TileMode.CLAMP)
        box(-360,0,1960,855,0xffffffff)
        p.shader = LinearGradient(0f,855f,0f,1080f,0xff164669.toInt(),0xff031833.toInt(),Shader.TileMode.CLAMP)
        box(-360,855,1960,225,0xffffffff)
        p.shader = null
        for (i in -8..34) {
            val x = 49*i
            val h = 42+(i*i*17%136)
            box(x,855-h,49,h,0xff122038)
            for (j in 1 until h/19) {
                box(x+9,855-19*j,10,6,0xffffd47d)
                if ((i+j)%3 != 0) box(x+28,855-19*j,10,6,0xff9aa5c3)
            }
            for (j in 0..4) box(x+j*3,862+j*j*7,21,4,0x66edb582)
        }

        val mapped = values.getValue("course") == 0
        c.save()
        if (!mapped) c.translate(-317f,0f)
        // Suspension lines continue into the extra width of a 16:9 panel.
        for (side in intArrayOf(-1,1)) {
            val start = 937 + 188*side
            var prev = 69f
            for (i in 1..27) {
                val x = start + side*i*44
                val y = 69f + i*(57f-1.54f*i)
                cable((x-side*44).toFloat(),prev,x.toFloat(),y,11f,0xff8c3521)
                if (i%2==1) {
                    box(x-2,y.toInt(),5,693-y.toInt(),0xff862c21)
                    dot(x.toFloat(),y,6f,0xffffe7a6)
                }
                prev = y
            }
        }
        box(-360,692,1960,43,0xff532322)
        box(-360,696,1960,10,0xffd45728)
        for (x in -350..1590 step 57) dot(x.toFloat(),683f,6f,0xffffe392)
        for (x in intArrayOf(711,1087)) {
            box(x,49,76,884,0xff72221a)
            box(x+5,50,44,881,0xffdd5424)
            box(x+10,53,10,871,0xffff9a43)
            box(x+34,53,6,871,0xffa4361c)
            box(x-16,905,108,45,0xff271f2a)
            box(x-9,904,94,12,0xffbe6039)
            dot(x+38f,43f,12f,0xffec3924)
        }
        for (y in intArrayOf(95,231,392,553,714)) {
            box(786,y,302,41,0xff882419)
            box(786,y,302,16,0xffed642c)
        }
        for (y in intArrayOf(134,735)) {
            cable(786f,y.toFloat(),1088f,y+98f,17f,0xffc14422)
            cable(1088f,y.toFloat(),786f,y+98f,17f,0xffc14422)
        }
        box(703,277,468,388,0xff111327)
        box(712,286,450,370,0xffff992f)
        box(719,293,436,356,0xff1c1932)
        for (x in 737..1137 step 40) for (y in intArrayOf(313,629)) dot(x.toFloat(),y.toFloat(),6f,0xffffd86b)
        val place = "place"+values.getValue("rank0")
        fun width(key: String, h: Float) = art.getValue(key).let { h*it.width/it.height }
        val lead = width(place,160f)
        val slash = width("slash",90f)
        val total = width("total",116f)
        val row = PageStrip(c,p)
        pic(place,-slash/2-17f-lead/2,471f,160f,row)
        pic("slash",0f,471f,90f,row)
        pic("total",slash/2+17f+total/2,471f,116f,row)
        row.draw(937f)

        c.restore()
        if (!mapped) return

        val glow = PorterDuffColorFilter(0xff8be9ff.toInt(),PorterDuff.Mode.SRC_IN)
        p.colorFilter = glow
        for (i in 0..7) pic("track",350f+9*cos(i*.785398f),540f+9*sin(i*.785398f),954f)
        p.colorFilter = null
        pic("track",350f,540f,954f)
        val track = art.getValue("track")
        val width = 954f*track.width/track.height
        val dx = PageInk.start(track,350f,width)+width/2-350f
        val px = FloatArray(8)
        val py = FloatArray(8)
        for (i in 0..7) {
            val x = 292f + dx - .099f*Float.fromBits(values.getValue("x$i"))
            val y = 360f + .095f*Float.fromBits(values.getValue("z$i"))
            px[i] = x
            py[i] = y
            if (i==0) continue
            for (step in 0..72) {
                val radius = 46f*((step+11)/12)
                val u = x + radius*cos(step*.523590f)
                val v = y + radius*sin(step*.523590f)
                if (u !in 26f..648f || v !in 28f..1052f) continue
                if ((0 until i).any { j ->
                    val dx = px[j]-u
                    val dy = py[j]-v
                    dx*dx+dy*dy < if (j==0) 3969f else 2025f
                }) continue
                px[i] = u
                py[i] = v
                if (step>0) {
                    cable(x,y,u,v,3f,0xffffe18b)
                    dot(x,y,4f,0xffffe18b)
                }
                break
            }
        }
        for (i in 7 downTo 0) {
            val h = if (i==0) 61f else 31f
            dot(px[i],py[i],h*.60f,0xff051529)
            pic(if (i==0) "player" else "rival",px[i],py[i],h)
        }
    }
}
