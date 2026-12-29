package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object CityTerrain {
    // The setup menu paints the tree on its grey control strip.
    fun tree(source:Bitmap):Bitmap {
        require(source.width==16 && source.height==16)
        val pixels=IntArray(256)
        source.getPixels(pixels,0,16,0,0,16,16)
        val paper=pixels[0]
        for (i in pixels.indices) if (pixels[i]==paper) pixels[i]=0
        return Bitmap.createBitmap(pixels,16,16,Bitmap.Config.ARGB_8888)
    }

    // Repeated sky tiles share records. Resolve the cartridge's table in display order.
    fun logo(data:ByteBuffer):Bitmap {
        val colors=IntArray(256) {
            val v=data.getShort(0x12ccc8+it*2).toInt()
            fun component(s:Int)=(v shr s and 31)*255/31
            Color.rgb(component(11),component(6),component(1))
        }
        val pixels=IntArray(640*480)
        repeat(300) { tile ->
            val record=data.getInt(0xe20d0+tile*4)-0x8008fdf0.toInt()
            require(record in 0xe2580..0x12c8b0 && data.getInt(record)==0x00200020)
            val start=(tile/20)*32*640+(tile%20)*32
            for (j in 0 until 1024) {
                pixels[start+(j/32)*640+j%32]=colors[data.get(record+24+j).toInt() and 255]
            }
        }
        return Bitmap.createBitmap(pixels,640,480,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,mark:Bitmap) {
        c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val palette=art.getValue("terrain")
        val p=Paint()
        fun color(i:Int)=palette.getPixel(i,0)
        fun bit(row:Int,x:Int)=row and (1 shl x)!=0
        fun ground(y:Float) {
            c.save()
            c.translate(620f,y)
            c.scale(-14.2f,11.6f)
            c.rotate(45f)
            c.translate(-30f,-30f)
        }
        c.drawColor(Color.BLACK)
        for (i in 8 downTo 1) {
            ground(512f+7f*i)
            p.color=color(if(i<=2) 125 else 165)
            c.drawRect(0f,0f,60f,60f,p)
            c.restore()
        }
        ground(512f)
        p.color=color(120)
        c.drawRect(0f,0f,60f,60f,p)
        val water=color(95)
        val slope=color(124)
        val ridge=color(118)
        for (y in 0..59) for (half in 0..1) {
            val index=y*2+half
            val river=v.getValue("w$index")
            val flat=v.getValue("f$index")
            for (i in 0..29) {
                val x=half*30f+i
                p.color=when {
                    bit(river,i) -> water
                    !bit(flat,i) -> if (i>0 && !bit(flat,i-1)) ridge else slope
                    else -> continue
                }
                c.drawRect(x,y.toFloat(),x+1.02f,y+1.02f,p)
            }
        }
        c.restore()
        val sprite=Paint(Paint.FILTER_BITMAP_FLAG)
        val tree=art.getValue("tree")
        // The cover plane is sampled every fourth plot. Only draw vegetation
        // on occupied plots whose upper nibble is clear, never over buildings.
        for (y in 0..29) {
            val empty=v.getValue("e$y")
            val natural=v.getValue("n$y")
            for (x in 0..29) if (!bit(empty,x) && bit(natural,x)) {
                val left=620f+(y-x)*20.08f
                val top=512f+(x+y-29.5f)*16.4f
                c.drawBitmap(tree,null,RectF(left-18f,top-33f,left+18f,top+6f),sprite)
            }
        }
        c.drawBitmap(art.getValue("compass"),null,RectF(922f,760f,1198f,1036f),sprite)
    }
}
