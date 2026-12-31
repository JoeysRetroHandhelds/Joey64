package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Time Zone 2D. Game rows run from the floor up. The wings count each kind of panel. */
internal object PuzzleGrid {
    private val padded = WeakHashMap<Bitmap, Bitmap>()

    // Clear sampling border around the cartridge's tightly packed glyphs.
    private fun stamp(c: Canvas, p: Paint, src: Bitmap, x: Float, y: Float, scale: Float) {
        val b = padded.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
        val w = b.width*scale/2
        val h = b.height*scale/2
        c.drawBitmap(b,null,RectF(x-w,y-h,x+w,y+h),p)
    }

    private fun sky(c: Canvas, p: Paint, play: Boolean = false) {
        c.drawColor(0xff030724.toInt())
        for (i in 0 until 180) {
            val x = ((i*317+73)%2047-404).toFloat()
            val y = ((i*i*13+113*i)%1060+10).toFloat()
            val radius = kotlin.math.abs(x-620)
            if (play && (radius < 580)) continue
            if (!play && y in 770f..960f && radius < 520) continue
            p.color = if (i%4 == 0) 0xff92ccff.toInt() else 0xff3754a0.toInt()
            c.drawCircle(x,y,1.4f+i%3,p)
        }
    }

    private val titles = WeakHashMap<Bitmap, Bitmap>()
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        sky(c,p)
        val image = titles.getOrPut(mark) {
            val pixels = IntArray(320*200)
            mark.getPixels(pixels,0,320,0,0,320,200)
            for (i in pixels.indices) {
                val x = i%320
                val y = i/320
                val edge = minOf(x,319-x,y)
                val t = (edge/8f).coerceIn(0f,1f)
                val distance = (x-160)/160f
                val fall = ((199-y)/(11f+64*distance*distance)).coerceIn(0f,1f)
                val alpha = (255*t*t*(3-2*t)*fall*fall*(3-2*fall)).toInt()
                pixels[i] = (pixels[i] and 0xffffff) or (alpha shl 24)
            }
            Bitmap.createBitmap(pixels,320,200,Bitmap.Config.ARGB_8888)
        }
        stamp(c,p,image,620f,540f,minOf(c.clipBounds.width()/320f,5.35f))
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        sky(c,p,true)
        fun paint(rgb: Int): Paint {
            p.color = 0xff000000.toInt() or rgb
            return p
        }
        fun box(x: Float,y: Float,w: Float,h: Float,color: Int) =
            c.drawRect(x-w/2,y-h/2,x+w/2,y+h/2,paint(color))
        fun tile(kind: Int,x: Float,y: Float,scale: Float) =
            stamp(c,p,art.getValue("tile"+kind),x,y,scale)

        box(620f,540f,562f,1044f,0x0d3483)
        box(620f,540f,548f,1030f,0x62e3ff)
        box(620f,540f,534f,1016f,0x071430)
        val counts = IntArray(7)
        for (i in 0 until 72) {
            val kind = values.getValue("p"+i)
            val x = 620f+(i%6-2.5f)*83
            val y = 540f+(5.5f-i/6)*83
            box(x,y,80f,80f,if ((i+i/6)%2 == 0) 0x142d54 else 0x0f2344)
            if (kind != 0) {
                counts[kind]++
                tile(kind,x,y,4.85f)
            }
        }
        val cx = 620f+(values.getValue("column")-2)*83
        val cy = 540f+(5.5f-values.getValue("row"))*83
        for (side in listOf(-1,1)) for (end in listOf(-1,1)) {
            val x = cx+side*81
            val y = cy+end*40
            fun corner(width: Float,color: Int) {
                box(x-side*13,y,26+width,width,color)
                box(x,y-end*10,width,20+width,color)
            }
            corner(15f,0x080e2c)
            corner(8f,0xffffff)
        }

        val rings = intArrayOf(0,0x56e482,0xfe8bdb,0xff7453,0xffd245,0x56e4ef,0x688dff)
        for (kind in 1..6) {
            val x = if (kind <= 3) 179f else 1061f
            val y = 209f+(kind-1)%3*331
            val rim = rings[kind]
            c.drawCircle(x,y-31,127f,paint(0x123476))
            c.drawCircle(x,y-31,119f,paint(rim))
            c.drawCircle(x,y-31,111f,paint(0x081638))
            tile(kind,x,y-51,8.25f)
            box(x,y+85,206f,110f,rim)
            box(x,y+85,194f,98f,0x081638)
            val digits = counts[kind].toString().padStart(2,'0')
            PageInk().digitRow(digits.map { art.getValue(it.toString()) },x,5f,81f) { b,cx ->
                stamp(c,p,b,cx,y+85,5f)
            }
        }
    }
}
