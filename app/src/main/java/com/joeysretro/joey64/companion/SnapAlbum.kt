package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** A bound album leaf, with the course print and the camera's exposure counter. */
internal object SnapAlbum {
    private val sections = intArrayOf(8, 6, 6, 6, 5, 7, 1)

    private val cutouts = WeakHashMap<Bitmap, Bitmap>()

    // Oak's tutorial illustrations have an opaque black backdrop. Keep dark
    // detail inside the sprites while dropping the black outside the contours.
    private fun cutout(source: Bitmap, glyph: Boolean) = cutouts.getOrPut(source) {
        val w = source.width
        val h = source.height
        require(w in 1..80 && h in 1..56)
        // Ink starts at (0,0) in the cartridge. Give the bitmap filter transparent
        // neighbouring pixels on all four sides instead of clamping to the edge.
        if (glyph) {
            val stride = w+2
            val pixels = IntArray(stride*(h+2))
            source.getPixels(pixels,stride+1,stride,0,0,w,h)
            // Lift faint antialiasing on the camera counter without discarding edge coverage.
            for (i in pixels.indices) {
                val a = pixels[i] ushr 24
                pixels[i] = ((a + a*(255-a)/300) shl 24) or (pixels[i] and 0xffffff)
            }
            return@getOrPut Bitmap.createBitmap(pixels,stride,h+2,Bitmap.Config.ARGB_8888)
        }
        val pixels = IntArray(w*h)
        source.getPixels(pixels,0,w,0,0,w,h)
        for (i in pixels.indices) {
            val v = pixels[i]
            val alpha = maxOf(v ushr 16 and 255, v ushr 8 and 255, v and 255)*9
            pixels[i] = (alpha.coerceIn(0,255) shl 24) or (v and 0xffffff)
        }
        Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun ink(rgb: Int): Paint {
            paint.color = rgb or 0xff000000.toInt()
            return paint
        }
        fun box(x: Int, y: Int, w: Int, h: Int, rgb: Int) =
            c.drawRect(x.toFloat(), y.toFloat(), (x+w).toFloat(), (y+h).toFloat(), ink(rgb))
        fun image(key: String, x: Float, y: Float, width: Float, height: Float? = null, strip: PageStrip? = null) {
            val source = art.getValue(key)
            val tile = when {
                key == "gate" || key == "vehicle" -> cutout(source, false)
                key.length == 1 -> cutout(source, true)
                else -> source
            }
            val h = height ?: (width*source.height/source.width)
            val padX = if (key.length == 1) width/source.width else 0f
            val padY = if (key.length == 1) h/source.height else 0f
            if (strip != null) strip.tile(tile,x-padX,y-padY,width+2*padX,h+2*padY)
            else c.drawBitmap(tile, null, RectF(x-padX,y-padY,x+width+padX,y+h+padY), paint)
        }
        fun printLine(text: String, x: Float, y: Float, width: Float, height: Float, rgb: Int) {
            fun aspect(ch: Char) = when (ch) {
                ' ' -> .46f
                '1' -> .39f
                else -> art.getValue(ch.toString()).run { this.width.toFloat()/this.height }
            }
            val units = text.fold(-.09f) { total, ch -> total + aspect(ch) + .09f }
            val h = minOf(width/units, height)
            val strip = PageStrip(c,paint)
            var left = 0f
            paint.colorFilter = PorterDuffColorFilter(rgb or 0xff000000.toInt(), PorterDuff.Mode.SRC_IN)
            for (ch in text) {
                val w = h*aspect(ch)
                if (ch != ' ') image(ch.toString(), left, y-h/2, w, h, strip)
                left += w + h*.09f
            }
            strip.draw(x)
            paint.colorFilter = null
        }
        val course = values.getValue("level")
        val edges = c.clipBounds
        for (i in 0..10) {
            val y = i*102
            box(edges.left,y,edges.width(),102,if (i%2 == 0) 0x845238 else 0x8a583a)
            box(edges.left,y,edges.width(),5,0x563322)
            box(edges.left,y+5,edges.width(),3,0xb67a4b)
            for (j in 0..6) {
                val start = edges.left+(i*193+j*307)%edges.width()
                box(start,y+14+j*12,100+j*58,2,0x75472e)
            }
        }
        box(39,48,1178,1017,0x492e25)
        box(26,24,1178,1020,0x182248)
        box(26,24,1178,998,0x324797)
        box(47,43,1135,960,0x637bd2)
        box(51,47,1127,952,0x233977)
        box(106,79,1053,901,0x191d41)
        for (i in 4 downTo 0) box(91+3*i,64+5*i,1050,878,if (i%2==0) 0xffefc9 else 0xbb9867)
        for (i in 0..8) {
            val y = 119+i*96
            c.drawCircle(128f,y.toFloat(),21f,ink(0x927243))
            c.drawCircle(128f,y.toFloat(),17f,ink(0x172140))
            box(18,y-9,115,25,0x131831)
            box(18,y-10,115,17,0x93a4ba)
            box(18,y-8,115,6,0xffffff)
        }

        c.save()
        c.translate(428f,365f)
        c.rotate(-1f)
        box(-249,-211,518,460,0xb59668)
        box(-259,-224,518,460,0xfffef6)
        image("course$course",-240f,-204f,480f)
        c.restore()
        // The paper caption is drawn by the reader using the course directory.
        box(227,506,402,80,0x253675)
        box(740,154,358,440,0x552f22)
        box(732,146,358,440,0x24232b)
        for (i in 0..8) {
            box(747+i*38,162,23,20,0xffefc9)
            box(747+i*38,550,23,20,0xffefc9)
        }
        printLine("FILM LEFT",911f,246f,306f,52f,0xffcf52)
        printLine(values.getValue("film").toString(),911f,385f,300f,140f,0xffffff)
        printLine("TAKEN "+values.getValue("photos"),911f,510f,275f,40f,0xffcf52)

        // getLevelProgress uses the linked WorldBlock index and local moveTime.
        // Blocks have unequal lengths. Each tie group represents one section.
        val count = sections[course]
        val delta = values.getValue("rail") - 0x800f5a40.toInt()
        val part = Float.fromBits(values.getValue("moveTime"))
        if (delta !in 0 until count*28 || delta%28 != 0 || part !in 0f..1f) return
        for (i in 0..27) {
            box(190+i*33,830,18,58,0x674124)
            box(190+i*33,830,14,52,0xad723f)
        }
        for (y in listOf(835,867)) {
            box(177,y,942,13,0x3b414c)
            box(177,y,942,5,0x9ca8ae)
        }
        // Rainbow Cloud has one stationary block and no goal gate.
        if (course != 6) {
            image("gate",900f,684f,238f)
            for (i in 0..count) c.drawCircle(272f+558f*i/count,857f,6f,ink(0x613c26))
        }
        val x = if (course == 6) 638f else 272f+558f*(delta/28+part)/count
        image("vehicle",x-142f,674f,284f)
    }
}
