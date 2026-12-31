package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.sin

internal object TourGuide {
    private val cache = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun samples(src: Bitmap): IntArray {
        val pixels = IntArray(src.width*src.height)
        src.getPixels(pixels,0,src.width,0,0,src.width,src.height)
        return pixels
    }

    private fun piece(c: Canvas, tile: Bitmap, x: Float, y: Float, scale: Float, paint: Paint) {
        val w = tile.width*scale/2
        val h = tile.height*scale/2
        c.drawCenteredImage(tile,null,x,y-h,2*w,2*h,paint)
    }

    // Reuse the course's cloud, distant tree line and mown grass textures.
    private fun scene(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap, play: Boolean, paint: Paint) {
        val turf = art.getValue("grass")
        val landscape = cache.getOrPut(turf) {
            val grass = samples(turf)
            val sky = samples(art.getValue("clouds"))
            val woods = List(4) { samples(art.getValue("grove$it")) }
            val rgb = IntArray(480*240)
            for (y in 0..239) for (x in 0..479) {
                val horizon = 146+(5*sin(x*0.036)).toInt()
                val v = if (y >= horizon) {
                    val d = y-horizon+14
                    val u = (x-240)*28/d
                    val z = 8300/d
                    val sample = grass[(z and 31)*32+(u and 31)]
                    fun shade(bit: Int) = minOf(255,(sample ushr bit and 255)*3/2) shl bit
                    -0x1000000 or shade(16) or shade(8) or shade(0)
                } else {
                    val row = y-horizon+64
                    val tree = if (row >= 0) woods[x/64%4][row*64+x%64] else 0
                    if (tree ushr 24 != 0) tree else {
                        fun sample(u: Int, v: Int) = sky[(v%32)*32+u%32] ushr 24
                        fun band(row: Int) = (sample(x/8,row)*(8-x%8)+sample(x/8+1,row)*(x%8))/8
                        val cloud = (band(y/8)*(8-y%8)+band(y/8+1)*(y%8))/8
                        val light = 109+y/2+cloud/6
                        -0x1000000 or (light shl 16) or ((light+24) shl 8) or minOf(255,light+66)
                    }
                }
                rgb[y*480+x] = v
            }
            Bitmap.createBitmap(rgb,480,240,Bitmap.Config.ARGB_8888)
        }
        piece(c,landscape,620f,540f,4.5f,paint)
        if (play) {
            paint.color = 0x9014262a.toInt()
            c.drawRect(-460f,0f,1700f,1080f,paint)
            paint.alpha = 255
        }
        val outline = art.getValue("rim")
        val logo = cache.getOrPut(outline) {
            val p = samples(outline)
            for (i in p.indices) p[i] = (p[i] and -0x1000000) or 0xffffff
            val x = (256-mark.width)/2
            val y = (96-mark.height)/2
            val colors = samples(mark)
            for (j in colors.indices) if (colors[j] ushr 24 != 0) {
                p[(y+j/mark.width)*256+x+j%mark.width] = colors[j]
            }
            Bitmap.createBitmap(p,256,96,Bitmap.Config.ARGB_8888)
        }
        piece(c,logo,620f,if (play) 161f else 240f,4.2f,paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        scene(c,art,mark,false,paint)
        piece(c,art.getValue("tee"),620f,834f,8f,paint)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val course = values.getValue("course")
        val hole = values.getValue("hole")
        val index = 18*course+hole
        val plan = art.getValue("green$index")
        // Each of the 72 pairs of planes has a unique width/height combination.
        val size = (plan.width shl 16) or plan.height
        if (values["shape"] != size || values["mask"] != size) return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        scene(c,art,art.getValue("logo"),true,paint)
        val fairway = cache.getOrPut(plan) {
            val px = samples(plan)
            val matte = samples(art.getValue("matte$index"))
            for (i in px.indices) {
                val color = if (px[i] ushr 24 == 0) 0x153c26 else px[i]
                fun brighten(bit: Int) = minOf(255,(color ushr bit and 255)*4/3) shl bit
                px[i] = (matte[i] and -0x1000000) or brighten(16) or brighten(8) or brighten(0)
            }
            Bitmap.createBitmap(px,plan.width,plan.height,Bitmap.Config.ARGB_8888)
        }
        piece(c,fairway,886f,667f,minOf(710f/plan.height,550f/plan.width),paint)
        piece(c,art.getValue("cup$course"),332f,526f,5f,paint)
        fun tint(key: String, color: Int): Bitmap {
            val src = art.getValue(key)
            return cache.getOrPut(src) {
                val px = samples(src)
                for (i in px.indices) px[i] = (px[i] and -0x1000000) or color
                Bitmap.createBitmap(px,src.width,src.height,Bitmap.Config.ARGB_8888)
            }
        }
        piece(c,tint("flag",0xca272c),341f,866f,12f,paint)
        // Leave clear texels around the upright numerals for bilinear filtering.
        val digits = (hole+1).toString().map {
            val src = art.getValue("d$it")
            cache.getOrPut(src) {
                val width = src.width+2
                val pixels = IntArray(width*src.height)
                src.getPixels(pixels,1,width,0,0,src.width,src.height)
                for (i in pixels.indices) pixels[i] = (pixels[i] and -0x1000000) or 0xffffff
                Bitmap.createBitmap(pixels,width,src.height,Bitmap.Config.ARGB_8888)
            }
        }
        val strip = PageStrip(c,paint)
        var x = 0f
        for (d in digits) {
            strip.tile(d,x,870f-4.5f*d.height,9f*d.width,9f*d.height)
            x += 9f*d.width
        }
        strip.draw(278f)
    }
}
