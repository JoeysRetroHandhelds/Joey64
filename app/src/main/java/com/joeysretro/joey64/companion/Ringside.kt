package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object Ringside {

    // A clear one-texel gutter lets bilinear filtering taper off at the edges.
    private val sprites=java.util.WeakHashMap<Bitmap,MutableMap<Int,Bitmap>>()
    private fun padded(src: Bitmap, y: Int=0, w: Int=src.width, h: Int=src.height): Bitmap =
        synchronized(sprites) {
            sprites.getOrPut(src) { mutableMapOf() }.getOrPut(y) {
                val pixels=IntArray((w+2)*(h+2))
                src.getPixels(pixels,w+3,w+2,0,y,w,h)
                Bitmap.createBitmap(pixels,w+2,h+2,Bitmap.Config.ARGB_8888)
            }
        }

    // The brightest channel carries the letter's shading, edge included.
    private val shades=java.util.WeakHashMap<Bitmap,MutableMap<Int,Bitmap>>()
    private fun shaded(src: Bitmap, g: Int, b: Int): Bitmap = synchronized(shades) {
        shades.getOrPut(src) { mutableMapOf() }.getOrPut(g) {
            val pixels=IntArray(src.width*src.height)
            src.getPixels(pixels,0,src.width,0,0,src.width,src.height)
            for(i in pixels.indices) {
                val v=pixels[i] shr 16 and 255
                pixels[i]=(pixels[i] and 0xff000000.toInt()) or (v shl 16) or (v*g/255 shl 8) or (v*b/255)
            }
            Bitmap.createBitmap(pixels,src.width,src.height,Bitmap.Config.ARGB_8888)
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p=Paint(1)
        p.isFilterBitmap=true
        val l=c.clipBounds.left.toFloat()
        val r=c.clipBounds.right.toFloat()
        p.color=0xffdedede.toInt()
        c.drawRect(l,0f,r,1080f,p)
        for(i in 0..2) {
            val y=50f+i*476
            p.color=0xffa6a6a6.toInt()
            c.drawRect(l,y,r,y+35,p)
            p.color=0xffbcbcbc.toInt()
            c.drawRect(l,y+4,r,y+10,p)
        }
        fun piece(y:Int,w:Int,h:Int,top:Float) {
            c.drawCenteredImage(padded(mark,y,w,h),null,620f,top-5,(w+2)*5f,(h+2)*5f,p)
        }
        piece(0,168,63,95f)
        piece(63,228,68,637f)
        piece(131,228,77,343f)
        piece(208,84,40,273f)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>, secondRound: Boolean=false) {
        val p=Paint(1)
        p.isFilterBitmap=true
        val l=c.clipBounds.left.toFloat()
        val r=c.clipBounds.right.toFloat()
        fun box(x:Float,y:Float,w:Float,h:Float,color:Long) {
            p.color=color.toInt()
            c.drawRect(x,y,x+w,y+h,p)
        }
        box(l,0f,r-l,1080f,0xff080910)
        for(i in 0..1) {
            val key=if(secondRound) {
                if(i==0) "thunder" else "samchay"
            } else if(i==0) "rivera" else "brown"
            val portrait="boxer"+values.getValue(when {
                secondRound -> if(i==0) "leftWord" else "rightWord"
                i==0 -> "leftBoxer"
                else -> "rightBoxer"
            })
            val tint=if(i==0) 0xffc61915 else 0xff153ec4
            val y=226f+i*428
            for(j in 0..2) {
                box(l,y+38+j*140,r-l,24f,tint)
                box(l,y+41+j*140,r-l,4f,0x66ffffff)
            }
            box(211f,y,991f,378f,0xff11131c)
            box(38f,y,345f,346f,tint)
            box(50f,y+12,321f,322f,if(secondRound) 0xff080910 else 0xff292833)
            p.alpha=255
            c.drawCenteredImage(art.getValue(portrait),null,210.5f,y+13,if(secondRound) 223f else 320f,320f,p)
            for(j in 0..1) {
                val top=y+105+78*j
                val n=values.getValue(key+if(j==0) "HP" else "Energy")
                box(415f,top,750f,62f,0xff828292)
                box(419f,top+4,742f,54f,0xff04040c)
                val width=742f*n/100
                box(419f,top+4,width,54f,if(j==0) 0xffea4018 else 0xff204bf5)
                box(419f,top+4,width,10f,0x44ffffff)
            }
            val count=values.getValue(key+"Letters")
            // The sequel fills the word three times: yellow, then red, then white.
            val letters="RUMBLE".mapIndexed { j,ch ->
                val lit=padded(art.getValue(ch.toString()))
                if(count>12+j) shaded(lit,246,214) else if(count>6+j) shaded(lit,24,8) else lit
            }
            val bounds=PageInk()
            letters.forEachIndexed { j,b -> bounds.add(b,124f*j,126f) }
            val start=bounds.shift(790f)
            for(j in letters.indices) {
                val x=start+124*j
                p.alpha=if(j<count) 255 else 80
                c.drawBitmap(letters[j],null,RectF(x,y+244,x+126,y+370),p)
            }
            p.alpha=255
        }
    }
}
