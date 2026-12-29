package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object ZoneCourt {
    private val cache = java.util.WeakHashMap<Bitmap,Bitmap>()

    private fun stamp(c: Canvas, tile: Bitmap, x: Float, y: Float, scale: Float, paint: Paint) {
        val w = tile.width*scale/2
        val h = tile.height*scale/2
        c.drawBitmap(tile,null,RectF(x-w,y-h,x+w,y+h),paint)
    }

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val poster = cache.getOrPut(mark) {
            val w = mark.width
            val h = mark.height
            val src = IntArray(w*h)
            mark.getPixels(src,0,w,0,0,w,h)
            // Fade outwards from the credit-free portion of the title artwork.
            val pixels = IntArray(480*300)
            val left = (480-w)/2
            val inset = (300-h)/2
            for (y in -inset until 300-inset) for (x in -left until 480-left) {
                val edge = maxOf(-x,x+1-w,-y,y+1-h)
                val dst = (y+inset)*480+x+left
                if (edge<=-3) {
                    pixels[dst] = src[y*w+x] or -0x1000000
                    continue
                }
                val row = y.coerceIn(0,h-1)
                val col = x.coerceIn(0,w-1)
                val radius = minOf(14,(edge+3)/2)
                val start = maxOf(0,col-radius)
                val end = minOf(w-1,col+radius)
                val top = maxOf(0,row-radius)
                val bottom = minOf(h-1,row+radius)
                var r = 0
                var g = 0
                var b = 0
                for (v in top..bottom) for (u in start..end) {
                    val color = src[v*w+u]
                    r += color ushr 16 and 255
                    g += color ushr 8 and 255
                    b += color and 255
                }
                val count = (end-start+1)*(bottom-top+1)
                fun shade(sum: Int) = sum*10/((10+maxOf(edge,0))*count)
                pixels[dst] = -0x1000000 or (shade(r) shl 16) or (shade(g) shl 8) or shade(b)
            }
            Bitmap.createBitmap(pixels,480,300,Bitmap.Config.ARGB_8888)
        }
        val scale = (c.clipBounds.width()/(mark.width+4f)).coerceIn(3.82f,5.35f)
        stamp(c,poster,620f,540f,scale,Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val home = values.getValue("home")
        val away = values.getValue("away")
        if (home==away || values["pair"] != (home shl 8 or away)) return
        val classic = "type" in art
        if (classic) {
            if (values["copy1"]!=values["pair"] || values["copy2"]!=values["pair"]) return
        } else for (i in 1..4) {
            if (values["home$i"]!=home || values["away$i"]!=away) return
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (classic || "map" in art) {
            val court = cache.getOrPut(art["map"] ?: art.getValue("tile0")) {
                val src = IntArray(65536)
                if (classic) {
                    for (i in 0..3) art.getValue("tile$i").getPixels(src,i*16384,128,0,0,128,128)
                } else art.getValue("map").getPixels(src,0,256,0,0,256,256)
                // The right strip is packed sideways in seven spare tile slots.
                val pixels = IntArray(288*224) { i ->
                    val x = i%288
                    val y = i/288
                    val offset = if (x<256) {
                        (y/128*2+x/128)*16384+y%128*128+x%128
                    } else {
                        (2+y/128)*16384+(96+y%32)*128+(y/32%4)*32+x-256
                    }
                    src[offset] or -0x1000000
                }
                Bitmap.createBitmap(pixels,288,224,Bitmap.Config.ARGB_8888)
            }
            stamp(c,court,620f,540f,maxOf(4.9f,c.clipBounds.width()/288f),paint)
            if (classic) {
                val sheet = art.getValue("type")
                val font = cache.getOrPut(sheet) {
                    // Drop the menu's blue cell fill and isolate each glyph for filtering.
                    val src = IntArray(128*48)
                    sheet.getPixels(src,0,128,0,0,128,48)
                    val glyphs = IntArray(162*56)
                    for (y in 0 until 48) for (x in 0 until 126) {
                        val ink = src[y*128+x]
                        if ((ink and 0xff0000)==0) continue
                        val u = x/7*9+1+x%7
                        val v = y/12*14+1+y%12
                        glyphs[v*162+u] = ink
                    }
                    Bitmap.createBitmap(glyphs,162,56,Bitmap.Config.ARGB_8888)
                }
                classicScore(c,font,values,home,away,paint)
                return
            }
            if (ready(values,home,away)) {
                courtScore(c,art,values,home,away)
                return
            }
            val first = art.getValue("club$away")
            val second = art.getValue("club$home")
            val scale = 3.55f
            val gap = 108f
            stamp(c,first,620f,540f-(gap+second.height*scale)/2,scale,paint)
            stamp(c,second,620f,540f+(gap+first.height*scale)/2,scale,paint)
            return
        }
        val lights = cache.getOrPut(art.getValue("lights")) {
            val src = IntArray(65536)
            art.getValue("lights").getPixels(src,0,256,0,0,256,256)
            // Rejoin four 128-square tiles and apply the game's inverted gray ramp.
            val pixels = IntArray(65536) { i ->
                val x = i%256
                val y = i/256
                val offset = (y/128*2+x/128)*16384+y%128*128+x%128
                val index = src[if ((offset/256)%2==0) offset else offset xor 4] ushr 24
                val gray = (31-index/8)*158/31
                -0x1000000 or (gray*0x10101)
            }
            Bitmap.createBitmap(pixels,256,256,Bitmap.Config.ARGB_8888)
        }
        // Stay above the empty divider at rows 220 through 222.
        val zoom = maxOf(5f,c.clipBounds.width()/256f)
        stamp(c,lights,620f,540f+maxOf(18f*zoom,99f*zoom-540f),zoom,paint)
        // The lineup can be available before the game clock and both score slots.
        if ("hud" in art && ready(values,home,away)) {
            scoreboard(c,art,values,home,away)
            return
        }
        stamp(c,art.getValue("club$away"),620f,339f,7.5f,paint)
        stamp(c,art.getValue("club$home"),620f,845f,7.5f,paint)
    }

    // The 1998 cartridge orders teams by division, starting with Golden State.
    private val clubs = listOf(
        "GOLDEN STATE|WARRIORS", "LOS ANGELES|CLIPPERS", "LOS ANGELES|LAKERS",
        "PHOENIX|SUNS", "PORTLAND|TRAIL BLAZERS", "SACRAMENTO|KINGS", "SEATTLE|SONICS",
        "DALLAS|MAVERICKS", "DENVER|NUGGETS", "HOUSTON|ROCKETS", "MINNESOTA|TIMBERWOLVES",
        "SAN ANTONIO|SPURS", "UTAH|JAZZ", "VANCOUVER|GRIZZLIES", "ATLANTA|HAWKS",
        "CHARLOTTE|HORNETS", "CHICAGO|BULLS", "CLEVELAND|CAVALIERS", "DETROIT|PISTONS",
        "INDIANA|PACERS", "MILWAUKEE|BUCKS", "TORONTO|RAPTORS", "BOSTON|CELTICS",
        "MIAMI|HEAT", "NEW JERSEY|NETS", "NEW YORK|KNICKS", "ORLANDO|MAGIC",
        "PHILADELPHIA|76ERS", "WASHINGTON|WIZARDS"
    )

    private fun classicScore(c: Canvas, font: Bitmap, values: Map<String,Int>, home: Int, away: Int, paint: Paint) {
        fun line(text: String, x: Float, y: Float, scale: Float) {
            val left = x-(text.length*8-1)*scale/2
            text.forEachIndexed { index, ch ->
                if (ch==' ') return@forEachIndexed
                val slot = when (ch) {
                    '0' -> 61
                    ':' -> 62
                    in '1'..'9' -> 52+(ch-'1')
                    else -> ch-'A'
                }
                val u = slot%18*9
                val v = slot/18*14
                val px = left+index*8*scale
                c.drawBitmap(font,Rect(u,v,u+9,v+14),RectF(px-scale,y-7*scale,px+8*scale,y+7*scale),paint)
            }
        }
        fun team(id: Int, points: Int, y: Float) {
            val club = clubs[id]
            val name = club.substringAfter('|')
            line(club.substringBefore('|'),407f,y-72f,6.6f)
            line(name,407f,y+52f,minOf(8.5f,695f/(name.length*8)))
            line(points.toString(),972f,y,if (points<100) 19f else 15f)
        }
        team(home,values.getValue("homeScore"),252f)
        team(away,values.getValue("awayScore"),828f)
        val period = values.getValue("period")
        line(if (period<4) "Q${period+1}" else "OT${period-3}",353f,540f,10f)
        val time = "${values.getValue("minutes")}:${values.getValue("seconds").toString().padStart(2,'0')}"
        line(time,786f,540f,11f)
    }

    // The player's shorts behind the credit lines: a clean row, and the cloth's left and right edge there.
    private val cloth = arrayOf(floatArrayOf(187f,104f,210f),floatArrayOf(198f,112f,204f),
        floatArrayOf(207f,117f,198f),floatArrayOf(216f,130f,185f))
    private val credits = arrayOf(95..222,54..262,121..199)

    /** The 320x240 title without its credit lines: each line is filled from the clean rows above and below it. */
    internal fun poster(src: IntArray): IntArray {
        val out = IntArray(320*240) { src[it] or -0x1000000 }
        fun blue(x: Int, y: Int) = src[y*320+x] and 255
        for (n in credits.indices) {
            val a = cloth[n]
            val b = cloth[n+1]
            for (y in a[0].toInt()+1..b[0].toInt()-n/2) {
                val t = (y-a[0])/(b[0]-a[0])
                val left = a[1]+(b[1]-a[1])*t
                val right = a[2]+(b[2]-a[2])*t
                fun tap(x: Int, row: FloatArray): FloatArray {
                    val line = row[0].toInt()
                    var at = when {
                        x<left -> x+row[1]-left
                        x>right -> x+row[2]-right
                        else -> row[1]+(x-left)*(row[2]-row[1])/(right-left)
                    }.coerceIn(0f,318.9f)
                    // A dark spot in the cloth is what is left of a letter's shadow.
                    if (x>left+2 && x<right-2) {
                        var step = 0
                        while (step<40 && minOf(blue(at.toInt()-1,line),blue(at.toInt(),line),blue(at.toInt()+1,line))<170) {
                            at = (at+1).coerceAtMost(row[2]-2)
                            step++
                        }
                    }
                    val f = at-at.toInt()
                    val p = src[line*320+at.toInt()]
                    val q = src[line*320+at.toInt()+1]
                    return FloatArray(3) { k ->
                        val shift = 16-8*k
                        ((p ushr shift) and 255)*(1-f)+((q ushr shift) and 255)*f
                    }
                }
                for (x in credits[n]) {
                    val u = tap(x,a)
                    val v = tap(x,b)
                    fun mix(k: Int) = (u[k]*(1-t)+v[k]*t+.5f).toInt()
                    out[y*320+x] = -0x1000000 or (mix(0) shl 16) or (mix(1) shl 8) or mix(2)
                }
            }
        }
        // The outer pixels go to black, so the picture has no hard edge on a wider or taller page.
        for (y in 0 until 240) for (x in 0 until 320) {
            val edge = minOf(minOf(x,319-x),minOf(y,239-y))
            if (edge>=10) continue
            val c = out[y*320+x]
            fun dim(shift: Int) = ((c ushr shift) and 255)*edge/10 shl shift
            out[y*320+x] = -0x1000000 or dim(16) or dim(8) or dim(0)
        }
        return out
    }

    // The game's own title picture, whole and in its own shape.
    fun fullTitle(c: Canvas, mark: Bitmap) {
        val picture = cache.getOrPut(mark) {
            val src = IntArray(320*240)
            mark.getPixels(src,0,320,0,0,320,240)
            Bitmap.createBitmap(poster(src),320,240,Bitmap.Config.ARGB_8888)
        }
        c.drawColor(0xff000000.toInt())
        val half = minOf(720f,c.clipBounds.width()/2f)
        c.drawBitmap(picture,null,RectF(620f-half,540f-half*.75f,620f+half,540f+half*.75f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun ready(values: Map<String,Int>, home: Int, away: Int): Boolean {
        val length = values["gameLength"] ?: return false
        return length>0 && values["hudHome"]==home && values["hudAway"]==away &&
            values.getValue("gameTicks") in 0..length
    }

    private fun label(c: Canvas, font: Bitmap, text:String, center:Float, y:Float, size:Float) {
        // The game builds the HUD lettering from a 16-column sheet of eight-pixel cells.
        val ink = Paint()
        var x = center - text.sumOf { if (it==':') 4 else 7 }*size/2
        for (ch in text) {
            val dot = ch==':'
            val slot = when (ch) {
                '0' -> 35
                in '1'..'9' -> 26+(ch-'1')
                ':' -> 39
                else -> ch-'A'
            }
            val u = (slot%16)*8
            val v = (slot/16)*8
            val rect = Rect(u,v,u+7,v+8)
            fun cell(left:Float,top:Float) {
                c.drawBitmap(font,rect,RectF(left,top,left+7*size,top+8*size),ink)
            }
            if (dot) {
                cell(x-1.5f*size,y-7*size)
                cell(x-1.5f*size,y-4*size)
            } else cell(x,y-4*size)
            x += (if (dot) 4 else 7)*size
        }
    }

    // In the Zone '99 keeps the two club marks stacked on the blue court.
    private fun courtScore(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, home:Int, away:Int) {
        val filter = Paint(Paint.FILTER_BITMAP_FLAG)
        val sheet = art.getValue("hud")
        val font = cache.getOrPut(sheet) {
            // The menu palette has an opaque black surround. Keep the white strokes.
            val pixels = IntArray(sheet.width*sheet.height)
            sheet.getPixels(pixels,0,sheet.width,0,0,sheet.width,sheet.height)
            for (i in pixels.indices) {
                val alpha = minOf(pixels[i] ushr 24,pixels[i] and 255)
                pixels[i] = (alpha shl 24) or 0xffffff
            }
            Bitmap.createBitmap(pixels,sheet.width,sheet.height,Bitmap.Config.ARGB_8888)
        }
        fun team(id: Int, score: Int, y: Float) {
            stamp(c,art.getValue("club$id"),370f,y,2.72f,filter)
            label(c,font,score.toString(),873f,y,22f)
        }
        team(away,values.getValue("awayScore"),254f)
        team(home,values.getValue("homeScore"),826f)
        val period = values.getValue("period")
        val seconds = values.getValue("gameTicks")/20
        val time = "${seconds/60}:${(seconds%60).toString().padStart(2,'0')}"
        filter.color = 0xda050d1b.toInt()
        c.drawRect(122f,465f,1118f,615f,filter)
        label(c,font,if (period<4) "Q${period+1}" else "OT${period-3}",357f,540f,13f)
        label(c,font,time,792f,540f,14f)
    }

    private fun scoreboard(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, home:Int, away:Int) {
        val ink = Paint()
        fun label(text:String, center:Float, y:Float, size:Float) =
            label(c,art.getValue("hud"),text,center,y,size)
        val quarter = values.getValue("period")
        val seconds = values.getValue("gameTicks")/20
        val time = "${seconds/60}:${(seconds%60).toString().padStart(2,'0')}"
        val filter = Paint(Paint.FILTER_BITMAP_FLAG)
        val gap = minOf(355f,c.clipBounds.width()*.245f)
        stamp(c,art.getValue("club$away"),620f-gap,318f,7.5f,filter)
        stamp(c,art.getValue("club$home"),620f+gap,318f,7.5f,filter)
        label(values.getValue("awayScore").toString(),620f-gap,650f,26f)
        label(values.getValue("homeScore").toString(),620f+gap,650f,26f)
        ink.color = 0xffc01414.toInt()
        c.drawRect(181f,812f,1059f,820f,ink)
        ink.color = 0xff000000.toInt()
        c.drawRect(181f,820f,1059f,1000f,ink)
        label(if (quarter<4) "Q${quarter+1}" else "OT${quarter-3}",355f,910f,15f)
        label(time,785f,910f,16f)
    }
}
