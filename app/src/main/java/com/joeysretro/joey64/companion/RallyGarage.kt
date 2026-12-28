package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object RallyGarage {
    fun compose(mark:Bitmap):Bitmap {
        require(mark.width==336 && mark.height==325)
        val data=IntArray(336*325)
        mark.getPixels(data,0,336,0,0,336,325)
        fun byte(x:Int,y:Int)=data[336*y+x] and 255
        fun color(index:Int,pal:Int):Int {
            val x=index%128*2
            val y=pal+index/128
            val n=(byte(x,y) shl 8) or byte(x+1,y)
            fun channel(shift:Int)=((n shr shift) and 31)*255/31
            return (if (n and 1==1 || pal==240) 0xff000000.toInt() else 0) or
                (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        val out=IntArray(320*336)
        for (y in 0..239) for (x in 0..319) out[y*320+x]=color(byte(x,y),240)
        // The title cloth uses overlapping strips. Keep one copy of each seam.
        val starts=intArrayOf(0,52,105,159,212,265,320)
        for (i in 0..17) for (y in 0..23) for (x in 0 until starts[i%6+1]-starts[i%6]) {
            val index=byte(i%6*56+(x xor ((y and 1)*4)),244+i/6*27+y)
            val c=color(index,242)
            if (c ushr 24!=0) out[(240+i/6*24+y)*320+starts[i%6]+x]=c
        }
        return Bitmap.createBitmap(out,320,336,Bitmap.Config.ARGB_8888)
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
        c.drawBitmap(mark,android.graphics.Rect(0,240,320,312),
            RectF(620-160*s,90f,620+160*s,90+72*s),p)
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
        fun meter(cx:Float,y:Float,w:Float,key:String,cap:Int) {
            box(cx-w/2,y,w,20f,0xff393f45)
            val amount=values.getValue(key)
            val color=when {
                amount*4<cap -> 0xffec352a
                amount*4<cap*3 -> 0xffedab34
                else -> 0xff78d588
            }
            if (amount>0) box(cx-w/2,y,w*amount/cap,20f,color)
        }
        meter(309f,230f,496f,"engine0",15150)
        meter(931f,230f,496f,"transmission0",12000)
        box(32f,280f,1176f,5f,0xff777c80)
        for (i in 0..3) {
            val y=474f+164*i
            for (j in -3..3) {
                box(35f,y-8+j*17,120f,15f,0xff34363a)
            }
            p.color=0xff0b0c0e.toInt()
            c.drawCircle(95f,y,51f,p)
            meter(345f,y+47,268f,"tires$i",4900)
            meter(700f,y+47,268f,"suspension$i",3000)
            meter(1055f,y+47,268f,"brakes$i",5200)
        }
    }
}
