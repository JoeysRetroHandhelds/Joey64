package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect

@Suppress("UNUSED_PARAMETER")
internal object SnowCircuit {

    fun compose(mark: Bitmap): Bitmap {
        require(mark.width==256 && mark.height==192)
        val src=IntArray(256*192)
        mark.getPixels(src,0,256,0,0,256,192)
        val palette=IntArray(256) { i ->
            val k=256*90+2*i
            val n=((src[k] and 255) shl 8) or (src[k+1] and 255)
            fun expand(bit:Int)=((n shr bit) and 31)*255/31
            if(n and 1==0) 0 else 0xff000000.toInt() or (expand(11) shl 16) or
                (expand(6) shl 8) or expand(1)
        }
        val pixels=IntArray(256*410)
        for(i in 0 until 256*90) pixels[i]=palette[src[i] and 255]
        val widths=intArrayOf(64,64,64,32,128,32,128,64,32,64)
        val heights=intArrayOf(64,64,64,64,16,36,32,32,16,64)
        // Town textures are CI4 with adjacent 64-bit halves swapped on odd rows.
        for(i in widths.indices) {
            val start=256*(92+10*i)
            for(y in 0 until heights[i]) for(x in 0 until widths[i]) {
                val u=if(y%2==1) x xor 8 else x
                val pair=src[start+(y*widths[i]+u)/2] and 255
                val index=if(x%2==0) pair shr 4 else pair and 15
                val k=start+2048+2*index
                val n=((src[k] and 255) shl 8) or (src[k+1] and 255)
                fun ch(bit:Int)=((n shr bit) and 31)*255/31
                pixels[(90+i/2*64+y)*256+(i%2)*128+x]=-0x1000000 or
                    (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
            }
        }
        return Bitmap.createBitmap(pixels,256,410,Bitmap.Config.ARGB_8888)
    }

    private fun flags(c: Canvas,p: Paint) {
        for(i in -18..17) for(j in 0..1) {
            val x=620f+i*56
            val y=j*56f
            p.color=if((i+j)%2==0) 0xff101015.toInt() else 0xfff9f9f9.toInt()
            c.drawRect(x,y,x+56,y+56,p)
            c.drawRect(x,968+y,x+56,1024+y,p)
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p=Paint(1)
        p.isFilterBitmap=true
        fun box(x:Float,y:Float,w:Float,h:Float,color:Long) {
            p.color=color.toInt()
            c.drawRect(x,y,x+w,y+h,p)
        }
        fun tile(i:Int,w:Int,h:Int,x:Float,y:Float,width:Float,height:Float) {
            val l=(i%2)*128
            val t=90+i/2*64
            p.color=-1
            c.drawBitmap(mark,Rect(l,t,l+w,t+h),RectF(x,y,x+width,y+height),p)
        }
        box(-340f,0f,1920f,1080f,0xff9796ee)
        box(-340f,645f,1920f,335f,0xffeef1f6)
        for(i in -1..2) tile(0,64,64,500f*i+70,754f,510f,201f)
        box(-340f,953f,1920f,20f,0xff28272b)
        for(i in -1..1) tile(2,64,64,620f*i+370,456f,620f,234f)
        box(-340f,347f,435f,373f,0xff8e412d)
        tile(8,32,16,-135f,311f,238f,119f)
        c.save()
        c.scale(-1f,1f,-135f,0f)
        tile(8,32,16,-135f,311f,238f,119f)
        c.restore()
        for(i in 0..1) {
            val x=426f+116*i
            box(x+80,295f,39f,187f,0xff543929)
            for(j in 0..2) {
                p.color=0xff174036.toInt()
                c.drawCircle(x+100,241f+i*20+52*j,46f+21*j,p)
                p.color=0xfff3f6fe.toInt()
                c.drawCircle(x+100,226f+i*20+52*j,42f+21*j,p)
            }
        }
        box(72f,201f,427f,548f,0xff64401c)
        box(54f,182f,463f,28f,0xfff4f5fc)
        tile(6,128,32,84f,217f,399f,102f)
        tile(5,32,36,192f,495f,177f,249f)
        box(719f,194f,469f,552f,0xff8d8882)
        box(689f,173f,529f,30f,0xfffbfaff)
        tile(4,128,16,761f,224f,390f,65f)
        tile(3,32,64,866f,427f,165f,302f)
        for(j in 0..2) box(768f-j*36,700f+j*22,360f+j*72,20f,0xff5e5d5f)
        box(1188f,370f,400f,353f,0xff305037)
        tile(7,64,32,1250f,406f,230f,115f)
        box(-340f,0f,1920f,1080f,0x35030d25)
        flags(c,p)
        p.color=-1
        c.drawCenteredImage(mark,Rect(0,0,256,90),620f,326f,1216f,427.5f,p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val p=Paint(1)
        p.isFilterBitmap=true
        c.drawBitmap(art.getValue("sky"),null,RectF(-340f,0f,1580f,1080f),p)
        for(i in -2..1) {
            val x=620f+480*i
            c.save()
            c.translate(x,0f)
            if(i%2!=0) c.scale(-1f,1f,240f,0f)
            c.drawBitmap(art.getValue("summit"),null,RectF(0f,120f,480f,1080f),p)
            c.restore()
        }
        p.color=0xaa030d1c.toInt()
        c.drawRect(-340f,0f,1580f,1080f,p)
        c.drawBitmap(art.getValue("sign"),null,RectF(920f,46f,1200f,326f),p)
    }
}
