package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONArray

internal object PuzzlePair {
    /** The city and letters are cut from square texture sheets with independent palettes. */
    fun compose(raw: ByteArray, blits: JSONArray, colors: IntArray): IntArray {
        val out = IntArray(320*240)
        for (i in 0 until blits.length()) {
            val part = blits.getJSONArray(i)
            val sheet = part.getInt(0)
            val u = part.getInt(1)
            val v = part.getInt(2)
            val w = part.getInt(3)
            val h = part.getInt(4)
            val left = part.getInt(5)
            val top = part.getInt(6)
            require(sheet in 0 until colors.size/256 && w in 1..128 && h in 1..128)
            require(u in 0..128-w && v in 0..128-h && left in 0..320-w && top in 0..240-h)
            for (y in 0 until h) for (x in 0 until w) {
                val at = sheet*16384 + (v+y)*128 + u+x
                val color = colors[sheet*256+(raw[at xor 3].toInt() and 255)]
                if (color ushr 24 != 0) out[(top+y)*320+left+x] = color
            }
        }
        return out
    }

    fun title(c:Canvas, image:Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        if (left < -100) c.drawBitmap(image,Rect(0,0,1,240),RectF(left,0f,-100f,1080f),p)
        if (right > 1340) c.drawBitmap(image,Rect(319,0,320,240),RectF(1340f,0f,right,1080f),p)
        c.drawBitmap(image,null,RectF(-100f,0f,1340f,1080f),p)
    }

    fun clockDigit(pointer:Int) = (pointer-0x801f3200.toInt())/136

    fun draw(c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun stamp(key:String,u:Int,v:Int,w:Int,h:Int,x:Int,y:Int,width:Int,height:Int) {
            c.drawBitmap(art.getValue(key),Rect(u,v,u+w,v+h),
                RectF(x.toFloat(),y.toFloat(),(x+width).toFloat(),(y+height).toFloat()),p)
        }
        for (j in 0..3) for (i in -4..7) stamp("slate",96,1,27,28,i*300,j*300,301,301)
        for (x in listOf(18,810)) stamp("sand",0,0,112,120,x,40,412,844)
        stamp("girl",0,0,120,128,18,184,412,440)
        stamp("girl",0,128,112,56,18,624,385,193)
        stamp("tail",0,0,32,64,962,538,110,220)
        stamp("body",72,32,56,32,920,452,192,110)
        stamp("head",0,0,96,64,851,261,330,220)
        stamp("slate",16,101,64,19,470,54,300,89)
        for (row in 0..1) {
            val balls=PageStrip(c,p)
            for (column in 0..1) {
                val color = (values.getValue("next${column*2+row}")-16)/4
                balls.tile(art.getValue("ball$color"),column*175f,176f+row*142f,138f,138f)
            }
            balls.draw(620f)
        }
        fun PageStrip.digit(key:String,n:Int,x:Int,y:Int,width:Int) {
            tile(art.getValue(key),x.toFloat(),y.toFloat(),width.toFloat(),width*2f,Rect(0,n*17,8,n*17+16))
        }
        val clock=PageStrip(c,p)
        for (i in 0..4) {
            val value = if (i==2) 10 else clockDigit(values.getValue("clock"+if (i<2) i else i-1))
            clock.digit("green",value,i*67,610,64)
        }
        clock.draw(620f)
        for (side in 0..1) {
            val digits=PageStrip(c,p)
            var score = values.getValue(if (side==0) "scoreA" else "scoreB")
            for (i in 7 downTo 0) {
                digits.digit(if (side==0) "blue" else "green",score%10,i*52,923,51)
                score /= 10
            }
            digits.draw(224f+side*792)
        }
    }
}
