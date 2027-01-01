package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.json.JSONArray
import org.json.JSONObject

internal object SpyTV {
    // The last remote in each level has a bit in a shared word.
    fun collection(raw: Map<String,Int>): Map<String,Int> {
        val scene = raw.getValue("scene")
        require(scene in 0..26 && raw.getValue("demo")==0 && raw.getValue("previous")!=27)
        val total = raw.getValue("remoteLimit")+1
        val extra = (raw.getValue("special") ushr scene) and 1
        val remotes = Integer.bitCount(raw.getValue("remote0"))+extra
        require(total in 1..4 && remotes<=total)
        return raw + mapOf("remoteMax" to total, "remotes" to remotes,
            "paws" to Integer.bitCount(raw.getValue("paw0")), "coins" to Integer.bitCount(raw.getValue("coin0")))
    }

    fun prepare(spec: JSONObject, rom: ByteArray) {
        val offsets = spec.getJSONArray("channelOffsets")
        val labels = JSONArray()
        require(offsets.length()==27)
        for (i in 0 until offsets.length()) {
            val start = offsets.getInt(i)
            require(start in rom.indices)
            val end = (start until minOf(rom.size,start+64)).first { rom[it].toInt()==0 }
            val label = String(rom,start,end-start,Charsets.US_ASCII)
            require(label.isNotBlank() && label.all { it in 'a'..'z' || it in " CFKHJ3!?'-," })
            labels.put(label)
        }
        spec.getJSONArray("page").getJSONArray(1).put(0,"channelName").put(4,labels)
    }

    fun heading(c: Canvas, art: Map<String,Bitmap>, label: String) {
        // The localized font uses capital codes for accented letters.
        fun glyph(ch: Char) = when (ch) {
            'F' -> "A"
            'C','H','J' -> "E"
            'K' -> "I"
            '3' -> "three"
            else -> ch.uppercaseChar().toString()
        }
        fun advance(ch: Char) = if (ch==' ') 5 else art.getValue(glyph(ch)).width
        fun width(s: String) = s.sumOf(::advance)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun line(s: String, y: Float, height: Float) {
            val scale = minOf(height/14f,780f/width(s))
            val strip = PageStrip(c,paint)
            var x = 0f
            for (ch in s) {
                val w = advance(ch)*scale
                if (ch!=' ') {
                    val image = art.getValue(glyph(ch))
                    strip.tile(image,x,y-7*scale,w,image.height*scale)
                    val mark = when (ch) {
                        'F','J' -> "grave"
                        'C' -> "acute"
                        'K' -> "dots"
                        'H' -> "hat"
                        else -> null
                    }
                    if (mark!=null) {
                        val accent = art.getValue(mark)
                        strip.tile(accent,x+(w-accent.width*scale)/2,y-(5+accent.height)*scale,
                            accent.width*scale,accent.height*scale)
                    }
                }
                x += w
            }
            strip.draw(531f)
        }
        val split = label.indices.filter { label[it]==' ' && label.substring(it+1)!in listOf("!","?") }
            .minByOrNull { maxOf(width(label.take(it)),width(label.drop(it+1))) }
        if (width(label)*66<=780*14 || split==null) line(label,272f,66f)
        else {
            line(label.take(split),249f,52f)
            line(label.drop(split+1),305f,52f)
        }
    }

    fun title(c: Canvas, mark: Bitmap) = panel(c,emptyMap(),emptyMap(),mark)

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) = panel(c,art,values,null)

    private fun panel(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, mark: Bitmap?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val black = 0xff08101d.toInt()
        val steel = 0xff455d7a.toInt()
        val rim = 0xff85a0b3.toInt()
        val green = 0xffa2fb40.toInt()
        fun box(x: Int, y: Int, w: Int, h: Int, r: Int, color: Int) {
            p.color = color
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun dot(x: Int, y: Int, r: Int, color: Int) {
            p.color = color
            c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)
        }
        val bounds = c.clipBounds
        box(bounds.left,0,bounds.right-bounds.left,1080,0,0xff151331.toInt())
        for (i in -10..10) {
            box(620+i*120,0,8,1080,0,0xff241e41.toInt())
            box(bounds.left,60+i*120,bounds.right-bounds.left,8,0,0xff241e41.toInt())
        }
        for (side in intArrayOf(-1,1)) {
            val x = 620+side*244
            p.color = rim
            p.strokeWidth = 10f
            c.drawLine(620f,159f,x.toFloat(),34f,p)
            dot(x,34,19,steel)
            dot(x,34,12,green)
            box(564+side*390,970,112,84,20,black)
        }
        dot(620,173,82,black)
        dot(620,173,70,steel)
        box(27,138,1186,868,90,black)
        box(39,150,1162,844,78,rim)
        box(40,166,1160,828,76,steel)
        box(65,185,932,777,74,black)
        box(83,203,896,741,62,0xff0e2638.toInt())
        for (i in 0..64) box(117,220+i*11,828,3,0,0xff102c3e.toInt())
        if (mark==null) box(137,330,788,5,2,0xff459296.toInt())
        for (i in 0..1) {
            val y = 308+i*204
            dot(1098,y,80,black)
            dot(1098,y,68,rim)
            dot(1098,y,58,steel)
            p.color = black
            p.strokeWidth = 20f
            val dx = if (i==0) 22f else -22f
            c.drawLine(1098f-dx,y+38f,1098f+dx,y-38f,p)
            dot(1098+dx.toInt(),y-38,7,green)
        }
        for (i in 0..8) box(1036,664+26*i,124,13,6,black)
        dot(1098,938,13,green)
        if (mark!=null) {
            val light = Paint(Paint.FILTER_BITMAP_FLAG)
            val h = (407f*mark.height/mark.width).toInt()
            val left = PageInk.start(mark,531f,814f)
            c.drawBitmap(mark,null,android.graphics.RectF(left,574f-h,left+814f,574f+h),light)
            // Fade the halo into the glass at the two hard texture edges.
            for (i in 0 until 16) {
                light.color = ((255-i*255/16) shl 24) or 0x0e2638
                for (y in intArrayOf(574-h+i,573+h-i)) {
                    c.drawRect(left,y.toFloat(),left+814f,y+1f,light)
                }
            }
            return
        }
        // Individual indicator lamps mirror the collection totals on the pause screen.
        fun lamps(y: Int, total: Int, key: String) {
            for (i in 0 until total) {
                val x = 531+(2*i-total+1)*34
                box(x-26,y,52,20,7,black)
                box(x-21,y+4,42,12,4,if (i<values.getValue(key)) green else steel)
            }
        }
        lamps(482,values.getValue("remoteMax"),"remotes")
        lamps(680,10,"paws")
        lamps(878,3,"coins")
    }
}
