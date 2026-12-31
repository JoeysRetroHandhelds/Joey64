package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Automobili Lamborghini. Fixed course orientation with all six cars. */
internal object BullCircuit {
    private val padded = WeakHashMap<Bitmap, Bitmap>()

    // Clear sampling border around the cartridge's tightly packed glyphs.
    private fun pad(src: Bitmap) = padded.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }

    private fun stamp(c: Canvas, p: Paint, src: Bitmap, x: Float, y: Float, scale: Float) {
        val b = pad(src)
        val w = b.width*scale/2
        val h = b.height*scale/2
        c.drawBitmap(b,null,RectF(x-w,y-h,x+w,y+h),p)
    }

    private val flags = WeakHashMap<Bitmap, Bitmap>()

    // Continue the cartridge's 32-pixel checks beyond the sides of the flag.
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val source = art.getValue("flag")
        val flag = flags.getOrPut(source) {
            val cloth = IntArray(192*128)
            source.getPixels(cloth,0,192,0,0,192,128)
            val pixels = IntArray(384*144)
            for (x in 0 until 384) {
                val phase = (x-192)*0.066
                val offset = (6*kotlin.math.sin(phase)).toInt()
                val light = 0.84+0.15*kotlin.math.cos(phase)
                val u = when {
                    x < 96 -> if (x%64 < 32) 38 else 8
                    x >= 288 -> if (x%64 < 32) 180 else 152
                    else -> x-96
                }
                for (y in 0 until 144) {
                    val v = (y-8-offset).coerceIn(0,127)
                    val color = cloth[v*192+u]
                    var rgb = 0xff000000.toInt()
                    for (bit in 0..16 step 8)
                        rgb = rgb or ((((color ushr bit) and 255)*light).toInt() shl bit)
                    pixels[y*384+x] = rgb
                }
            }
            Bitmap.createBitmap(pixels,384,144,Bitmap.Config.ARGB_8888)
        }
        c.drawColor(0xff070c30.toInt())
        stamp(c,p,flag,620f,668f,5.98f)
        p.color = 0xff070c30.toInt()
        c.drawRect(-500f,0f,1740f,247f,p)
        p.color = 0xffedac24.toInt()
        c.drawRect(-500f,247f,1740f,255f,p)
        // Super Speed Race 64 has a second line of lettering in its 96-row mark.
        stamp(c,p,mark,620f,124f,4.92f * 48f / mark.height)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun paint(rgb: Int): Paint {
            p.color = 0xff000000.toInt() or rgb
            return p
        }
        fun box(x: Float,y: Float,w: Float,h: Float,color: Int) =
            c.drawRect(x-w/2,y-h/2,x+w/2,y+h/2,paint(color))
        fun word(text: String,x: Float,y: Float,s: Float) {
            val strip = PageStrip(c,p)
            var left = 0f
            for (ch in text) {
                val b = pad(art.getValue(ch.toString()))
                strip.tile(b,left,y-b.height*s/2,b.width*s,b.height*s)
                left += (b.width-1)*s
            }
            strip.draw(x)
        }

        c.drawColor(0xff171925.toInt())
        // Recessed engine vents either side of the route.
        for (side in listOf(-1,1)) {
            val x = 620f+side*790
            box(x,540f,560f,1080f,0x981d17)
            box(x-side*267,540f,12f,1080f,0xff753c)
            for (i in 0..10) {
                val y = 57f+i*97
                box(x,y,495f,65f,0x400d17)
                box(x,y+6,495f,48f,0x1b1520)
                box(x,y-23,495f,8f,0xce4120)
            }
        }
        val course = values.getValue("course")
        val scale = when (course) {
            0 -> 13.5f
            1,4,5 -> 11f
            2 -> 13f
            else -> 8.7f
        }
        val y0 = if (course==2) 325f else 356f
        stamp(c,p,art.getValue("track"+course),620f,y0,scale)
        val colors = intArrayOf(0x23d8df,0xffffff,0xffc339,0x5788ff,0x57dc72,0xff3944)
        // Keep the player anchored. At the start, separate the other dots
        // just enough to read the pack, with a leader to each actual point.
        val xs = FloatArray(6)
        val ys = FloatArray(6)
        for (j in 5 downTo 0) {
            val x = 620f+Float.fromBits(values.getValue("x"+j))*scale/1638.4f
            val y = y0-Float.fromBits(values.getValue("z"+j))*scale/1638.4f
            xs[j] = x
            ys[j] = y
            if (j == 5) continue
            fun free(u: Float,v: Float): Boolean {
                if (u !in 132f..1108f || v !in 26f..690f) return false
                for (other in j+1..5) {
                    val dx = xs[other]-u
                    val dy = ys[other]-v
                    if (dx*dx+dy*dy < (if (other==5) 1849 else 1089)) return false
                }
                return true
            }
            if (!free(x,y)) {
                search@ for (radius in 12..108 step 8) for (k in 0..15) {
                    val angle = (j*3+k)*Math.PI/8
                    val u = x+radius*kotlin.math.cos(angle).toFloat()
                    val v = y+radius*kotlin.math.sin(angle).toFloat()
                    if (free(u,v)) {
                        xs[j] = u
                        ys[j] = v
                        p.style = Paint.Style.STROKE
                        p.strokeWidth = 4f
                        c.drawLine(x,y,u,v,paint(colors[j]))
                        p.style = Paint.Style.FILL
                        break@search
                    }
                }
            }
        }
        for (j in 0..5) {
            val x = xs[j]
            val y = ys[j]
            val radius = if (j==5) 16f else 10f
            if (j==5) c.drawCircle(x,y,23f,paint(0xffffff))
            c.drawCircle(x,y,radius+3,paint(0x080917))
            c.drawCircle(x,y,radius,paint(colors[j]))
        }
        box(620f,886f,1140f,340f,0x080b15)
        box(620f,886f,1122f,322f,0xd99128)
        box(620f,886f,1110f,310f,0x252e42)
        for (x in listOf(257f,620f,983f)) {
            box(x,886f,350f,282f,0x0c111e)
            box(x,864f,292f,4f,0x38415a)
        }
        word("LAP",257f,804f,5.4f)
        word(values.getValue("lap").toString()+"/"+values.getValue("laps"),257f,946f,7.1f)
        word("RANK",983f,804f,5.1f)
        word(values.getValue("rank").toString()+"/6",983f,946f,7.1f)
        if (values.getValue("arcade")==1) {
            word("TIME",620f,804f,5.4f)
            word(values.getValue("time").toString(),620f,946f,7.1f)
        } else {
            stamp(c,p,art.getValue("flag"),620f,886f,1.65f)
        }
    }
}
