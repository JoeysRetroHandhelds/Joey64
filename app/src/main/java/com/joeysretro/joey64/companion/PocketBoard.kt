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
        backdrop(c,art["tunnel98"] ?: art.getValue("tunnel"),1080f/464f,paint)
        // Team palettes stay resident after the menu textures have been recycled.
        fun crest(side: String): Bitmap? {
            fun word(s: String) = values.getValue(side+s)
            val key = (word("A")*31+word("B"))*31+word("C")
            return art["team$key"]
        }
        val away = crest("away") ?: return
        val home = crest("home") ?: return
        score(c,art,values,paint,away,home,false)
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
        score(c,art,values,paint,away,home,true)
    }

    // The early HUD uses a light-to-dark palette. Later games use coverage masks.
    // The sixteen-pixel stride includes transparent padding to the right of each letter.
    private val lettering = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun letter(src: Bitmap, early: Boolean): Bitmap = lettering.getOrPut(src) {
        val pixels = IntArray(src.width*src.height)
        src.getPixels(pixels,0,src.width,0,0,src.width,src.height)
        var left = src.width-1
        var right = 0
        for (i in pixels.indices) {
            val alpha = pixels[i] ushr 24
            if (alpha==0) continue
            left = minOf(left,i%src.width)
            right = maxOf(right,i%src.width)
            val light = if (early) 255-alpha*3/4 else 255
            val opacity = if (early) 255 else alpha
            pixels[i] = (opacity shl 24) or (light*0x010101)
        }
        val width = maxOf(1,right-left+1)
        val cropped = IntArray(width*src.height) { pixels[it/width*src.width+left+it%width] }
        Bitmap.createBitmap(cropped,width,src.height,Bitmap.Config.ARGB_8888)
    }

    private fun score(
        c: Canvas, art: Map<String,Bitmap>, v: Map<String,Int>, paint: Paint,
        away: Bitmap, home: Bitmap, field: Boolean
    ) {
        fun label(text: String, center: Float, y: Float, size: Float, limit: Float) {
            val tiles = text.map { ch ->
                if (ch==' ') null else letter(art.getValue(if (ch==':') "dot" else "type$ch"),!field)
            }
            val width = tiles.sumOf { (it?.width ?: 4)+1 }-1
            val scale = minOf(size,limit/width)
            var x = center-width*scale/2
            tiles.forEachIndexed { i, tile ->
                if (tile!=null) {
                    val cx = x+tile.width*scale/2
                    val dy = if (!field && text[i]==':') 2.3f*scale else 0f
                    fun draw(cy: Float) {
                        val w = tile.width*scale/2
                        val h = tile.height*scale/2
                        c.drawBitmap(tile,null,RectF(cx-w,cy-h,cx+w,cy+h),paint)
                    }
                    draw(y-dy)
                    if (dy>0) draw(y+dy)
                }
                x += ((tile?.width ?: 4)+1)*scale
            }
        }
        fun club(image: Bitmap, x: Float, y: Float, maxW: Float, maxH: Float) {
            val scale = minOf(maxW/image.width,maxH/image.height)
            val w = scale*image.width/2
            val h = scale*image.height/2
            c.drawBitmap(image,null,RectF(x-w,y-h,x+w,y+h),paint)
        }
        val quarter = v.getValue("quarter")
        val seconds = v.getValue("seconds")
        val time = "${seconds/60}:${(seconds%60).toString().padStart(2,'0')}"
        // Keep the 1998 header to the right of the stadium monitor.
        val inset = if ("tunnel98" in art) 112f else 0f
        label(if (quarter==5) "OT" else "Q$quarter",331f+inset,126f,10f,280f)
        label(time,827f+inset,126f,10f,500f)
        fun team(tile: Bitmap, side: String, x: Float, y: Float) {
            if (field) club(tile,x,442f,518f,380f) else club(tile,422f,y,575f,318f)
            label(v.getValue(side+"Score").toString(),x,y,15f,395f)
        }
        if (field) {
            team(away,"away",308f,745f)
            team(home,"home",932f,745f)
        } else {
            team(away,"away",925f,378f)
            team(home,"home",925f,702f)
        }
        val down = listOf("1ST","2ND","3RD","4TH")[v.getValue("down")-1]
        val target = v.getValue("target").toShort().toInt()
        val distance = when {
            target !in -399..399 -> "GL"
            v.getValue("yards")==0 -> "IN"
            else -> v.getValue("yards").toString()
        }
        label("$down AND $distance",620f,955f,8f,1060f)
    }
}
