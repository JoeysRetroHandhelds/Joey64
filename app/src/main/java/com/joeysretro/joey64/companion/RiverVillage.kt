package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** The spring meadow and the roads around the river mouth. */
internal object RiverVillage {
    fun meadow(raw:ByteArray, colors:IntArray):IntArray {
        fun sample(start:Int, columns:Int, x:Int, y:Int, palette:Int):Int {
            val tile = y/32*columns+x/32
            val at = start+tile*512+y%32*16+x%32/2
            val v = raw[at xor 3].toInt() and 255
            return colors[16*palette+if (x%2==0) v shr 4 else v and 15]
        }
        val picture = IntArray(320*256) { i ->
            val x = i%320
            val y = i/320
            val sky = sample(0,4,x*127/320,63-y.coerceAtMost(170)*60/170,0)
            val ground = sample(8192,4,x*127/320,(256-y).coerceAtMost(128)*108/128,1).takeIf { y>=128 }
            val color = if (ground!=null && ground<0) ground else sky
            color or -0x1000000
        }
        for (y in 0..105) for (x in 0..209) {
            val v = sample(16384,8,x*256/210,(105-y)*144/106,2)
            if (v<0) picture[(150+y)*320+x]=v
        }
        val left = intArrayOf(88,44,112,146,146,171,171,215,230)
        val top = intArrayOf(44,44,75,25,44,43,25,76,20)
        for (k in 0..8) for (y in 0..63) for (x in 0..63) {
            val v = raw[(49152+k*2048+(63-y)*32+x/2) xor 3].toInt() and 255
            val ink = colors[48+if (x%2==0) v shr 4 else v and 15]
            if (ink<0) picture[(top[k]+y+28)*320+left[k]+x-8]=ink
        }
        return picture
    }

    fun title(c:Canvas, image:Bitmap) {
        c.drawBitmap(image,Rect(12,0,306,256),RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun map(b:ByteArray):Map<String,Bitmap> {
        require(b.size==256+32768+24*1144+32+1728+32+2048)
        fun byte(i:Int)=b[i].toInt() and 255
        fun color(i:Int):Int {
            val v=byte(i)*256+byte(i+1)
            return -0x1000000 or ((v shr 11)*255/31 shl 16) or
                ((v shr 6 and 31)*255/31 shl 8) or ((v shr 1 and 31)*255/31)
        }
        fun tex(start:Int, width:Int, x:Int, y:Int):Int {
            val v=byte(start+(y*width+x)/2)
            return if (x%2==0) v shr 4 else v and 15
        }
        val water=33024+24*1144
        val house=water+1760
        val pixels=IntArray(448*384) { i ->
            val x=i%448
            val y=i/448
            val at=33024+(y/16*143+77+x/16)*8
            val n=byte(at)
            val palette=when(n) {
                in 0..55 -> 0
                in 112..119 -> 4
                in 120..127 -> 5
                in 128..191 -> 6
                else -> 7
            }
            var u=x%16
            var v=y%16
            repeat(byte(at+2) shr 2 and 3) {
                val swap=u
                u=v
                v=15-swap
            }
            val idx=tex(256+n/8*1024,64,n%4*16+u,n%8/4*16+v)
            val ground=color(palette*32+idx*2)
            if (n in 128..191) {
                val wave=color(water+2*tex(water+32,48,x%48,y%72))
                ((wave and 0xfefefe) shr 1)+((ground and 0xfefefe) shr 1) or -0x1000000
            } else ground
        }
        for (y in 0..45) for (x in 0..63) {
            val index=tex(house+32,64,x,y)
            if (index!=0) pixels[(y+128)*448+136+x]=color(house+index*2)
        }
        return mapOf("map" to Bitmap.createBitmap(pixels,448,384,Bitmap.Config.ARGB_8888))
    }

    fun draw(c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("map"),null,RectF(0f,0f,1240f,1080f),p)
        val x=((values.getValue("x")-77)*16+values.getValue("dx"))*1240f/448
        val y=((values.getValue("y")+1)*16+values.getValue("dy"))*1080f/384
        for ((radius,ink) in listOf(26f to 0xff191715,21f to 0xffffffff,15f to 0xffdc2919)) {
            p.color=ink.toInt()
            c.drawCircle(x,y,radius,p)
        }
    }
}
