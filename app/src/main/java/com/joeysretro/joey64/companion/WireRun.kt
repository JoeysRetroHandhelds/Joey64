package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import kotlin.math.*

/** Opening course of Denryuu Ira Ira Bou. Render its verified display list once, off the UI thread. */
internal object WireRun {
    private const val WIDTH = 2048
    private const val HEIGHT = 896
    internal fun mapX(x: Int) = 64 + x/4
    internal fun mapY(y: Int) = 472 - y/4

    fun prepare(source: ByteBuffer, images: Map<String,Bitmap>): Map<String,Bitmap> {
        val result = images.toMutableMap()
        result["rails"] = course(source)
        // The lamps are additive in the game. Let the rail show through their dark pixels.
        for (key in listOf("green","yellow")) {
            val pixels = IntArray(64*64)
            images.getValue(key).getPixels(pixels,0,64,0,0,64,64)
            for (i in pixels.indices) {
                val rgb = pixels[i] and 0xffffff
                pixels[i] = rgb or (((rgb shr 8) and 255) shl 24)
            }
            result[key] = Bitmap.createBitmap(pixels,64,64,Bitmap.Config.ARGB_8888)
        }
        return result
    }

    private fun course(data: ByteBuffer): Bitmap {
        val pixels = IntArray(WIDTH*HEIGHT)
        val depth = FloatArray(pixels.size) { -100f }
        var base = 0
        fun word(p: Int) = data.getShort(p).toInt()
        fun index(at: Int) = base + (data.get(at).toInt() and 255)*8
        fun x(i:Int) = 64f+word(i)/4f
        fun y(i:Int) = 472f-word(i+2)/4f
        fun z(i:Int) = word(i+4).toFloat()
        fun triangle(a:Int,b:Int,c:Int) {
            val ax=x(a); val bx=x(b); val cx=x(c)
            val ay=y(a); val by=y(b); val cy=y(c)
            val det=(by-cy)*(ax-cx)+(cx-bx)*(ay-cy)
            if (abs(det)<0.001f) return
            for (row in max(0,minOf(ay,by,cy).toInt())..min(HEIGHT-1,maxOf(ay,by,cy).toInt())) {
                for (col in max(0,minOf(ax,bx,cx).toInt())..min(WIDTH-1,maxOf(ax,bx,cx).toInt())) {
                    val u=((by-cy)*(col+0.5f-cx)+(cx-bx)*(row+0.5f-cy))/det
                    val v=((cy-ay)*(col+0.5f-cx)+(ax-cx)*(row+0.5f-cy))/det
                    val w=1f-u-v
                    if (minOf(u,v,w)<-0.001f) continue
                    val h=u*z(a)+v*z(b)+w*z(c)
                    val at=row*WIDTH+col
                    if (h<depth[at]) continue
                    depth[at]=h
                    // The tube uses the copper environment colour and a white specular ridge.
                    val light=((h+18f)/30f).coerceIn(0f,1f)
                    fun tint(offset:Int):Int {
                        val shade = data.get(0x48e4+offset).toInt() and 255
                        return (shade+(255-shade)*light*light).toInt()
                    }
                    pixels[at]=(255 shl 24) or (tint(0) shl 16) or (tint(1) shl 8) or tint(2)
                }
            }
        }
        for (p in 0x4958 until 0x64c8 step 8) {
            when (data.get(p).toInt() and 255) {
                4 -> base=data.getInt(p+4) and 0xffffff
                0xbf -> triangle(index(p+5),index(p+6),index(p+7))
            }
        }
        return Bitmap.createBitmap(pixels,WIDTH,HEIGHT,Bitmap.Config.ARGB_8888)
    }

    fun title(c: Canvas, image: Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val left=c.clipBounds.left.toFloat()
        val right=c.clipBounds.right.toFloat()
        if (left<0) c.drawBitmap(image,Rect(0,0,4,224),RectF(left,0f,0f,1080f),p)
        if (right>1240) c.drawBitmap(image,Rect(292,0,296,224),RectF(1240f,0f,right,1080f),p)
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun stamp(key:String,x:Float,y:Float,w:Float,h:Float,region:Rect?=null) {
            c.drawBitmap(art.getValue(key),region,RectF(x,y,x+w,y+h),p)
        }
        c.drawColor(0xff000000.toInt())
        p.alpha=112
        for (i in -3..5) for (j in 0..1) stamp("beam",i*420f,240f+j*420f,420f,420f)
        p.alpha=255
        stamp("heading",28f,56f,476f,136f)
        stamp("pulse",510f,64f,372f,124f)
        stamp("meter",902f,16f,302f,234f,Rect(0,0,53,41))
        val time=PageStrip(c,p)
        fun digit(key:String,x:Float) {
            val y=values.getValue(key)
            time.tile(art.getValue("seconds"),x,28f,125f,213f,Rect(1,y,23,y+37))
        }
        digit("tens",925f)
        digit("ones",1055f)
        time.draw(1053f)
        val x=mapX(values.getValue("wandX"))
        val y=mapY(values.getValue("wandY"))
        fun wand(cx:Float,cy:Float,r:Float) {
            stamp("green",cx-4*r,cy-4*r,8*r,8*r)
            stamp("yellow",cx-2*r,cy-2*r,4*r,4*r)
            p.color=0xffffffff.toInt()
            c.drawCircle(cx,cy,r,p)
        }
        val offset=PageInk.start(art.getValue("rails"),620f,1240f)
        stamp("rails",offset,210f,1240f,542f)
        wand(offset+x*1240f/WIDTH,210f+y*542f/HEIGHT,10f)
        val left=(x-175).coerceIn(0,WIDTH-620)
        val top=(y-93).coerceIn(0,HEIGHT-186)
        stamp("rails",0f,708f,1240f,372f,Rect(left,top,left+620,top+186))
        wand(2f*(x-left),708f+2*(y-top),19f)
    }
}
