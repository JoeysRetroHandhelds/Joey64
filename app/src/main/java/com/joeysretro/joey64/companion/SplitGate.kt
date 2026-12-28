package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Wipeout's three HUD clocks on a checkpoint gantry. */
internal object SplitGate {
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
        val half = maxOf(730f,c.clipBounds.width()/2f+1)
        val height = maxOf(1082f,half*1.29f)
        c.drawBitmap(mark,null,RectF(620-half,-1f,620+half,height),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun ink(rgb: Int): Paint {
            p.color = 0xff000000.toInt() or rgb
            return p
        }
        fun path(rgb: Int, vararg coords: Float) {
            val shape = Path()
            shape.moveTo(coords[0],coords[1])
            for (i in 2 until coords.size step 2) shape.lineTo(coords[i],coords[i+1])
            shape.close()
            c.drawPath(shape,ink(rgb))
        }
        val half = c.clipBounds.width()/2f+1
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff031627.toInt(),0xff175878.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(620-half,0f,620+half,1080f,p)
        p.shader = null
        for (side in listOf(-1,1)) {
            fun x(d: Int) = 620f+side*d
            for (i in 0..8) {
                val a = 510+i*63
                path(if (i%3==0) 0x008fab else 0x0b3952,
                    x(a),0f,x(a+13),0f,x(a+205),1080f,x(a+143),1080f)
            }
            for (i in 0..2) {
                val y = 232f+i*350
                path(0x6aefff,x(500),y,x(537),y,x(564),y+46,x(527),y+46)
                path(0xffc52b,x(533),y+57,x(570),y+57,x(584),y+81,x(547),y+81)
            }
        }
        fun clock(label: String, key: String, top: Float) {
            path(0x051428,62f,top,1178f,top,1102f,top+109,138f,top+109)
            path(0x3cdbed,62f,top,1178f,top,1171f,top+10,69f,top+10)
            val name = art.getValue(label)
            stamp(c,p,name,620f,top+61,if (label=="check") 8f else 10f)
            val time = values.getValue(key)
            val seconds = time/100
            val text = "${seconds/60}:${seconds/10%6}${seconds%10}.${time/10%10}"
            val digits = text.map { art.getValue(if (it=='.') "point" else it.toString()) }
            val scale = 8f
            val gap = 18f
            var left = 620f-(digits.sumOf { it.width }*scale+gap*(digits.size-1))/2
            for (b in digits) {
                val width = b.width*scale
                stamp(c,p,b,left+width/2,top+214,scale)
                left += width+gap
            }
        }
        clock("check","check",28f)
        clock("lap","lapTime",378f)
        clock("record","record",728f)
        val item = values.getValue("item")
        if (item!=0) stamp(c,p,art.getValue("item$item"),994f,89f,6f)
    }
}
