package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import java.nio.ByteBuffer

internal object SnowTown {
    // Colour tiles each have their own four-bit opacity plane. The rightmost
    // column is padded to a full tile, while the last row uses its actual height.
    fun load(src:ByteBuffer,key:String,out:MutableMap<String,Bitmap>) {
        val frames=src.getShort(0).toInt()
        require(frames==if (key=="mood") 10 else 1)
        repeat(frames) { j ->
            val at=src.getInt(8+8*j)
            require(at in 0..src.limit()-16)
            val cols=src.getShort(at).toInt()
            val rows=src.getShort(at+2).toInt()
            val w=src.getShort(at+4).toInt()
            val h=src.getShort(at+6).toInt()
            require(w in 1..288 && h in 1..128 && src.getInt(at+8)==32 && src.getInt(at+12)==32)
            require(cols==(w+31)/32 && rows==(h+31)/32)
            val pixels=IntArray(w*h)
            var pos=at+16
            for (y in 0 until h step 32) for (x in 0 until w step 32) {
                val n=32*minOf(32,h-y)
                require(pos<=src.limit()-5*n/2)
                for (i in 0 until n) {
                    val col=x+i%32
                    if (col>=w) continue
                    val pair=src.get(pos+n*2+i/2).toInt()
                    val alpha=((pair ushr (if (i%2==0) 4 else 0)) and 15)*17
                    val rgb=PageBanks.rgba(src.getShort(pos+2*i).toInt()) and 0xffffff
                    pixels[(y+i/32)*w+col]=(alpha shl 24) or rgb
                }
                pos+=5*n/2+8
            }
            val image=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
            if (frames==1) out[key]=image else out[key+(9-j)]=image
        }
    }

    fun background(c:Canvas,art:Map<String,Bitmap>,title:Boolean) {
        val edges=c.clipBounds
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        for (x in Math.floorDiv(edges.left,350)*350 until edges.right step 350)
            for (y in 0 until 900 step 350)
                c.drawBitmap(art.getValue("night"),null,RectF(x.toFloat(),y.toFloat(),x+350f,y+350f),p)
        p.isAntiAlias=true
        val left=edges.left.toFloat()-1
        val right=edges.right.toFloat()+1
        fun hill(y:Float,peak:Float,color:Int) {
            p.color=color
            val path=Path()
            path.moveTo(left,1081f)
            path.lineTo(left,y)
            path.quadTo(620f,peak,right,y+60)
            path.lineTo(right,1081f)
            path.close()
            c.drawPath(path,p)
        }
        hill(660f,175f,0xff285149.toInt())
        hill(758f,559f,0xffd0e3f0.toInt())
        hill(888f,704f,0xfffafcfe.toInt())
        fun fir(x:Float,y:Float,height:Float) {
            val size=if (title) height*.60f else height
            p.color=0xff503123.toInt()
            c.drawRect(x-size*.05f,y-size*.25f,x+size*.05f,y,p)
            c.save()
            val outline=Path()
            val top=y-size
            outline.moveTo(x,top)
            outline.lineTo(x+size*.33f,y-size*.1f)
            outline.lineTo(x-size*.33f,y-size*.1f)
            outline.close()
            c.clipPath(outline)
            val half=(y-size*.1f-top)*.5f
            c.drawBitmap(art.getValue("pine"),null,RectF(x-half,top,x+half,y-size*.1f),p)
            c.restore()
        }
        for (x in -360..1600 step 240) fir(x.toFloat(),767f,if (x%480<200) 370f else 300f)
        fir(58f,992f,650f)
        fir(1182f,964f,624f)
        if (!title) {
            p.color=0xff5c3926.toInt()
            c.drawRect(571f,485f,669f,1030f,p)
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>,
             image:(String,Float,Float,Float)->Unit,text:(String,Float,Float,Float,Int)->Unit) {
        background(c,art,false)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun plank(y:Float,angle:Float,body:()->Unit) {
            c.save()
            c.rotate(angle,620f,y)
            paint.color=0xff362218.toInt()
            c.drawRect(101f,y-186,1139f,y+198,paint)
            c.drawBitmap(art.getValue("wood"),Rect(0,41,128,87),RectF(108f,y-184,1132f,y+184),paint)
            paint.color=0x44200803
            c.drawRect(108f,y-184,1132f,y+184,paint)
            for (x in listOf(143f,1097f)) {
                paint.color=0xff392619.toInt()
                c.drawCircle(x,y,12f,paint)
                paint.color=0xffb39d87.toInt()
                c.drawCircle(x-2,y-3,8f,paint)
            }
            body()
            c.restore()
        }
        plank(301f,-3f) {
            text("SCORE",620f,219f,90f,6)
            text(v.getValue("score").toString(),620f,370f,189f,6)
        }
        plank(740f,2f) {
            image("mood"+v.getValue("face").coerceIn(0,9),355f,740f,351f)
            text("HEALTH",778f,663f,88f,5)
            text(v.getValue("health").toString(),778f,809f,180f,6)
        }
    }
}
