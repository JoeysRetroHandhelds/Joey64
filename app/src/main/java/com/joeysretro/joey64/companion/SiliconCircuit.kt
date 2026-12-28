package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Sockets follow the five-by-three energy grid on the pause screen. */
internal object SiliconCircuit {
    private val padded = WeakHashMap<Bitmap, Bitmap>()

    private fun landscape(c: Canvas, image: Bitmap, p: Paint) {
        val scale = maxOf((c.clipBounds.width()+2f)/image.width,1080f/image.height)
        val x = image.width*scale/2
        val y = image.height*scale/2
        c.drawBitmap(image,null,RectF(620-x,540-y,620+x,540+y),p)
    }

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

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        landscape(c,art.getValue("stars"),p)
        stamp(c,p,mark,620f,525f,1120f/mark.width)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun color(rgb: Int): Paint {
            p.color = 0xff000000.toInt() or rgb
            return p
        }
        val half = c.clipBounds.width()/2f+1
        c.drawRect(620-half,0f,620+half,1080f,color(0x100b29))
        fun trace(x: Float, y: Float, endX: Float, endY: Float, rgb: Int, width: Float) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = width
            c.drawLine(x,y,endX,endY,color(rgb))
            p.style = Paint.Style.FILL
        }
        val cells = values.getValue("cells")
        val orb = art.getValue("orb")
        for (row in 0..2) {
            val y = 152f+row*233
            for (side in listOf(-1,1)) {
                for (wire in -2..2) {
                    val a = 620+side*480f
                    val b = 620+side*(582f+8*kotlin.math.abs(wire))
                    val h = y+wire*32
                    val ink = if (wire==0) 0xa556ed else 0x43267b
                    trace(a,y+wire*16,b,h,ink,6f)
                    trace(b,h,620+side*half,h,ink,6f)
                    c.drawCircle(b,h,10f,color(ink))
                    c.drawCircle(b,h,4f,color(0x100b29))
                }
            }
            for (col in 0..4) {
                val x = 620f+(col-2)*231
                val active = row*5+col<cells
                val ring = if (active) 0xffbc36 else 0x67439c
                if (col<4) trace(x,y,x+231,y,ring,10f)
                c.drawCircle(x,y,102f,color(0x241340))
                c.drawCircle(x,y,94f,color(ring))
                c.drawCircle(x,y,88f,color(0x050414))
                p.alpha = if (active) 255 else 94
                stamp(c,p,orb,x,y,5f)
            }
        }
        // Edge contacts carry each column into the eight-digit score display.
        for (i in -2..2) {
            val x = 620f+i*231
            for (contact in -1..1) {
                val a = x+contact*24
                trace(a,720f,a,791f,0x67439c,7f)
                c.drawRect(a-7,765f,a+7,804f,color(0xfabe53))
            }
        }
        c.drawRect(80f,798f,1160f,1028f,color(0x7144a1))
        c.drawRect(88f,806f,1152f,1020f,color(0x30204c))
        c.drawRect(106f,824f,1134f,1002f,color(0))
        val score = values.getValue("score").toString()
        score.forEachIndexed { i, digit ->
            stamp(c,p,art.getValue(digit.toString()),620f+(i-(score.length-1)*0.5f)*122,913f,7.5f)
        }
    }
}
