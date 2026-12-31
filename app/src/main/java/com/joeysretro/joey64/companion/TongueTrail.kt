package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Chameleon Twist, Jungle Land opening room. */
internal object TongueTrail {
    private val padded = WeakHashMap<Bitmap, Bitmap>()

    // Clear sampling border around the cartridge's tightly packed glyphs.
    private fun stamp(c: Canvas, p: Paint, src: Bitmap, x: Float, y: Float, scale: Float,
                      row: PageStrip? = null) {
        val b = padded.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
        val w = b.width*scale/2
        val h = b.height*scale/2
        if (row!=null) row.tile(b,x-w,y-h,2*w,2*h)
        else {
            val start = PageInk.start(b,x,2*w)
            c.drawBitmap(b,null,RectF(start,y-h,start+2*w,y+h),p)
        }
    }

    // Continue the yellow radial wash outside the painting. Fade the cast
    // shadow along the tongue curve before the credit line starts at row 213.
    private val titles = WeakHashMap<Bitmap, Bitmap>()
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val image = titles.getOrPut(mark) {
            val rgb = IntArray(320*240)
            mark.getPixels(rgb,0,320,0,0,320,240)
            fun smooth(value: Float): Float {
                val t = value.coerceIn(0f,1f)
                return t*t*(3-2*t)
            }
            val pixels = IntArray(640*340) { i ->
                val x = i%640-160
                val y = i/640-54
                val radius = kotlin.math.sqrt(((319-x)*(319-x)+y*y).toFloat())
                val wash = smooth(radius/375)
                val green = 189+42*wash
                val blue = 8+134*wash
                val dx = ((x-127)/47f).coerceIn(-1f,1f)
                val edge = 222f-11*dx*dx
                val weight = smooth(minOf(x,319-x)/18f)*smooth(y/16f)*smooth((edge-y)/12f)
                val sample = rgb[y.coerceIn(0,212)*320+x.coerceIn(0,319)]
                fun mix(base: Float,shift: Int): Int {
                    val src = (sample ushr shift) and 255
                    return (base+(src-base)*weight+0.5f).toInt() shl shift
                }
                0xff000000.toInt() or mix(255f,16) or mix(green,8) or mix(blue,0)
            }
            Bitmap.createBitmap(pixels,640,340,Bitmap.Config.ARGB_8888)
        }
        val scale = minOf(c.clipBounds.width()/311f,4.65f)
        c.drawBitmap(image,null,RectF(620-320*scale,540-170*scale,620+320*scale,540+170*scale),
            Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun paint(rgb: Int): Paint {
            p.color = 0xff000000.toInt() or rgb
            return p
        }
        fun icon(key: String,x: Float,y: Float,s: Float,alpha: Int = 255) {
            p.alpha = alpha
            stamp(c,p,art.getValue(key),x,y,s)
            p.alpha = 255
        }
        fun word(text: String,x: Float,y: Float,s: Float) {
            val row = PageStrip(c,p)
            var left = 0f
            for (ch in text) {
                if (ch==' ') {
                    left += 10*s
                    continue
                }
                val key = ch.toString()
                val w = art.getValue(key).width
                stamp(c,p,art.getValue(key),left+w*s/2,y,s,row)
                left += (w+3)*s
            }
            row.draw(x)
        }

        c.drawColor(0xff092936.toInt())
        for (side in listOf(-1,1)) for (row in -1..8) {
            val x = 620f+side*((if (row < 3 || row >= 6) 565 else 475)+row%2*16)
            val y = row*160f
            val leaf = Path().apply {
                moveTo(x,y)
                quadTo(x+side*190,y-65,x+side*480,y+15)
                quadTo(x+side*190,y+280,x,y)
            }
            c.drawPath(leaf,paint(if (row%2==0) 0x146757 else 0x1c8757))
            p.style = Paint.Style.STROKE
            p.strokeWidth = 7f
            c.drawLine(x+side*25,y+16,x+side*375,y+42,paint(0x48ac64))
            p.style = Paint.Style.FILL
        }
        // A continuous curl holds the level total above two room pickups.
        val tongue = Path().apply {
            moveTo(-540f,512f)
            quadTo(300f,422f,804f,465f)
            quadTo(1155f,495f,1155f,240f)
            quadTo(1155f,61f,940f,61f)
            quadTo(718f,61f,718f,229f)
            quadTo(718f,369f,794f,360f)
        }
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        fun curl(w: Float, rgb: Int) {
            p.strokeWidth = w
            c.drawPath(tongue,paint(rgb))
        }
        curl(90f,0x041722)
        curl(74f,0xe34428)
        curl(56f,0xff8144)
        curl(20f,0xffba70)
        p.style = Paint.Style.FILL
        val seconds = values.getValue("ticks")/30
        val clock = (seconds/60).toString().padStart(2,'0')+":"+(seconds%60).toString().padStart(2,'0')
        word("TIME",365f,118f,4.3f)
        word(clock,365f,292f,6.35f)
        icon("crown",939f,177f,3.4f)
        word(values.getValue("crowns").toString().padStart(2,'0'),939f,318f,5.3f)
        word("ROOM 1",620f,567f,3.7f)
        for (i in 0..1) {
            val x = 450f+340*i
            val found = values.getValue(if (i==0) "left" else "right") == 1
            c.drawOval(x-144,646f,x+144,858f,paint(if (found) 0xb9e550 else 0x356767))
            c.drawOval(x-135,655f,x+135,849f,paint(0x061c28))
            icon("crown",x,752f,4.5f,if (found) 255 else 56)
        }
        for (i in 0..9) {
            val x = 134f+108*i
            c.drawCircle(x,966f,50f,paint(0x02131d))
            icon("orb",x,966f,7.25f,if (i < values.getValue("hp")) 255 else 52)
        }
    }
}
