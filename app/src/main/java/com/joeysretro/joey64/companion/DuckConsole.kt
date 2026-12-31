package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Duck Dodgers. UVTX scenery, UVBT life meter and UVFT numerals. */
internal object DuckConsole {
    private val padded = WeakHashMap<Bitmap, Bitmap>()

    // Clear sampling border around the cartridge's tightly packed glyphs.
    private fun border(src: Bitmap) = padded.getOrPut(src) {
        val w = src.width+2
        val h = src.height+2
        val pixels = IntArray(w*h)
        src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
        Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    private fun stamp(c: Canvas, p: Paint, src: Bitmap, x: Float, y: Float, scale: Float) {
        val b = border(src)
        val w = b.width*scale/2
        val h = b.height*scale/2
        c.drawCenteredImage(b,null,x,y-h,2*w,2*h,p)
    }

    private val composites = WeakHashMap<Bitmap, Bitmap>()

    private fun space(c: Canvas, p: Paint, title: Boolean = false) {
        c.drawColor(0xff060828.toInt())
        val r = java.util.Random(353)
        for (i in 0 until 520) {
            val x = r.nextFloat()*1920-340
            val y = r.nextFloat()*1080
            if (title && ((y<480 && x in 12f..1228f) || (x in 260f..700f && y>460))) continue
            if (title && x in 775f..1175f && y in 430f..836f) continue
            if (!title && x<300 && y<290) continue
            if (y>620 && (x in 410f..830f || y>898)) continue
            val size = 1+r.nextFloat()*2
            p.setColor(if (i%5==0) 0xffadbafc.toInt() else 0xff484d8a.toInt())
            c.drawCircle(x,y,size,p)
            if (i%29==0) {
                p.setColor(0xffd1edff.toInt())
                c.drawOval(x-2,y-12,x+2,y+12,p)
                c.drawOval(x-9,y-2,x+9,y+2,p)
            }
        }
    }

    private fun planet(c: Canvas, p: Paint, art: Map<String, Bitmap>, x: Float, y: Float, scale: Float) {
        val top = if (scale>5f) art.getValue("pole") else art.getValue("north")
        val globe = composites.getOrPut(top) {
            val pixels = IntArray(4096)
            top.getPixels(pixels,0,64,0,0,64,32)
            (if (top===art["pole"]) art.getValue("base") else art.getValue("south")).getPixels(pixels,2048,64,0,0,64,32)
            Bitmap.createBitmap(pixels,64,64,Bitmap.Config.ARGB_8888)
        }
        stamp(c,p,globe,x,y,scale)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        space(c,p,true)
        val banner = composites.getOrPut(mark) {
            val pixels = IntArray(256*96)
            // The European sign ends after two tiles on the second row.
            val european = "tile10" !in art
            val backdrop = if (european) 0x20295a else 0x31316a
            for (i in 0..(if (european) 9 else 10)) {
                val b = if (i==0) mark else art.getValue("tile$i")
                b.getPixels(pixels,(i%8)*32+(i/8)*64*256,256,0,0,b.width,b.height)
            }
            // The curved sign's two backdrop inks flank the outlined letters.
            for (i in pixels.indices) {
                val v = pixels[i] and 0xffffff
                val x = i%256
                val y = i/256
                if (v==0 || v==backdrop) pixels[i]=0
                // The model normally trims white texels outside the sign.
                if (v==0xffffff && (european || y < 39 || (x<65 && y<52) || (x in 85..130 && y<43))) {
                    val inside = (-4..4).any { dy ->
                        (-4..4).any { dx ->
                            val rgb = pixels.getOrNull(i+dy*256+dx) ?: 0
                            x+dx in 0..255 && dx*dx+dy*dy<=12 &&
                                (rgb ushr 16 and 255)>100 &&
                                (if (european) (rgb and 255)<100 else (rgb ushr 8 and 255)<90)
                        }
                    }
                    if (!inside) pixels[i]=0
                }
            }
            Bitmap.createBitmap(pixels,256,96,Bitmap.Config.ARGB_8888)
        }
        stamp(c,p,banner,620f,276f,4.46f)
        planet(c,p,art,976f,633f,5.6f)
        fun oval(x: Float,y: Float,w: Float,h: Float,color: Int) {
            p.setColor(color or 0xff000000.toInt())
            c.drawOval(x-w,y-h,x+w,y+h,p)
        }
        oval(620f,1500f,1300f,554f,0x9593b4)
        oval(620f,1520f,1300f,554f,0x535371)
        oval(478f,1009f,296f,32f,0x222343)
        for (side in listOf(-1f,1f)) {
            val fin = Path().apply {
                moveTo(478f+side*70,744f)
                quadTo(478f+side*210,782f,478f+side*180,1012f)
                quadTo(478f+side*144,904f,478f+side*54,890f)
                close()
            }
            p.setColor(0xffd44516.toInt())
            c.drawPath(fin,p)
        }
        oval(478f,990f,67f,19f,0x222337)
        oval(478f,747f,110f,259f,0x837990)
        oval(466f,736f,98f,247f,0xe2dacf)
        oval(441f,706f,59f,192f,0xfffeed)
        oval(478f,713f,102f,102f,0x4d4660)
        oval(478f,713f,94f,94f,0xaca6bf)
        oval(478f,713f,83f,83f,0x0b1039)
        stamp(c,p,art.getValue("duck"),478f,715f,3.3f)
        oval(478f,902f,91f,15f,0x514963)
        oval(478f,909f,89f,11f,0xd24016)
    }

    private fun layer(art: Map<String,Bitmap>, id: Int): Bitmap {
        val src = art.getValue("p${id}_0")
        return composites.getOrPut(src) {
            val pixels = IntArray(48*42)
            src.getPixels(pixels,0,48,0,0,24,42)
            art.getValue("p${id}_1").getPixels(pixels,24,48,0,0,24,42)
            Bitmap.createBitmap(pixels,48,42,Bitmap.Config.ARGB_8888)
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        space(c,p)
        planet(c,p,art,158f,151f,3.8f)
        fun circle(x: Float,y: Float,r: Float,col: Int) {
            p.setColor(0xff000000.toInt() or col)
            c.drawCircle(x,y,r,p)
        }
        fun dial(x: Float,y: Float,r: Float) {
            circle(x,y,r+13,0x151236)
            circle(x,y,r+9,0x8374ab)
            circle(x,y,r+3,0x50467c)
            circle(x,y,r-9,0x241f51)
            circle(x,y,r-16,0x0f1036)
        }
        p.setStyle(Paint.Style.STROKE)
        p.setStrokeWidth(5f)
        p.setColor(0xff494586.toInt())
        c.drawOval(-92f,238f,1332f,831f,p)
        c.drawOval(-116f,210f,1356f,859f,p)
        p.setStyle(Paint.Style.FILL)
        val hp = values.getValue("hp")
        dial(620f,318f,275f)
        val meter = PageStrip(c,p)
        fun segment(src: Bitmap,x: Float,y: Float) {
            val b = border(src)
            meter.tile(b,x-b.width*5.5f,y-b.height*5.5f,b.width*11f,b.height*11f)
        }
        segment(layer(art,23),650f,318f)
        for (j in 0 until hp) segment(art.getValue("p${27-j}_0"),710f,466.5f-j*99f)
        segment(layer(art,23-hp),650f,318f)
        meter.draw(620f)
        fun number(value: Int,x: Float,y: Float,scale: Float) {
            val glyphs = value.toString().map { art.getValue(it.toString()) }
            val row = PageStrip(c,p)
            var left = 0f
            for (glyph in glyphs) {
                val b = border(glyph)
                row.tile(b,left,y-b.height*scale/2,b.width*scale,b.height*scale)
                left+=(glyph.width+1)*scale
            }
            row.draw(x)
        }
        number(values.getValue("lives"),620f,739f,15f)
        for (i in 0..1) {
            val x = 237f+i*766f
            dial(x,706f,178f)
            stamp(c,p,art.getValue(if(i==0) "atom" else "star"),x,706f,10f)
            number(values.getValue(if(i==0) "atoms" else "stars"),x,977f,11f)
        }
    }
}




