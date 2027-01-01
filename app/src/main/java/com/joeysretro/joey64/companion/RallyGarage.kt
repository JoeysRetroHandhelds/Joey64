package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object RallyGarage {
    fun compose(mark:Bitmap):Bitmap {
        val shortName = mark.width == 432
        val data=IntArray(mark.width*mark.height)
        mark.getPixels(data,0,mark.width,0,0,mark.width,mark.height)
        fun byte(x:Int,y:Int)=data[mark.width*y+x] and 255
        fun color(index:Int,pal:Int):Int {
            val x=index%128*2
            val y=pal+index/128
            val n=(byte(x,y) shl 8) or byte(x+1,y)
            fun channel(shift:Int)=((n shr shift) and 31)*255/31
            return (if (n and 1==1 || pal==240) 0xff000000.toInt() else 0) or
                (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        // TG Rally 2 has nine strips across the flag instead of six.
        val starts = if (shortName) intArrayOf(0,43,88,132,176,221,265,309,354,400)
            else intArrayOf(0,52,105,159,212,265,320)
        val width = starts.last()
        val strip = if (shortName) 48 else 56
        val rows = if (shortName) 30 else 24
        val stride = if (shortName) 32 else 27
        val out=IntArray(width*336)
        for (y in 0..239) for (x in 0..319) out[y*width+x]=color(byte(x,y),240)
        // Keep one copy of each seam between overlapping strips.
        for (i in 0..2) for (j in 0 until starts.lastIndex) {
            for (y in 0 until rows) for (x in 0 until starts[j+1]-starts[j]) {
                val index=byte(j*strip+(x xor ((y and 1)*4)),244+i*stride+y)
                val c=color(index,242)
                if (c ushr 24!=0) out[(240+i*rows+y)*width+starts[j]+x]=c
            }
        }
        return Bitmap.createBitmap(out,width,336,Bitmap.Config.ARGB_8888)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(1)
        p.isFilterBitmap = true
        val width=(c.clipBounds.right-c.clipBounds.left).toFloat()
        val scale=maxOf(4.70f,width/290f)
        val scene=android.graphics.Rect(0,0,320,240)
        c.drawBitmap(mark,scene,RectF(620-145*scale,1080-236*scale,
            620+175*scale,1080+4*scale),p)
        val s=minOf(4.5f,(c.clipBounds.right-c.clipBounds.left)/320f)
        c.drawCenteredImage(mark,android.graphics.Rect(0,240,mark.width,240+mark.width*9/40),
            620f,90f,320*s,72*s,p)
    }

    fun draw(c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>) {
        val p=Paint(1)
        fun box(x:Float,y:Float,w:Float,h:Float,color:Long) {
            p.color=color.toInt()
            c.drawRect(x,y,x+w,y+h,p)
        }
        box(c.clipBounds.left.toFloat(),0f,(c.clipBounds.right-c.clipBounds.left).toFloat(),1080f,0xff151619)
        for (i in -15..14) for (j in 0..15) if ((i+j) and 1==0)
            box(620f+i*68,j*68f,68f,68f,0xff33373b)
        box(12f,30f,1216f,1020f,0xff070809)
        box(12f,30f,1216f,9f,0xffcd241e)
        box(12f,1041f,1216f,9f,0xffcd241e)
        fun meter(cx:Float,y:Float,w:Float,key:String,limit:String) {
            box(cx-w/2,y,w,20f,0xff393f45)
            // Each car has its own: the game keeps them in the order of its parts.
            val cap=values.getValue(limit)
            val amount=values.getValue(key).coerceAtMost(cap)
            val color=when {
                amount*4<cap -> 0xffec352a
                amount*4<cap*3 -> 0xffedab34
                else -> 0xff78d588
            }
            if (amount>0) box(cx-w/2,y,w*amount/cap,20f,color)
        }
        meter(309f,230f,496f,"engine0","cap0")
        meter(931f,230f,496f,"transmission0","cap1")
        box(32f,280f,1176f,5f,0xff777c80)
        for (i in 0..3) {
            val y=474f+164*i
            for (j in -3..3) {
                box(35f,y-8+j*17,120f,15f,0xff34363a)
            }
            p.color=0xff0b0c0e.toInt()
            c.drawCircle(95f,y,51f,p)
            meter(345f,y+47,268f,"tires$i","cap3")
            meter(700f,y+47,268f,"suspension$i","cap2")
            meter(1055f,y+47,268f,"brakes$i","cap8")
        }
    }
}
