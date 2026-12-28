package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** The temple's two alternating hold slots and four rotating preview slots. */
internal object WonderWorks {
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

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val w = maxOf(960f,c.clipBounds.width()/2f)
        c.drawBitmap(mark,Rect(0,0,400,225),RectF(620-w,0f,620+w,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // Spawn orientation, with the origin at the upper left.
    private val cells = arrayOf("0124","0126","0156","1245","1456","0123","0145")

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val w = maxOf(720f,c.clipBounds.width()/2f)
        val h = w*.75f
        c.drawColor(0xff241c31.toInt())
        c.drawBitmap(art.getValue("temple"),Rect(0,76,280,286),RectF(620-w,540-h,620+w,540+h),p)
        c.drawColor(0x440d0812)
        val colors = IntArray(42)
        art.getValue("tints").getPixels(colors,0,6,0,0,6,7)
        fun ink(rgb: Int): Paint {
            p.setColor(rgb or 0xff000000.toInt())
            return p
        }
        fun label(word: String, x: Float, y: Float) {
            val span = word.sumOf { art.getValue(it.toString()).width+2 }-2
            var left = x-span*1.7f
            for (ch in word) {
                val letter = art.getValue(ch.toString())
                p.setColorFilter(PorterDuffColorFilter(0xffffdf98.toInt(), PorterDuff.Mode.SRC_IN))
                stamp(c,p,letter,left+letter.width*1.7f,y,3.4f)
                left += (letter.width+2)*3.4f
            }
            p.setColorFilter(null)
        }
        fun shrine(x: Float, y: Float, width: Float, height: Float) {
            fun rim(d: Float, rgb: Int) {
                val l = x-width/2+d
                val r = x+width/2-d
                val t = y-height/2+d
                val b = y+height/2-d
                val a = 34f-d*.5f
                c.drawPath(Path().apply {
                    moveTo(l+a,t); lineTo(r-a,t); lineTo(r,t+a); lineTo(r,b-a)
                    lineTo(r-a,b); lineTo(l+a,b); lineTo(l,b-a); lineTo(l,t+a); close()
                },ink(rgb))
            }
            rim(0f,0x150d0b)
            rim(5f,0xb78040)
            rim(9f,0x472419)
            rim(19f,0xf2bc62)
            rim(22f,0x180e13)
            for (sign in listOf(-1,1)) {
                val mid = x+sign*(width/2-14)
                c.drawCircle(mid,y,11f,ink(0x633321))
                c.drawCircle(mid,y,8f,ink(0xf7c35d))
                c.drawCircle(mid,y,5f,ink(0x459b8e))
            }
        }
        fun piece(id: Int, x: Float, y: Float, size: Float) {
            val shape = cells[id]
            val width = shape.maxOf { (it-'0')%4 }+1
            val height = if (shape.last()<'4') 1 else 2
            fun shade(factor: Int, add: Int): Paint {
                fun channel(i: Int) = (((colors[id*6+i] ushr 24)*factor)/100+add).coerceAtMost(255)
                return ink((channel(0) shl 16) or (channel(1) shl 8) or channel(2))
            }
            for (cell in shape) {
                val index = cell-'0'
                val l = x+(index%4-width*.5f)*size
                val t = y+(index/4-height*.5f)*size
                val a = size*.11f
                c.drawRect(l,t,l+size,t+size,shade(60,3))
                c.drawRect(l+1,t+1,l+size-1,t+size-a,shade(128,85))
                c.drawRect(l+a,t+a,l+size-1,t+size-a,shade(90,15))
                c.drawRect(l+a,t+a,l+size-a,t+size-a,shade(133,30))
                c.drawRect(l+a,t+a,l+size-a,t+2*a,shade(145,48))
            }
        }
        val reserve = listOf(values.getValue("holdA"),values.getValue("holdB"))
            .singleOrNull { it in 256..262 } ?: return
        shrine(340f,295f,510f,398f)
        shrine(900f,295f,510f,398f)
        label("HOLD",340f,188f)
        label("NOW",900f,188f)
        piece(reserve-256,340f,348f,96f)
        piece(values.getValue("piece"),900f,348f,96f)
        shrine(620f,764f,1070f,360f)
        label("NEXT",620f,669f)
        for (i in 0..2) {
            val slot = (values.getValue("head")+i)%4
            piece(values.getValue("slot"+slot),300f+320*i,814f,68f)
        }
    }
}

