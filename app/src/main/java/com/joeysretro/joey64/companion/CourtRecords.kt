package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import org.json.JSONArray
import java.nio.ByteBuffer

internal object CourtRecords {
    private val ids = listOf(0,13,14)

    // Check both the selected slot and the start of its message. The buffer
    // holds unrelated code during the transition into the first case.
    fun active(row:Map<String,Int>):Boolean {
        val word=when(row["recordId"]) {
            0 -> 0x05464174
            13 -> 0x05464d61
            14 -> 0x05465461
            else -> return false
        }
        return row["courtBuffer"]==word && row["recordTable"]==0x801ffbc0.toInt()
    }

    // The font is uncompressed I4. The message bank contains colour changes
    // (05 + parameter), hard line breaks (01) and a final newline (0a).
    fun lines(rom:ByteBuffer,bank:ByteBuffer,layout:JSONArray,images:MutableMap<String,Bitmap>) {
        val font=layout.getString(0).toInt(16)
        for (i in ids.indices) {
            var pos=layout.getString(i+1).toInt(16)
            for (line in 0..2) {
                val pixels=IntArray(512*16)
                var x=0
                val start=pos
                while (true) {
                    require(pos-start<64)
                    val code=bank.get(pos++).toInt() and 255
                    if (code==if (line==2) 10 else 1) break
                    if (code==5) { pos++; continue }
                    if (code==32) { x+=6; continue }
                    require(code in 33..126 && x<=496)
                    val address=font+(code-32)*128
                    fun alpha(col:Int,y:Int):Int {
                        val byte=rom.get(address+y*8+col/2).toInt()
                        return ((byte ushr (if (col%2==0) 4 else 0)) and 15)*17
                    }
                    fun occupied(col:Int)=(0..15).any { alpha(col,it)>0 }
                    val left=(0..15).first(::occupied)
                    val right=(0..15).last(::occupied)
                    val rgb=if (line==0) 0xffdc69 else 0xecf6ff
                    for (col in left..right) {
                        for (y in 0..15) pixels[512*y+x]=(alpha(col,y) shl 24) or rgb
                        x++
                    }
                    x++
                }
                require(x in 2..513)
                images["line$i/$line"]=Bitmap.createBitmap(pixels,0,512,x-1,16,Bitmap.Config.ARGB_8888)
            }
        }
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val paint=Paint(Paint.FILTER_BITMAP_FLAG)
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),paint)
        }
        for (i in -4..3) {
            val x=620f+i*310f
            tile("wall",x,0f,310f,710f)
            tile("wood",x,710f,310f,310f)
            tile("rail",x,664f,310f,60f)
            tile("trim",x,0f,310f,42f)
            tile("trim",x,1018f,310f,62f)
        }
        for (x in listOf(0f,1055f)) {
            tile("column",x,44f,185f,312f)
            tile("base",x,356f,185f,220f)
        }
        c.drawCenteredImage(mark,null,620f,144f,1016f,745f,paint)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,selected:Int) {
        c.drawColor(0xff132540.toInt())
        val paint=Paint(Paint.FILTER_BITMAP_FLAG)
        fun panel(l:Float,t:Float,r:Float,b:Float,color:Int) {
            paint.color=color
            c.drawRoundRect(l,t,r,b,18f,18f,paint)
        }
        for ((i,id) in ids.withIndex()) {
            val y=24f+344*i
            panel(24f,y,1216f,y+328,if (id==selected) 0xffffdc69.toInt() else 0xff8ebacf.toInt())
            panel(29f,y+5,1211f,y+323,0xff294964.toInt())
            panel(43f,y+18,331f,y+306,0xff1b293a.toInt())
            c.drawCenteredImage(art.getValue("record$i"),null,187f,y+22,280f,280f,paint)
            for (line in 0..2) {
                val text=art.getValue("line$i/$line")
                val height=if (line==0) 68f else 49f
                val width=minOf(828f,text.width*height/16)
                val top=y+when (line) { 0 -> 32; 1 -> 136; else -> 201 }
                c.drawBitmap(text,null,RectF(360f,top,360+width,top+height),paint)
            }
        }
    }
}
