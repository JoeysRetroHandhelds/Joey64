package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object PocketBoard {
    private val cache = java.util.WeakHashMap<Bitmap,Bitmap>()

    private fun stamp(c: Canvas, image: Bitmap, y: Float, scale: Float, paint: Paint) {
        val w = image.width*scale/2
        val h = image.height*scale/2
        c.drawBitmap(image,null,RectF(620f-w,y-h,620f+w,y+h),paint)
    }

    private fun backdrop(c: Canvas, image: Bitmap, scale: Float, paint: Paint) {
        val extended = cache.getOrPut(image) {
            val w = image.width
            val h = image.height
            val src = IntArray(w*h)
            image.getPixels(src,0,w,0,0,w,h)
            val ew = w+480
            val eh = h+240
            val pixels = IntArray(ew*eh) { -0x1000000 }
            // A summed-area table keeps the soft border independent of the blur radius.
            val stride = w+1
            val sums = IntArray(stride*(h+1))
            for (shift in 0..16 step 8) {
                for (y in 0 until h) {
                    var total = 0
                    for (x in 0 until w) {
                        total += src[y*w+x] ushr shift and 255
                        sums[(y+1)*stride+x+1] = sums[y*stride+x+1]+total
                    }
                }
                for (y in -120 until h+120) for (x in -240 until w+240) {
                    val dst = (y+120)*ew+x+240
                    val depth = maxOf(-x,x+1-w,-y,y+1-h)
                    if (depth <= -8) {
                        pixels[dst] = src[y*w+x] or -0x1000000
                        continue
                    }
                    val r = minOf(52,(depth+8)/2)
                    val col = x.coerceIn(0,w-1)
                    val row = y.coerceIn(0,h-1)
                    val l = maxOf(0,col-r)
                    val t = maxOf(0,row-r)
                    val right = minOf(w,col+r+1)
                    val bottom = minOf(h,row+r+1)
                    val sum = sums[bottom*stride+right]-sums[bottom*stride+l]-
                        sums[t*stride+right]+sums[t*stride+l]
                    val value = sum*48/((right-l)*(bottom-t)*(48+maxOf(0,depth)))
                    pixels[dst] = pixels[dst] or (value shl shift)
                }
            }
            Bitmap.createBitmap(pixels,ew,eh,Bitmap.Config.ARGB_8888)
        }
        stamp(c,extended,540f,scale,paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val width = maxOf(1240,c.clipBounds.width())
        backdrop(c,mark,minOf(width.toFloat()/mark.width,1080f/mark.height),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if ("field0" in art) {
            exhibition(c,art,values,paint)
            return
        }
        backdrop(c,art.getValue("tunnel"),1080f/464f,paint)
        // Team palettes stay resident after the menu textures have been recycled.
        fun crest(side: String): Bitmap? {
            fun word(s: String) = values.getValue(side+s)
            val key = (word("A")*31+word("B"))*31+word("C")
            return art["team$key"]
        }
        val away = crest("away") ?: return
        val home = crest("home") ?: return
        stamp(c,away,390f,minOf(3.35f,510f/away.width),paint)
        stamp(c,home,752f,minOf(3.35f,510f/home.width),paint)
    }

    // QBC 2000 uses roster IDs instead of two fixed palette slots.
    private val codes = "SF CHI CIN BUF DEN CLE TB ARZ SD KC IND DAL MIA PHI ATL NYG JAX NYJ DET GB CAR NE OAK STL BAL WAS NO SEA PIT TEN MIN"
        .split(' ').map { name -> name.padEnd(4,'\u0000').fold(0) { value,ch -> (value shl 8) or ch.code } }
    private val badges = java.util.WeakHashMap<Bitmap,Bitmap>()
    private val fields = java.util.WeakHashMap<Bitmap,Bitmap>()

    private fun exhibition(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, paint: Paint) {
        fun team(side: String): Bitmap? {
            // In 2001 the numeric ID can disagree with the abbreviation (TEN/18).
            val id = values[side] ?: codes.indexOf(values.getValue(side+"Code"))
            if (codes.getOrNull(id) != values.getValue(side+"Code")) return null
            val badge = art["club$id"] ?: return null
            if (badge.width != 152) return badge
            // The last two columns are row padding, outside the declared 150-pixel image.
            return badges.getOrPut(badge) {
                val pixels = IntArray(150*badge.height)
                badge.getPixels(pixels,0,150,0,0,150,badge.height)
                Bitmap.createBitmap(pixels,150,badge.height,Bitmap.Config.ARGB_8888)
            }
        }
        val away = team("away") ?: return
        val home = team("home") ?: return
        val modern = "home" !in values
        val field = fields.getOrPut(art.getValue("field0")) {
            // Rejoin the four front-end quadrants, omitting the menu rail and help strip.
            val pixels = IntArray(560*420)
            for (i in 0..3) {
                val start = (i/2)*210*560+(i%2)*280
                art.getValue("field$i").getPixels(pixels,start,560,0,0,280,210)
            }
            val width = if (modern) 534 else 432
            val height = if (modern) 294 else 344
            val top = if (modern) 70 else 76
            val turf = IntArray(width*height) { i -> pixels[(top+i/width)*560+560-width+i%width] }
            Bitmap.createBitmap(turf,width,height,Bitmap.Config.ARGB_8888)
        }
        backdrop(c,field,1080f/field.height,paint)
        val scale = if (modern) 3.1f else 5.8f
        stamp(c,away,305f,scale,paint)
        stamp(c,home,775f,scale,paint)
    }
}
