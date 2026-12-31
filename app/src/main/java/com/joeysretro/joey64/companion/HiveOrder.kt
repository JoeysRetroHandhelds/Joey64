package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Path
import org.json.JSONArray

internal object HiveOrder {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, widgets: JSONArray) =
        hive(c,art,values,null,widgets)

    fun title(c: Canvas, mark: Bitmap) =
        hive(c,emptyMap(),emptyMap(),mark,null)

    private val edges = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun pad(src: Bitmap) = synchronized(edges) {
        edges.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            if (src.width==280) for(i in pixels.indices) {
                if ((pixels[i] and 0xffffff)==0) pixels[i]=0
            }
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
    }

    private fun hive(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, mark: Bitmap?, widgets: JSONArray?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val pixel = Paint()
        fun box(x: Int, y: Int, w: Int, h: Int, r: Int, color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun pic(b: Bitmap, x: Int, y: Int, scale: Float) {
            val im = pad(b)
            val w = im.width*scale/2
            val h = im.height*scale/2
            p.color = -1
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),if (b.height<=24) pixel else p)
        }
        fun hex(x: Int,y: Int,w: Int,h: Int,cut: Int,tint: Long) {
            val path=Path()
            path.moveTo((x-w).toFloat(),y.toFloat())
            path.lineTo((x-w+cut).toFloat(),(y-h).toFloat())
            path.lineTo((x+w-cut).toFloat(),(y-h).toFloat())
            path.lineTo((x+w).toFloat(),y.toFloat())
            path.lineTo((x+w-cut).toFloat(),(y+h).toFloat())
            path.lineTo((x-w+cut).toFloat(),(y+h).toFloat())
            path.close()
            p.color=tint.toInt()
            c.drawPath(path,p)
        }
        val gold=0xffffbc26
        val ink=0xff0a0c1a
        c.drawColor(0xff201833.toInt())
        for(i in -8..8) for(j in -5..5) {
            val x=620+126*i
            val y=540+146*j+73*(i%2)
            val edge=kotlin.math.abs(x-620)+kotlin.math.abs(y-540)
            val tone=when {
                edge<440 -> 0xff3e2951
                edge<770 -> 0xff654060
                else -> 0xffaa6641
            }
            hex(x,y,80,69,40,tone)
            hex(x,y+4,72,62,36,ink)
        }
        if(mark!=null) {
            c.drawColor(0x99070413.toInt())
            pic(mark,620,540,4.1f)
            return
        }
        fun panel(y: Int,w: Int,h: Int,cut: Int) {
            hex(620,y,w,h,cut,ink)
            hex(620,y,w-7,h-7,cut-3,gold)
            hex(620,y,w-17,h-17,cut-8,0xff3a2a48)
            hex(620,y,w-28,h-28,cut-12,ink)
        }
        fun line(text: String,y: Int,scale: Int) {
            fun width(ch: Char)=when(ch) {
                ' ' -> 7
                '1' -> 8
                'I' -> 6
                '.' -> 5
                'A','O' -> 16
                'C','G','R' -> 15
                else -> 14
            }
            val gap=if(scale>6) 1 else 2
            val row = PageStrip(c,pixel)
            var x=0
            for(ch in text) {
                if(ch!=' ') {
                    val b=art.getValue(ch.toString())
                    val inset=when(ch) {
                        '1' -> 4
                        'B','N','.' -> 1
                        else -> if(ch.isDigit()) 1 else 0
                    }
                    val image=pad(b)
                    val cy=if(ch=='.') y+5*scale else y
                    row.tile(image,x-(1+inset)*scale.toFloat(),cy-image.height*scale*.5f,
                        image.width*scale.toFloat(),image.height*scale.toFloat())
                }
                x+=(width(ch)+gap)*scale
            }
            row.draw(620f)
        }
        val rows=requireNotNull(widgets)
        panel(251,608,205,107)
        val mission = values.getValue("mission")
        // The first objective belongs to the active cartridge's language table.
        val firstAddress = rows.getJSONArray(0).optLong(4, 0x8024cc40L).toInt()
        val first = mission == 1 && values["objective"] == firstAddress
        line(rows.getJSONArray(if (first) 1 else 4).getString(4),177,5)
        box(203,258,834,4,2,0xff694f38)
        // Slot 16 is a special stage between the entries numbered 15 and 16.
        if (first) line(rows.getJSONArray(2).getString(4),337,3)
        else line((if (mission > 16) mission - 1 else mission).toString(),342,7)
        panel(757,545,257,146)
        line(rows.getJSONArray(3).getString(4).removeSuffix(":"),642,7)
        line(values.getValue("bonus").toString(),847,13)
    }
}
