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
        val left = intArrayOf(85,45,112,146,146,180,179,213,217)
        val top = intArrayOf(42,42,77,23,44,43,24,76,7)
        for (k in intArrayOf(1,0,2,3,4,5,6,7,8)) for (y in 0..63) for (x in 0..63) {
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
        require(b.size==256+32768+24*1144+32+1728+32+2048+32+3072+1024)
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
        val palette = house+2080
        fun stamp(first:Int, cols:Int, rows:Int, left:Int, top:Int) {
            for (y in 0 until rows*16) for (x in 0 until cols*16) {
                val tile = first+y/16*cols+x/16
                val ink = tex(palette+32,64,tile%4*16+x%16,tile/4*16+y%16)
                if (ink!=0) pixels[(top+y)*448+left+x]=color(palette+ink*2)
            }
        }
        stamp(0,3,3,116,238)
        stamp(9,3,2,176,201)
        stamp(15,2,2,177,250)
        // Planks join the footpaths on the two banks.
        for (x in 384 until 432) for (y in 256 until 272) {
            val ink = tex(palette+3104,64,(x%6),16+y%16)
            pixels[y*448+x] = color(palette+ink*2)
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
