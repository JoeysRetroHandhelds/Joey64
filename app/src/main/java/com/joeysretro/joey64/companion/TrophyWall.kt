package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Rage Wars trial trophies on the menu's rock face. */
internal object TrophyWall {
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

    private fun cover(c: Canvas, p: Paint, image: Bitmap) {
        val scale = maxOf((c.clipBounds.width()+2f)/image.width,1082f/image.height)
        val x = image.width*scale/2
        val y = image.height*scale/2
        c.drawBitmap(image,null,RectF(620-x,540-y,620+x,540+y),p)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        cover(c,Paint(Paint.FILTER_BITMAP_FLAG),mark)

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        cover(c,p,art.getValue("rock"))
        fun color(rgb: Int): Paint {
            p.color = 0xff000000.toInt() or rgb
            return p
        }
        fun plate(x: Float, y: Float, w: Float, h: Float, point: Float, edge: Int) {
            fun layer(inset: Float, rgb: Int) {
                val left = x-w/2+inset
                val right = x+w/2-inset
                val top = y+inset
                val bottom = y+h-inset
                val shape = Path().apply {
                    moveTo(left+31,top)
                    lineTo(right-31,top)
                    lineTo(right,top+31)
                    lineTo(right,bottom-32-point)
                    lineTo(right-32,bottom-point)
                    lineTo(x,bottom)
                    lineTo(left+32,bottom-point)
                    lineTo(left,bottom-32-point)
                    lineTo(left,top+31)
                    close()
                }
                c.drawPath(shape,color(rgb))
            }
            layer(0f,0x100c0a)
            layer(7f,edge)
            layer(14f,0x312c26)
            layer(22f,0x171716)
            for (side in listOf(-1,1)) {
                val pin = x+side*(w/2-47)
                c.drawCircle(pin,y+45,11f,color(0x050507))
                c.drawCircle(pin,y+43,7f,color(0xb1a790))
            }
        }
        fun number(key: String, center: Float, y: Float, scale: Float) {
            val digits = values.getValue(key).toString().map { art.getValue(it.toString()) }
            val gap = scale*2
            var x = center-(digits.sumOf { it.width }*scale+(digits.size-1)*gap)/2
            for (b in digits) {
                val width = b.width*scale
                stamp(c,p,b,x+width/2,y,scale)
                x += width+gap
            }
        }
        plate(288f,54f,466f,330f,0f,0xbb8858)
        stamp(c,p,art.getValue("frag"),210f,219f,10f)
        number("frags",404f,219f,9f)
        plate(874f,54f,622f,330f,0f,0xbb8858)
        c.drawRect(670f,118f,714f,252f,color(0xc83722))
        c.drawRect(625f,163f,759f,207f,p)
        number("hp",959f,185f,8f)
        val hp = values.getValue("hp")
        c.drawRect(621f,290f,1127f,340f,color(0x493931))
        c.drawRect(627f,296f,1121f,334f,color(0x090504))
        c.drawRect(627f,296f,627f+494f*minOf(hp,100)/100,334f,color(0xd23e2b))
        if (hp>100) c.drawRect(627f,296f,627f+494f*(hp-100)/100,334f,color(0xffb53d))
        fun trophy(key: String, x: Float, edge: Int) {
            plate(x,446f,350f,580f,85f,edge)
            stamp(c,p,art.getValue(key),x,640f,9f)
            number(key,x,836f,6.3f)
        }
        trophy("blue",230f,0x699cb7)
        trophy("green",620f,0x98ab60)
        trophy("red",1010f,0xbf6862)
    }
}
