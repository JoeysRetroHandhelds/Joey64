package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.roundToInt

/** Ground Zero. The periscope uses the game's north-up 60-cell map and eight headings. */
internal object TankScope {
    private val maps = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun contrast(src: Bitmap) = synchronized(maps) {
        maps.getOrPut(src) {
            val pixels = IntArray(src.width*src.height)
            src.getPixels(pixels,0,src.width,0,0,src.width,src.height)
            for (i in pixels.indices) {
                // Keep the map's three classes, including the uncharted border.
                pixels[i] = when (pixels[i] and 255) {
                    0 -> 0xff030708.toInt()
                    in 1..32 -> 0xff214049.toInt()
                    else -> 0xffaac5ba.toInt()
                }
            }
            Bitmap.createBitmap(pixels,src.width,src.height,Bitmap.Config.ARGB_8888)
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val dark = 0xff0b0e10
        val steel = 0xff434940
        val lip = 0xff929887
        val glow = 0xffed8d28
        fun rect(x: Int, y: Int, w: Int, h: Int, color: Long) {
            p.color = color.toInt()
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        fun plate(x: Int, y: Int, w: Int, h: Int, cut: Int, color: Long) {
            val l = x.toFloat()
            val t = y.toFloat()
            val r = l+w
            val b = t+h
            p.color = color.toInt()
            c.drawPath(Path().apply {
                moveTo(l+cut,t); lineTo(r-cut,t); lineTo(r,t+cut); lineTo(r,b-cut)
                lineTo(r-cut,b); lineTo(l+cut,b); lineTo(l,b-cut); lineTo(l,t+cut); close()
            },p)
        }
        fun dot(x: Float, y: Float, r: Float, color: Long) {
            p.color = color.toInt()
            c.drawCircle(x,y,r,p)
        }
        fun bolt(x: Int, y: Int) {
            dot(x.toFloat(),y+2f,19f,dark)
            dot(x.toFloat(),y-2f,16f,lip)
            dot(x.toFloat(),y+1f,14f,steel)
            rect(x-10,y-2,20,5,dark)
        }
        fun pic(key: String, x: Float, y: Float, scale: Float) {
            val b = art.getValue(key)
            val u = scale*b.width/2
            val v = scale*b.height/2
            p.color = -1
            c.drawBitmap(b,null,RectF(x-u,y-v,x+u,y+v),p)
        }

        rect(-360,0,1960,1080,0xff202624)
        for (i in 0..14) {
            rect(-360,75*i,1960,6,dark)
            rect(-360,75*i+6,1960,3,steel)
        }
        for (side in listOf(-1,1)) {
            val x = 620+side*505
            plate(x-101,18,202,1044,44,dark)
            for (j in 0..13) {
                val y = 41+j*72
                plate(x-81,y,162,64,15,steel)
                rect(x-65,y+1,130,6,lip)
                rect(x-55,y+23,110,26,0xff1b201e)
                rect(x-46,y+29,92,19,dark)
            }
        }
        plate(190,12,860,1056,58,dark)
        plate(203,23,834,1034,54,lip)
        plate(203,32,834,1025,54,steel)
        plate(224,47,792,792,46,dark)
        plate(234,57,772,772,40,0xff45594b)
        rect(260,83,720,720,0xff030708)
        // A 60-unit gutter keeps the entire ring inside the glass even at +/-4096.
        p.color = -1
        c.drawBitmap(contrast(art.getValue("ground")),null,RectF(320f,143f,920f,743f),p)
        for (i in -4..4) {
            val w = if (i%2==0) 24 else 12
            rect(620+80*i-2,83-w,4,w,glow)
            rect(620+80*i-2,803,4,w,glow)
            rect(260-w,443+80*i-2,w,4,glow)
            rect(980,443+80*i-2,w,4,glow)
        }
        // Scale the original world coordinates by the viewport width.
        val factor = 600f/8192
        val x = 620+Float.fromBits(values.getValue("x"))*factor
        val y = 443+Float.fromBits(values.getValue("z"))*factor
        val frame = ((Float.fromBits(values.getValue("facing"))-180)/45).roundToInt() and 7
        dot(x,y,45f,0xff020605)
        dot(x,y,41f,0xffdaff8e)
        dot(x,y,36f,0xff020605)
        pic("tank$frame",x,y,9f)

        plate(245,859,750,170,31,lip)
        plate(245,853,750,170,31,dark)
        for (xBolt in listOf(296,944)) {
            bolt(xBolt,939)
        }
        val digits = values.getValue("ammo").toString()
        val row = PageStrip(c,p)
        fun counter(key: String, cx: Float, cy: Float, scale: Float) {
            val image = art.getValue(key)
            val w = image.width*scale
            val h = image.height*scale
            row.tile(image,cx-w/2,cy-h/2,w,h)
        }
        counter("shell",110f,938f,11f)
        digits.forEachIndexed { i, ch -> counter(ch.toString(),310f+i*99,944f,12f) }
        row.draw(620f)
    }
}
