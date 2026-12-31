package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import org.json.JSONObject

/** Two corner pads and a ringside clock. All five glyphs follow the HUD texture commands. */
internal object TourRing {
    private fun ring(c:Canvas,art:Map<String,Bitmap>?,mark:Bitmap?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun band(x:Int,y:Int,r:Int,b:Int,round:Int,top:Long,bottom:Long) {
            p.shader = LinearGradient(0f,y.toFloat(),0f,b.toFloat(),top.toInt(),bottom.toInt(),Shader.TileMode.CLAMP)
            c.drawRoundRect(x.toFloat(),y.toFloat(),r.toFloat(),b.toFloat(),round.toFloat(),round.toFloat(),p)
        }
        c.drawColor(0xff142341.toInt())
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        fun sign(y:Int) {
            band(32,y-14,1208,y+406,22,0xff96b8da,0xff263858)
            band(40,y-6,1200,y+398,16,0xff080808,0xff080808)
        }
        if (mark?.height == 240) {
            // The Japanese cartridge supplies a single lit arena with both title lines.
            band(-400,0,1640,1080,0,0xff100e0c,0xff49321b)
            for (y in listOf(345,531,717)) {
                band(-400,y,1640,y+20,0,0xffc4a577,0xff261a10)
            }
            band(42,104,1198,976,12,0xffecc58a,0xff735330)
            c.drawBitmap(mark,null,RectF(52f,114f,1188f,966f),smooth)
            return
        }
        if (mark!=null) {
            band(-400,0,1640,836,0,0xff324b77,0xff090b1f)
            band(-400,0,1640,279,0,0xff223d68,0xffa2cbeb)
            band(-400,278,1640,552,0,0xffa2cbeb,0xff152442)
            for (i in -4..15) {
                val x = 70+i*100
                band(x-39,15,x+39,54,11,0xff152442,0xff486589)
                band(x-31,21,x+31,46,8,0xff94c4ee,0xfffaffff)
            }
            c.drawBitmap(lettering(mark),Rect(0,0,320,112),RectF(60f,77f,1180f,469f),smooth)
            band(-400,747,1640,837,0,0xff637688,0xffd6deed)
            band(-400,836,1640,1080,0,0xff263859,0xff0c1228)
            band(218,848,1022,1066,12,0xff111522,0xff3e5786)
            band(230,857,1010,1058,0,0xff5a8cd6,0xff5a8cd6)
            c.drawBitmap(mark,Rect(0,112,128,144),RectF(260f,867f,980f,1047f),smooth)
        } else {
            for (row in 0..1) for (i in -1..4) {
                val x = i*400f-180
                val y = 114f + row*652
                c.drawBitmap(requireNotNull(art).getValue("fans"+(i+1+row)%3),null,RectF(x,y,x+400,y+200),smooth)
            }
            sign(344)
        }
        for (end in 0..(if (mark==null) 1 else 0)) {
            c.save()
            if (mark!=null) c.translate(0f,479f)
            if (end==1) {
                c.translate(1240f,1080f)
                c.rotate(180f)
            }

            for (y in listOf(72,139,206)) {
                band(-400,y,1640,y+21,0,0xff06070b,0xff282a34)
                band(-400,y+2,1640,y+15,0,0xff838893,0xff101320)
            }
            for (x in listOf(62,1050)) {
                val red = (x==62)==(end==0)
                band(x,43,x+128,252,22,0xff090b14,0xff050610)
                band(x+6,49,x+122,246,18,if (red) 0xffff493b else 0xff387af6,
                    if (red) 0xff76060b else 0xff051870)
                for (y in listOf(66,133,200)) {
                    band(x+18,y,x+110,y+29,10,0xff161522,0xff373743)
                    band(x+24,y+4,x+104,y+21,6,0xffc9cbce,0xff434553)
                }
            }
            c.restore()
        }
    }

    private val cutouts = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun lettering(mark:Bitmap):Bitmap = synchronized(cutouts) {
        cutouts.getOrPut(mark) {
            val pixels = IntArray(320*112)
            mark.getPixels(pixels,0,320,0,0,320,112)
            for (i in pixels.indices) {
                // Keep the black inside the nWo stamp and the grey VS lettering.
                val x = i%320
                val y = i/320
                if (x in 203..302 && y in (20-(x-203)/30)..(85-(x-203)/32)) continue
                val color = pixels[i]
                if ((color shr 16 and 255)<32 && (color shr 8 and 255)<32 &&
                    (color and 255)<32) pixels[i] = 0
            }
            Bitmap.createBitmap(pixels,320,112,Bitmap.Config.ARGB_8888)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        ring(c,null,mark)
    }

    // The list follows the digits from zero upwards. Some cartridges change
    // stride halfway through the bank and cross a 64 KiB boundary.
    fun digit(allowed:JSONObject,key:String,address:Int):Int {
        if (key == "colon") return 10
        val pointers = allowed.getJSONArray(key)
        return (0 until pointers.length()).first { pointers.getInt(it) == address }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>,allowed:JSONObject) {
        ring(c,art,null)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val digits = listOf("tenMinutes","minute","colon","tenSeconds","second")
        val row = PageStrip(c,p)
        for ((i,key) in digits.withIndex()) {
            val digit = digit(allowed,key,values.getValue(key))
            val image = art.getValue(digit.toString())
            val x = 620f + (i-2)*205f
            val w = 7f*image.width
            val h = 10f*image.height
            row.tile(image,x-w,540f-h,2*w,2*h)
        }
        row.draw(620f)
    }
}
