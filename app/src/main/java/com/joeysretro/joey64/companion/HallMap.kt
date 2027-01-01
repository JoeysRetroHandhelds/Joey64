package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object HallMap {

    // The arch and lettering have separate palettes. Index 255 is clear on the lettering.
    fun compose(mark: Bitmap): Bitmap {
        require(mark.width==328 && mark.height==296)
        val bytes=IntArray(328*296)
        mark.getPixels(bytes,0,328,0,0,328,296)
        fun at(x:Int,y:Int)=bytes[y*328+x] and 255
        fun rgb(index:Int,row:Int):Int {
            val x=index%128*2
            val y=row+index/128
            val word=(at(x,y) shl 8) or at(x+1,y)
            fun expand(n:Int)=((word shr n) and 31)*255/31
            return 0xff000000.toInt() or (expand(11) shl 16) or (expand(6) shl 8) or expand(1)
        }
        val scene=picture({ x,y -> rgb(at(x,y),292) }, { x,y -> at(x,y+240) }, { rgb(it,294) })
        return Bitmap.createBitmap(scene,320,240,Bitmap.Config.ARGB_8888)
    }

    inline fun picture(arch: (Int,Int)->Int, letters: (Int,Int)->Int, color: (Int)->Int) =
        IntArray(320*240) { i ->
            val x = i%320
            val y = i/320
            val ink = if (y in 6..57 && x in 88..231) letters(x-88,y-6) else 255
            if (ink==255) arch(x,y) else color(ink)
        }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p=Paint(1)
        p.isFilterBitmap=true
        c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),p)
        for(i in 0..1) {
            c.save()
            c.translate(if(i==0) -200f else 2680f,0f)
            c.scale(-1f,1f)
            c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),p)
            c.restore()
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val p=Paint(1)
        p.isFilterBitmap=true
        p.color=0xffd6ab76.toInt()
        c.drawRect(c.clipBounds.left.toFloat(),0f,c.clipBounds.right.toFloat(),1080f,p)
        p.alpha=37
        for(i in -5..4) for(j in 0..4) {
            val x=620f+i*216
            val y=j*216f
            c.drawBitmap(art.getValue("stone"),null,RectF(x,y,x+216,y+216),p)
        }
        p.alpha=255
        for(y in listOf(0f,1016f)) {
            for(i in -16..15) {
                val x=620f+i*64
                c.drawBitmap(art.getValue("seal"),null,RectF(x,y,x+64,y+64),p)
            }
        }
    }
}
