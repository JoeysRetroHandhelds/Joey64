package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Rampage World Tour. The laboratory and the three solo health bars. */
internal object CityWreck {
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

    private val lab = WeakHashMap<Bitmap,Bitmap>()
    private val globe = WeakHashMap<Bitmap,Bitmap>()

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val room = lab.getOrPut(mark) {
            val pixels = IntArray(318*240)
            for (i in 0..3) {
                val part = art.getValue("lab$i")
                val at = (i%2)*160 + if (i<2) 0 else 40*318
                part.getPixels(pixels,at,318,0,0,part.width,part.height)
            }
            Bitmap.createBitmap(pixels,318,240,Bitmap.Config.ARGB_8888)
        }
        val logo = globe.getOrPut(mark) {
            val other = art.getValue("right")
            val w = mark.width+other.width
            val pixels = IntArray(w*96)
            mark.getPixels(pixels,0,w,0,0,mark.width,mark.height)
            other.getPixels(pixels,mark.width,w,0,0,other.width,other.height)
            Bitmap.createBitmap(pixels,w,96,Bitmap.Config.ARGB_8888)
        }
        val w = maxOf(716f,c.clipBounds.width()*.5f)
        val h = w*240/318
        c.drawBitmap(room,null,RectF(620-w,540-h,620+w,540+h),p)
        c.drawColor(0x62040716)
        p.setColorFilter(PorterDuffColorFilter(0xff050512.toInt(),PorterDuff.Mode.SRC_IN))
        stamp(c,p,logo,620f,553f,3.82f)
        p.setColorFilter(null)
        stamp(c,p,logo,620f,540f,3.8f)
    }

    private val portraits = WeakHashMap<Bitmap,Bitmap>()

    // Index zero also occurs inside the portraits. Preserve the exterior,
    // then continue the surrounding shading inward one pixel at a time.
    private fun portrait(source: Bitmap, lizzie: Boolean): Bitmap = portraits.getOrPut(source) {
        val w = source.width+2
        val h = source.height+2
        val pixels = IntArray(w*h)
        source.getPixels(pixels,w+1,w,0,0,w-2,h-2)
        val outside = BooleanArray(pixels.size)
        val queue = IntArray(pixels.size)
        var tail = 0
        fun visit(i: Int) {
            if (!outside[i] && pixels[i] ushr 24 == 0) {
                outside[i] = true
                queue[tail++] = i
            }
        }
        visit(0)
        var head = 0
        while (head<tail) {
            val i = queue[head++]
            if (i%w>0) visit(i-1)
            if (i%w<w-1) visit(i+1)
            if (i>=w) visit(i-w)
            if (i<pixels.size-w) visit(i+w)
        }
        // The notch below Lizzie's horn connects to the rim on row 21.
        if (lizzie && source.width==93 && source.height==147) {
            for (y in 21..24) for (x in 63..67) outside[(y+1)*w+x+1] = false
        }
        while (true) {
            tail = 0
            val colors = ArrayList<Int>()
            for (i in pixels.indices) {
                if (outside[i] || pixels[i] ushr 24 != 0) continue
                var r = 0
                var g = 0
                var b = 0
                var count = 0
                for (y in -1..1) for (x in -1..1) {
                    val color = pixels[i+y*w+x]
                    if (color ushr 24 == 0) continue
                    r += color ushr 16 and 255
                    g += color ushr 8 and 255
                    b += color and 255
                    count++
                }
                if (count>0) {
                    queue[tail++] = i
                    colors.add(0xff000000.toInt() or (r/count shl 16) or (g/count shl 8) or (b/count))
                }
            }
            if (tail==0) break
            for (k in 0 until tail) pixels[queue[k]]=colors[k]
        }
        val filled = IntArray(source.width*source.height) { n ->
            val i = w+1+n%source.width+n/source.width*w
            pixels[i]
        }
        Bitmap.createBitmap(filled,source.width,source.height,Bitmap.Config.ARGB_8888)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val id = when (values.getValue("slot")) {
            33 -> 0
            155 -> 1
            263 -> 2
            else -> return
        }
        val hp = values.getValue("hp")
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val edge = c.clipBounds.width()*.5f
        val dark = 0xff08091c.toInt()
        val accent = when (id) {
            0 -> 0xffe28936.toInt()
            1 -> 0xff35e946.toInt()
            else -> 0xff549dff.toInt()
        }
        fun rect(l: Float,t: Float,r: Float,b: Float,color: Int) {
            p.setColor(color)
            c.drawRect(l,t,r,b,p)
        }
        c.drawColor(0xff04043b.toInt())
        stamp(c,p,art.getValue("moon"),1045f,155f,2.9f)
        val cloud = art.getValue("cloud")
        c.drawBitmap(cloud,null,RectF(620-edge,210f,620+edge,693f),p)
        rect(620-edge,691f,620+edge,1080f,0xff941078.toInt())
        // Stepped rooftops below the side-scrolling sky.
        for (i in -8..8) {
            val x = 620+i*136f
            val top = 408f+((i+9)*83%216)
            rect(x-69,top,x+69,842f,0xff202344.toInt())
            rect(x-53,top-25,x+23,top,0xff202344.toInt())
            rect(x-42,top-61,x-33,top,0xff202344.toInt())
            rect(x-69,top,x+69,top+9,0xff525080.toInt())
            for (a in 0..3) for (b in 0..10) {
                val l = x-52+a*28
                val y = top+26+b*36
                if (y<789) rect(l,y,l+19,y+21,if ((i+a+b*5)%4==0) 0xffe7a754.toInt() else 0xff404475.toInt())
            }
        }
        rect(620-edge,772f,620+edge,1080f,dark)
        rect(620-edge,772f,620+edge,785f,0xff778096.toInt())
        val hero = portrait(art.getValue("hero$id"), id==1)
        val scale = 716f/hero.height
        p.setColorFilter(PorterDuffColorFilter(dark,PorterDuff.Mode.SRC_IN))
        stamp(c,p,hero,632f,438f,scale)
        p.setColorFilter(null)
        stamp(c,p,hero,620f,427f,scale)
        val badge = art.getValue("badge$id")
        stamp(c,p,badge,337f,878f,11.5f)
        val glyphs = (hp.toString()+"/100").map { art.getValue(if(it=='/') "slash" else it.toString()) }
        val span = glyphs.sumOf { it.width+3 }-3
        var left = 899f-span*1.9f
        for (g in glyphs) {
            stamp(c,p,g,left+g.width*1.9f,878f,3.8f)
            left += (g.width+3)*3.8f
        }
        rect(80f,959f,1160f,1039f,0xff656775.toInt())
        rect(85f,964f,1155f,1034f,0xff03030c.toInt())
        rect(90f,969f,1150f,1029f,0xff30263a.toInt())
        rect(90f,969f,90+10.6f*hp,1029f,accent)
        rect(90f,969f,90+10.6f*hp,979f,0x58ffffff)
    }
}


