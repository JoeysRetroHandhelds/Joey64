package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap
import org.json.JSONArray
import org.json.JSONObject

/** Goemon's portrait and purse above three hanging strength lanterns. */
internal object FestivalStall {
    /** The scene loader indexes a table of name, entry point and resource number. */
    fun prepare(spec: JSONObject, rom: ByteArray) {
        val start = spec.getString("festivalScenes").toInt(16)
        fun word(at: Int): Int {
            var value = 0
            for (i in 0..3) value = value shl 8 or (rom[at+i].toInt() and 255)
            return value
        }
        val resources = JSONArray()
        for (i in 0 until 266) {
            val at = start + i*12
            val name = word(at)
            val entry = word(at+4)
            val resource = word(at+8)
            if (resource == 0) require(name == 0 && entry == 0)
            else require(name ushr 24 == 8 && entry ushr 24 == 8 && resource in 1..65535)
            resources.put(resource)
        }
        spec.put("festivalResources",resources)
    }

    fun portrait(hero: Int): String = if (hero == 0) "hero" else "hero$hero"

    fun matches(resources: JSONArray, row: Map<String,Int>): Boolean {
        val resource = resources.optInt(row.getValue("scene"),0)
        return resource != 0 && row["bank"] == resource && row.getValue("hero") in 0..3
    }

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
        if (row == null) c.drawCenteredImage(b,null,x,y-h,2*w,2*h,p)
        else row.tile(b,x-w,y-h,2*w,2*h)
    }

    private fun cover(c: Canvas, p: Paint, image: Bitmap) {
        val scale = maxOf((c.clipBounds.width()+2f)/image.width,1082f/image.height)
        val x = image.width*scale/2
        val y = image.height*scale/2
        c.drawBitmap(image,null,RectF(620-x,540-y,620+x,540+y),p)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        cover(c,p,art.getValue("cast"))
        val scale = minOf(c.clipBounds.width()*.89f,1550f)/mark.width
        stamp(c,p,mark,620f,515f,minOf(scale, 960f/mark.height))
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun paint(rgb: Int): Paint {
            p.color = 0xff000000.toInt() or rgb
            return p
        }
        fun box(x: Float,y: Float,w: Float,h: Float,rgb: Int) =
            c.drawRect(x-w/2,y-h/2,x+w/2,y+h/2,paint(rgb))
        fun oval(x: Float,y: Float,w: Float,h: Float,rgb: Int) =
            c.drawOval(x-w/2,y-h/2,x+w/2,y+h/2,paint(rgb))
        fun PageStrip.icon(key: String,x: Float,y: Float,s: Float) =
            stamp(c,p,art.getValue(key),x,y,s,this)
        fun PageStrip.total(key: String,x: Float,y: Float,count: Int) {
            val digits = values.getValue(key).toString().padStart(count,'0')
            digits.forEachIndexed { i,d ->
                icon(d.toString(),x+120f*(i-(count-1)/2f),y,12f)
            }
        }

        // Indigo shop curtains with a timber lattice and brass fittings.
        box(620f,540f,3200f,1080f,0x111430)
        for (i in -10..10) {
            val x = 620f+i*116
            box(x,540f,109f,1080f,if (i%2==0) 0x222656 else 0x1d224e)
            box(x-49,540f,4f,1080f,0x313368)
        }
        for (y in listOf(45f,1030f)) {
            box(620f,y,3200f,100f,0x210f19)
            box(620f,y,3200f,74f,0x843022)
            box(620f,y-28,3200f,12f,0xd75a29)
            box(620f,y+25,3200f,8f,0x501b22)
            for (i in -6..6) c.drawCircle(620f+174*i,y,10f,paint(0xeeb44a))
        }
        for (i in -1..1) {
            val x = 620f+348*i
            val lit = i+1 < values.getValue("strength")
            box(x,142f,12f,112f,0xffbf48)
            box(x,469f,18f,64f,0xed8f2a)
            box(x,507f,34f,48f,0xcb3426)
            oval(x,321f,262f,330f,0x140d20)
            oval(x,321f,244f,308f,if (lit) 0xf24422 else 0x424052)
            oval(x,321f,208f,306f,if (lit) 0xffb739 else 0x605867)
            for (j in -4..4) {
                val w = 234f-j*j*4
                box(x,321f+j*30,w,5f,if (lit) 0xcf4521 else 0x353047)
            }
            for (y in listOf(166f,476f)) {
                box(x,y,138f,37f,0x190f19)
                box(x,y,120f,12f,0xedaf4a)
            }
            p.alpha = if (lit) 255 else 58
            stamp(c,p,art.getValue("red"),x,321f,17f)
            p.alpha = 255
        }

        box(620f,755f,1170f,422f,0x240e17)
        box(620f,755f,1144f,396f,0xf9b544)
        box(620f,755f,1126f,378f,0x982d20)
        box(620f,755f,1088f,340f,0x451528)
        box(620f,755f,1074f,326f,0x220e19)
        box(571f,755f,7f,326f,0xb06c31)
        for (x in listOf(71f,1169f)) for (y in listOf(570f,940f))
            c.drawCircle(x,y,15f,paint(0xffdf72))
        with(PageStrip(c,paint(0xffffff))) {
            icon(portrait(values.getValue("hero")),190f,755f,11f)
            icon("x",305f,755f,6f)
            total("spares",440f,755f,2)
            draw((83f+567.5f)/2)
        }
        with(PageStrip(c,paint(0xffffff))) {
            icon("coin",685f,755f,14f)
            total("wallet",955f,755f,3)
            draw((574.5f+1157f)/2)
        }
    }
}
