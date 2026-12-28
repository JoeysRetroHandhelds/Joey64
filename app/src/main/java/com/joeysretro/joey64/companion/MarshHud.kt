package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object MarshHud {

    // The castle uses 64 by 32 CI4 tiles. The red seal uses 16 by 16 CI8 tiles.
    fun compose(mark: Bitmap): Bitmap {
        require(mark.width==512 && mark.height==462)
        val src=IntArray(512*462)
        mark.getPixels(src,0,512,0,0,512,462)
        fun byte(i:Int)=src[i] and 255
        fun palette(y:Int,n:Int)=IntArray(n) { i ->
            val index=y*512+2*i
            val color=(byte(index) shl 8) or byte(index+1)
            fun expand(bit:Int)=((color shr bit) and 31)*255/31
            0xff000000.toInt() or (expand(11) shl 16) or (expand(6) shl 8) or expand(1)
        }
        val castle=palette(300,16)
        val seal=palette(461,256)
        val out=IntArray(856*480)
        for(y in 0..479) for(x in 0..855) {
            val u=when {
                x<108 -> 107-x
                x>=748 -> 1387-x
                else -> x-108
            }
            val tile=y/32*10+u/64
            val pair=byte(tile*1024+y%32*32+u%64/2)
            out[y*856+x]=castle[if(u%2==0) pair shr 4 else pair and 15]
        }
        for(y in 0..319) for(x in 0..255) {
            val tile=y/16*16+x/16
            out[(y+80)*856+185+x]=seal[byte(301*512+tile*256+y%16*16+x%16)]
        }
        return Bitmap.createBitmap(out,856,480,Bitmap.Config.ARGB_8888)
    }

    fun title(c: Canvas,art:Map<String,Bitmap>,mark: Bitmap) {
        val p=Paint(1)
        p.isFilterBitmap=true
        c.drawBitmap(mark,null,RectF(-343f,0f,1583f,1080f),p)
    }

    private val panels=java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun healthPlate(sheet:Bitmap):Bitmap=synchronized(panels) {
        panels.getOrPut(sheet) {
            // The HUD is stored in 32 by 16 tiles, eight across.
            val pixels=IntArray(32*384)
            sheet.getPixels(pixels,0,32,0,0,32,384)
            val panel=IntArray(42*22)
            for(y in 0..21) for(x in 0..41) {
                val u=x+59
                val v=y+25
                panel[y*42+x]=pixels[(v/16*8+u/32)*512+v%16*32+u%32]
            }
            Bitmap.createBitmap(panel,42,22,Bitmap.Config.ARGB_8888)
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(1)
        p.isFilterBitmap=true
        val panel=healthPlate(art.getValue("metal"))
        p.color=0xff050905.toInt()
        c.drawRect(c.clipBounds.left.toFloat(),0f,c.clipBounds.right.toFloat(),1080f,p)
        val hp=values.getValue("health")
        for(i in 0..1) {
            val span=244f+(0f-c.clipBounds.left).coerceAtLeast(0f)
            val x=if(i==0) 363f-span else 877f
            for(j in 0..9) {
                val y=462f-j*44
                p.color=0xff15230e.toInt()
                c.drawRect(x,y,x+span,y+30,p)
                val fill=(hp-j*10).coerceIn(0,10)*span/10f
                p.color=0xff4ba506.toInt()
                val left=if(i==0) x+span-fill else x
                c.drawRect(left,y,left+fill,y+30,p)
            }
        }
        p.color=0xffffffff.toInt()
        c.drawBitmap(art.getValue("@padded/face"),null,RectF(365f,21f,875f,531f),p)
        p.color=0xff353c33.toInt()
        c.drawRect(104f,532f,1136f,1060f,p)
        p.color=0xffffffff.toInt()
        c.drawBitmap(panel,null,RectF(116f,544f,1124f,1048f),p)
    }
}
