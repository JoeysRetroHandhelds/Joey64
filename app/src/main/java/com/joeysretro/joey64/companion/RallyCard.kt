package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object RallyCard {
    fun ink(im:Bitmap):Bitmap {
        val pixels=IntArray(im.width*im.height)
        im.getPixels(pixels,0,im.width,0,0,im.width,im.height)
        for (i in pixels.indices) {
            val alpha=pixels[i] ushr 24
            pixels[i]=if(alpha<102) 0 else (alpha shl 24) or 0xffffff
        }
        return Bitmap.createBitmap(pixels,im.width,im.height,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas, mark:Bitmap) = card(c,mark,emptyMap(),emptyMap())

    fun draw(c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>) =
        card(c,null,art,values)

    private fun card(c:Canvas, mark:Bitmap?, art:Map<String,Bitmap>, values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val pixel=Paint()
        fun rect(x:Int,y:Int,w:Int,h:Int,r:Int,color:Long) {
            p.color=color.toInt()
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        val dark=0xff101824
        val paper=0xffede4c8
        val red=0xffc52925
        c.drawColor(0xff202835.toInt())
        for (i in -12..12) {
            val x=620+i*92
            rect(x,0,46,1080,0,0xff293342)
            for (y in 0..1080 step 92) rect(x-23,y,92,46,0,0x2410151e)
        }
        rect(34,52,1172,1018,54,0xff10151b)
        rect(34,34,1172,1018,54,0xff934220)
        rect(44,42,1152,994,46,0xffd27230)
        rect(64,72,1112,944,20,0xffa55526)
        rect(75,91,1090,914,8,0xffb8a783)
        rect(75,83,1090,912,8,paper)
        rect(95,103,1050,872,6,dark)
        fun checks(y:Int) {
            for (i in 0..41) for(j in 0..1) {
                if((i+j)%2==0) rect(95+i*25,y+j*25,25,25,0,paper)
            }
        }
        checks(925)
        rect(387,27,466,119,22,0xff080e17)
        rect(391,18,458,118,21,0xff576576)
        rect(401,20,438,90,16,0xffa4b1b9)
        rect(421,31,398,13,6,0xffeff2ec)
        rect(450,63,340,27,13,0xff404552)
        if(mark!=null) {
            checks(162)
            rect(95,223,1050,12,0,red)
            rect(95,902,1050,12,0,red)
            val h=490f*mark.height/mark.width
            c.drawBitmap(mark,null,RectF(130f,568-h,1110f,568+h),Paint(Paint.FILTER_BITMAP_FLAG))
            return
        }

        val strip=PageStrip(c,pixel)
        fun write(text:String,x:Int,y:Int,size:Int,space:Int,positive:Boolean=false) {
            val chars=text.map { art.getValue(if(it=='"') "sec" else it.toString()) }
            val cells=text.mapIndexed { i,ch -> if(ch.isDigit()) 7 else chars[i].width }
            var left=0f
            if (positive) {
                val sign=art.getValue("+")
                strip.tile(sign,0f,y-sign.height*size/2f,sign.width*size.toFloat(),sign.height*size.toFloat())
                left=sign.width*size+62f
            }
            for ((i,b) in chars.withIndex()) {
                val start=left+(cells[i]-b.width)*size/2f
                val h=b.height*size/2f
                strip.tile(b,start,y-h,b.width*size.toFloat(),2*h)
                left+=cells[i]*size+space
            }
            strip.draw(x.toFloat())
        }
        rect(118,171,1004,118,10,0xff20364a)
        rect(617,183,6,94,2,paper)
        write("TIME",368,230,9,24)
        write(values.getValue("time").toString(),872,230,9,24)

        // The race stores the driver's initials in the high three bytes.
        // Keep each driver's gap and initials together as the order changes.
        for (i in 0..3) {
            val rank=values.getValue("rank$i")
            val y=387+(rank-1)*151
            val name=values.getValue("name$i")
            val initials=String(CharArray(3) { (name ushr (24-it*8) and 255).toChar() })
            val gap=values.getValue("gap$i")
            val time="%02d'%02d\"%02d".format(java.util.Locale.ROOT,gap/6000,gap/100%60,gap%100)
            rect(118,y-67,1004,134,9,if(i==3) red else 0xff293747)
            rect(130,y-55,108,110,9,dark)
            rect(530,y-48,4,96,2,if(i==3) paper else 0xff718294)
            write(rank.toString(),184,y,9,0)
            if (initials.all { it in 'A'..'Z' && it.toString() in art }) {
                val width = initials.sumOf { art.getValue(it.toString()).width }
                write(initials,384,y,8,if (width > 28) 12 else 22)
            }
            write(time,828,y,6,15,positive=true)
        }
    }
}
