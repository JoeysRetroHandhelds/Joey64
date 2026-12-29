package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object Breakaway {
    // The cartridge stores two horizontal samples per display pixel, including the 640x240 title.
    private val backdrops = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun backdrop(src: Bitmap, title: Boolean = false): Bitmap = backdrops.getOrPut(src) {
        val input = IntArray(640*240)
        src.getPixels(input,0,640,0,0,640,240)
        val pixels = IntArray(1280*240)
        for (y in 0 until 240) for (x in -320 until 960) {
            val distance = maxOf(0,-x,x-639)
            val row = if (title && y>204) 204-(y-204)/3 else y
            val pixel = input[row*640+when {
                x<0 -> -x/4
                x>639 -> 639-(x-639)/4
                else -> x
            }]
            val light = 80f/(80+distance) * (if (title) (209-y).coerceIn(5,32)/32f else 1f)
            fun channel(bit: Int) = ((pixel ushr bit and 255)*light).toInt() shl bit
            pixels[y*1280+x+320] = -0x1000000 or channel(16) or channel(8) or channel(0)
        }
        Bitmap.createBitmap(pixels,1280,240,Bitmap.Config.ARGB_8888)
    }

    private fun image(c: Canvas, paint: Paint, tile: Bitmap, x: Float, y: Float, scale: Float) {
        val w = tile.width*scale/4
        val h = tile.height*scale/2
        c.drawBitmap(tile,null,RectF(x-w,y-h,x+w,y+h),paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        image(c,Paint(Paint.FILTER_BITMAP_FLAG),backdrop(mark,true),620f,540f,4.5f)
    }

    fun title98(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        image(c,paint,backdrop(art.getValue("ice")),620f,540f,4.5f)
        val plate = plates.getOrPut(mark) {
            val pixels = IntArray(640*188)
            mark.getPixels(pixels,0,640,0,0,640,188)
            // Remove only the outside paper, keeping the white lettering and ice highlights.
            val queue = IntArray(pixels.size)
            var head = 0
            var tail = 0
            fun paper(i: Int) {
                val color = pixels[i]
                if (color != 0 && minOf(color ushr 16 and 255,color ushr 8 and 255,color and 255) >= 239) {
                    pixels[i] = 0
                    queue[tail++] = i
                }
            }
            for (i in pixels.indices) {
                val x = i%640
                val y = i/640
                if ((x<275 && y>=147) || (x<363 && y>=173)) pixels[i] = 0
                else if (x==0 || x==639 || y==0 || y==187 || y==146 || y==172) paper(i)
            }
            while (head<tail) {
                val i = queue[head++]
                if (i%640>0) paper(i-1)
                if (i%640<639) paper(i+1)
                if (i>=640) paper(i-640)
                if (i+640<pixels.size) paper(i+640)
            }
            // Feather the paper fringe in the cartridge's double-density horizontal grid.
            val original = pixels.copyOf()
            for (i in pixels.indices) {
                if (original[i]==0) continue
                val x = i%640
                val y = i/640
                var coverage = 0
                for (dy in -2..2) for (dx in -4..4) {
                    if (x+dx in 0..639 && y+dy in 0..187 && original[i+dy*640+dx]!=0) coverage++
                }
                pixels[i] = (pixels[i] and 0xffffff) or (coverage*coverage*255/2025 shl 24)
            }
            Bitmap.createBitmap(pixels,640,188,Bitmap.Config.ARGB_8888)
        }
        image(c,paint,plate,620f,540f,minOf(4.5f,maxOf(1240,c.clipBounds.width())/320f))
    }

    private val plates = java.util.WeakHashMap<Bitmap,Bitmap>()

    fun draw98(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) =
        matchup(c,art,values,true)

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) =
        matchup(c,art,values,false)

    private fun matchup(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>, classic: Boolean) {
        val home = values.getValue("home")
        val away = values.getValue("away")
        val pair = (home shl 16) or away
        if (values["game"] != pair || values["lineup"] != pair) return
        val left = art["team$away"] ?: return
        val right = art["team$home"] ?: return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        image(c,paint,backdrop(art.getValue("ice")),620f,540f,4.5f)
        val mark = art.getValue("logo")
        if (classic) {
            // Cut around the painted title plate, leaving the player and publisher marks on the title page.
            val badge = headers.getOrPut(mark) {
                val px = IntArray(360*140)
                mark.getPixels(px,0,360,24,12,360,140)
                for (i in px.indices) {
                    val x = i%360+24
                    val y = i/360+12
                    val edge = when {
                        y<58 -> 381
                        y<92 -> 381-(y-58)
                        y<116 -> 347
                        else -> 347-(y-116)*2
                    }
                    val bottom = if (x>110) 146 else 152
                    val margin = minOf(edge-x,bottom-y)
                    val outer = y<29 || x<94 || x>328 || y>132
                    val opacity = if (outer) minOf(255,(255-(px[i] ushr 16 and 255))*3) else 255
                    px[i] = (px[i] and 0xffffff) or ((opacity*margin.coerceIn(0,8)/8) shl 24)
                }
                Bitmap.createBitmap(px,360,140,Bitmap.Config.ARGB_8888)
            }
            image(c,paint,badge,620f,238f,3.2f)
            // The team picker projects 64x32 textures onto wider badges than the title sampling ratio.
            fun crest(tile: Bitmap, x: Float) {
                c.drawBitmap(tile,null,RectF(x-189f,540f,x+189f,808f),paint)
            }
            crest(left,272f)
            crest(right,968f)
            image(c,paint,art.getValue("at"),620f,672f,5f)
            result(c,art,values,paint,true)
            return
        }
        val header = headers.getOrPut(mark) {
            val px = IntArray(640*240)
            mark.getPixels(px,0,640,0,0,640,240)
            for (i in px.indices) {
                val x = i%640
                val y = i/640
                val alpha = minOf(x,639-x,207-y).coerceIn(0,32)*255/32
                px[i] = (px[i] and 0xffffff) or (alpha shl 24)
            }
            Bitmap.createBitmap(px,640,240,Bitmap.Config.ARGB_8888)
        }
        image(c,paint,header,620f,265f,2.4f)
        fun club(tile: Bitmap, center: Float) {
            image(c,paint,tile,center,633f,minOf(810f/tile.width,300f/tile.height))
        }
        club(left,267f)
        club(right,973f)
        image(c,paint,art.getValue("at"),620f,633f,5f)
        result(c,art,values,paint,false)
    }

    // Both cartridges carry the same two sheets. The labels are sampled twice as
    // wide as the jersey figures, with proportional spacing for the clock.
    private val type = "0123456789:STNDRO".toList().zip(listOf(
        Rect(0,75,22,87), Rect(24,25,37,37), Rect(24,72,44,84), Rect(80,34,103,46),
        Rect(40,60,63,72), Rect(204,36,227,49), Rect(204,49,227,61), Rect(164,11,185,23),
        Rect(204,0,228,12), Rect(104,56,127,68), Rect(152,24,161,34), Rect(160,37,183,49),
        Rect(228,39,253,51), Rect(0,63,22,75), Rect(24,37,49,50), Rect(180,49,203,61),
        Rect(48,0,73,12)
    )).toMap()
    private val figures = arrayOf(
        Rect(48,35,62,56), Rect(0,49,13,70), Rect(24,37,38,58), Rect(32,66,46,87),
        Rect(0,21,14,42), Rect(16,58,30,79), Rect(48,56,62,77), Rect(32,0,46,21),
        Rect(16,0,30,21), Rect(0,0,14,21)
    )

    private val labels = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun result(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, paint: Paint, classic: Boolean) {
        val y = if (classic) 940f else 912f
        fun goals(score: Int, x: Float) {
            val number = score.toString()
            number.forEachIndexed { i, ch ->
                val cx = x+(i-(number.length-1)*.5f)*134f
                c.drawBitmap(art.getValue("numbers"),figures[ch-'0'],RectF(cx-56f,y-84f,cx+56f,y+84f),paint)
            }
        }
        goals(values.getValue("awayScore"),if (classic) 272f else 267f)
        goals(values.getValue("homeScore"),if (classic) 968f else 973f)
        val sheet = art.getValue("type")
        val lettering = labels.getOrPut(sheet) {
            val pixels = IntArray(sheet.width*sheet.height)
            sheet.getPixels(pixels,0,sheet.width,0,0,sheet.width,sheet.height)
            for (i in pixels.indices) {
                val pixel = pixels[i]
                val light = 128 + (pixel and 255)/2
                pixels[i] = (pixel and -0x1000000) or (light*0x010101)
            }
            Bitmap.createBitmap(pixels,sheet.width,sheet.height,Bitmap.Config.ARGB_8888)
        }
        fun label(text: String, cy: Float, size: Float) {
            val width = text.sumOf { type.getValue(it).width()+3 }
            var x = 620f-(width-3)*size/4
            for (ch in text) {
                val src = type.getValue(ch)
                val w = src.width()*size/2
                val h = src.height()*size/2
                c.drawBitmap(lettering,src,RectF(x,cy-h,x+w,cy+h),paint)
                x += w+1.5f*size
            }
        }
        val period = when (values.getValue("period")) {
            1 -> "1ST"
            2 -> "2ND"
            3 -> "3RD"
            else -> "OT"
        }
        val seconds = values.getValue("seconds")
        val clock = "${seconds/60}:${(seconds%60).toString().padStart(2,'0')}"
        label(period,if (classic) 484f else y-74f,5.3f)
        label(clock,if (classic) y else y+40f,6.5f)
    }

    private val headers = java.util.WeakHashMap<Bitmap,Bitmap>()
}
