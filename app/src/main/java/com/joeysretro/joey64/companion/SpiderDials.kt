package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter

internal object SpiderDials {
    // Undo the I4 word swap once. The next glyph starts below line ten.
    fun prepare(art: MutableMap<String,Bitmap>) {
        for (ch in "0123456789KM/HGEAR") {
            val key=if(ch=='/') "slash" else ch.toString()
            val glyph=art.getValue(key)
            require(glyph.width==16 && glyph.height==16)
            val width=when(ch) {
                '1' -> 6
                '2','4','A','E' -> 8
                'M','/' -> 10
                else -> 9
            }
            val pixels=IntArray(width*10) { i ->
                val y=i/width
                val x=(i%width+2) xor ((y and 1)*8)
                if ((glyph.getPixel(x,y) ushr 24)>=90) -1 else 0
            }
            art[key]=Bitmap.createBitmap(pixels,width,10,Bitmap.Config.ARGB_8888)
        }
    }

    fun title(c:Canvas, mark:Bitmap) = tail(c,mark,emptyMap(),emptyMap())
    fun draw(c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>) =
        tail(c,null,art,values)

    private fun tail(c:Canvas, mark:Bitmap?, art:Map<String,Bitmap>, values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        fun box(x:Int,y:Int,w:Int,h:Int,r:Int,color:Long) {
            p.color=color.toInt()
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun dot(x:Int,y:Int,r:Int,color:Long) {
            p.color=color.toInt()
            c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)
        }
        val ink=0xff0c0d15
        c.drawColor(0xff22203b.toInt())
        for (i in 0..21) box(-500,i*26,2240,28,0,0xff232346L+i*0x030304)
        box(-500,566,2240,514,0,0xff151421)
        for(i in -8..8) for(j in 0..3) {
            if((i+j)%2==0) box(620+i*146,566+j*136,146,136,0,0xff3c3d50)
        }
        box(25,920,1190,112,56,ink)
        for(x in listOf(122,894)) {
            box(x,675,224,326,60,ink)
            for(i in 1..5) box(x+i*36,812,8,162,4,0xff262434)
        }
        box(160,82,920,336,161,ink)
        box(175,97,890,327,149,0xffb4c8dc)
        box(188,112,864,313,140,0xff354e7e)
        for(x in listOf(260,706)) {
            box(x,148,274,302,130,ink)
            box(x+18,166,238,286,114,0xff797e8b)
            box(x+40,189,194,255,96,0xff243254)
            box(x+65,222,144,214,44,0xff130f1c)
        }
        box(57,280,1126,668,166,ink)
        box(66,288,1108,583,154,0xffb04a11)
        box(66,288,1108,484,146,0xfff99816)
        box(100,298,1040,148,74,0xffffca49)
        box(192,339,856,48,24,0xffb45513)
        box(201,344,838,32,16,ink)
        for(i in 0..34) box(224+i*23,351,10,18,2,0xfffb342c)
        box(112,786,1016,124,62,ink)
        for(x in listOf(254,986)) {
            dot(x,855,65,0xff444550)
            dot(x,855,56,0xffbcc5d2)
            dot(x,855,43,0xff363644)
            dot(x,863,35,ink)
        }
        for(y in 0..3) box(413,824+20*y,414,9,4,0xff393846)
        if(mark!=null) {
            box(87,401,1066,377,94,ink)
            val h=445f*mark.height/mark.width
            c.drawCenteredImage(mark,null,620f,589-h,890f,2*h,Paint(Paint.FILTER_BITMAP_FLAG))
            return
        }
        for (x in listOf(179,1061)) {
            box(x-95,409,190,362,95,0xff642b1e)
            for(y in listOf(506,674)) {
                dot(x,y,80,ink)
                dot(x,y,71,0xff9f081a)
                dot(x,y,62,0xffff3025)
                dot(x,y,45,0xffda1221)
                dot(x,y,31,0xffff7931)
                dot(x-21,y-38,12,0xffffd790)
            }
        }
        box(289,409,662,362,43,ink)
        box(300,420,640,340,34,0xffc7ccda)
        box(310,430,620,320,26,0xff18202b)
        val gear=values["gear"]
        val shown=gear!=null && gear in 1..6
        if(shown) box(713,461,4,258,2,0xff6e7981)
        fun word(s:String,cx:Int,cy:Int,size:Int,color:Long) {
            p.color=Color.WHITE
            p.colorFilter=PorterDuffColorFilter(color.toInt(),PorterDuff.Mode.SRC_IN)
            val word=PageStrip(c,p)
            for((i,ch) in s.withIndex()) {
                val glyph=art.getValue(if(ch=='/') "slash" else ch.toString())
                val width=glyph.width*size.toFloat()
                word.tile(glyph,12f*i*size-width/2,cy-5f*size,width,10f*size)
            }
            word.draw(cx.toFloat())
            p.colorFilter=null
        }
        val x=if(shown)512 else 620
        word(values.getValue("speed").toString().padStart(3,'0'),x,540,11,0xffffe891)
        word("KM/H",x,674,4,0xffb5d7ee)
        if(shown) {
            word(gear.toString(),823,540,11,0xffffe891)
            word("GEAR",823,674,4,0xffb5d7ee)
        }
    }
}
