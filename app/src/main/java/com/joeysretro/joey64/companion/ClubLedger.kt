package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.nio.ByteBuffer
import java.util.Locale

/** Premier Manager menu and the selected club's finances. */
internal object ClubLedger {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,Rect(0,0,496,432),RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun menu(raw:ByteArray):IntArray {
        require(raw.size==8192+8192+2*2048+24576+4*2048)
        fun byte(i:Int)=raw[i xor 3].toInt() and 255
        fun word(i:Int)=byte(i)*256+byte(i+1)
        fun pixel(i:Int):Int {
            val v=word(i)
            if (v and 1==0) return 0
            return -0x1000000 or ((v shr 11)*255/31 shl 16) or
                ((v shr 6 and 31)*255/31 shl 8) or ((v shr 1 and 31)*255/31)
        }
        val result=IntArray(496*432) { i ->
            val x=i%496
            val y=i/496
            pixel(8192+2*((y/2%32)*128+(x/2+y/64*20)%128))
        }
        fun stamp(a:Int,x:Int,y:Int,w:Int,h:Int,scale:Int,stride:Int=w) {
            for (v in 0 until h*scale) for (u in 0 until w*scale) {
                val rgb=pixel(a+2*(v/scale*stride+u/scale))
                if (rgb!=0) result[(y+v)*496+x+u]=rgb
            }
        }
        stamp(45056,30,154,32,32,2)
        stamp(47104,385,186,32,32,2)
        stamp(49152,10,308,32,32,3)
        stamp(51200,398,324,32,32,2)
        val depths=FloatArray(result.size) { -100f }
        var base=0
        var texture=0
        for (i in 0x1450 until 0x1f28 step 8) when (byte(i)) {
            1 -> base=word(i+6)
            253 -> texture=if (word(i+6)==40) 16384 else 18432
            5 -> {
                fun coord(k:Int,r:Int)=word(base+byte(i+k)*8+r).toShort().toInt()
                fun x(k:Int)=248+coord(k,0)*3
                fun y(k:Int)=276-coord(k,2)*3
                val ax=x(1);val ay=y(1);val bx=x(2);val by=y(2);val cx=x(3);val cy=y(3)
                val area=(bx-ax)*(cy-ay)-(by-ay)*(cx-ax)
                if (area==0) continue
                for (v in minOf(ay,by,cy)..maxOf(ay,by,cy)) for (u in minOf(ax,bx,cx)..maxOf(ax,bx,cx)) {
                    val s=((u-ax)*(cy-ay)-(v-ay)*(cx-ax))/area.toFloat()
                    val t=((v-ay)*(bx-ax)-(u-ax)*(by-ay))/area.toFloat()
                    if (s<0 || t<0 || s+t>1.00001f) continue
                    val z=coord(1,4)*(1-s-t)+coord(2,4)*s+coord(3,4)*t
                    val pos=v*496+u
                    if (z<depths[pos]) continue
                    depths[pos]=z
                    val tx=((u-110)*32/276).coerceIn(0,31)
                    val ty=((v-138)*32/276).coerceIn(0,31)
                    result[pos]=pixel(texture+2*(ty*32+tx))
                }
            }
        }
        stamp(20480,88,18,160,64,2,192)
        return result
    }

    // The labels and the fixed-width font are part of the same checked snapshot.
    fun prepare(src:ByteBuffer,images:Map<String,Bitmap>):Map<String,Bitmap> {
        val result=images.toMutableMap()
        for ((i,key) in listOf("club","ground","cash","ticket","bonus").withIndex()) {
            val start=i*24
            val length=(1..23).first { src.get(start+it).toInt()==0 }
            val name=String(ByteArray(length){src.get(start+it)},Charsets.US_ASCII).uppercase(Locale.ROOT)
            require(name.all { it in 'A'..'Z' || it==' ' })
            val width=length*11
            val pixels=IntArray(width*16)
            for ((j,ch) in name.withIndex()) {
                val slot=ch.code-32
                images.getValue("font").getPixels(pixels,j*11,width,slot%32*16,48+slot/32*16,11,16)
            }
            result[key]=Bitmap.createBitmap(pixels,width,16,Bitmap.Config.ARGB_8888)
        }
        return result
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(k:String,u:Int,v:Int,w:Int,h:Int,x:Int,y:Int,dw:Int,dh:Int) {
            c.drawBitmap(art.getValue(k),Rect(u,v,u+w,v+h),
                RectF(x.toFloat(),y.toFloat(),(x+dw).toFloat(),(y+dh).toFloat()),p)
        }
        for (y in 0..8) for (x in -1..2) put("wall",0,0,128,32,x*512-y%2*130,y*128,512,128)
        for (j in 0..3) put("star",0,0,32,32,if (j%2==0) 13 else 1050,if (j<2) 32 else 875,178,178)
        fun label(key:String,y:Int,maxWidth:Int,height:Int) {
            val w=art.getValue(key).width
            val dw=minOf(w*height/16,maxWidth)
            c.drawCenteredImage(art.getValue(key),Rect(0,0,w,16),620f,y.toFloat(),dw.toFloat(),height.toFloat(),p)
        }
        label("club",28,900,106)
        label("ground",139,780,66)
        c.drawCenteredImage(art.getValue("heading"),Rect(0,0,80,32),620f,212f,514f,180f,p)
        fun money(key:String,y:Int) {
            label(key,y,1080,65)
            val value=String.format(Locale.ROOT,"$%,d",values.getValue(key))
            val amount=PageStrip(c,p)
            for ((i,ch) in value.withIndex()) {
                val slot=ch.code-32
                val x=slot%32*16
                val top=48+slot/32*16
                amount.tile(art.getValue("font"),i*60f,y+63f,89f,113f,Rect(x,top,x+16,top+16))
            }
            amount.draw(620f)
        }
        money("cash",410)
        money("ticket",610)
        money("bonus",801)
    }
}
