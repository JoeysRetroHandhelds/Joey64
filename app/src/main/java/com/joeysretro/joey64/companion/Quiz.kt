package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object Quiz {
    fun art(rom:ByteBuffer,title:Boolean):Map<String,Bitmap> {
        // The studio textures are bottom-up. Each board face uses two 64x32 strips.
        fun texture(a:Int,b:Int,width:Int,top:Int,height:Int):Bitmap {
            val pixels=IntArray(width*height) { i ->
                val y=i/width+top
                val base=if(y<32) a else b
                val v=rom.getShort(base+2*((31-y%32)*width+i%width)).toInt()
                fun ch(s:Int)=(v shr s and 31)*255/31
                -0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
            }
            return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
        }
        val result=mutableMapOf("logo" to texture(0x338558,0x339558,64,6,52),
            "set" to texture(0x3797c8,0x378fc8,32,0,64))
        if(!title) {
            // Exact numeric part of the displayed price including the terminator for three digits.
            val prices=intArrayOf(0x31303000,0x32303000,0x33303000,0x34303000,
                0x35303000,0x36303000,0x38303000,0x31303030)
            prices.forEachIndexed { index,price ->
                val base=0x320558+4096*index
                result[price.toString()]=texture(base,base+32768,64,12,40)
            }
        }
        return result
    }

    private fun set(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        p.alpha=175
        for(i in -2..1) {
            val x=620f+i*540f
            c.drawBitmap(art.getValue("set"),null,RectF(x,0f,x+540f,1080f),p)
        }
        p.alpha=255
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        set(c,art,p)
        c.drawBitmap(art.getValue("logo"),null,RectF(268f,22f,972f,594f),p)
        c.drawBitmap(art[((values.getValue("price") shl 8) or values.getValue("priceEnd")).toString()] ?: return,null,RectF(268f,618f,972f,1058f),p)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        set(c,art,p)
        c.drawBitmap(mark,null,RectF(44f,72f,1196f,1008f),p)
    }
}