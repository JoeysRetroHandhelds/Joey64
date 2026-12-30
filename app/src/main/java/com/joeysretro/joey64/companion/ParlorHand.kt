package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import org.json.JSONArray

/** The title uses a dictionary of indexed table tiles and a three-part wordmark. */
internal object ParlorHand {
    fun scene(raw:ByteArray,grid:JSONArray):IntArray {
        require(grid.length()==180 && raw.size==147456+1536+256*256+256*224+96*224)
        fun byte(i:Int)=raw[i xor 3].toInt() and 255
        fun color(i:Int):Int {
            val v=byte(i)*256+byte(i+1)
            return if (v and 1==0) 0 else -0x1000000 or ((v shr 11)*255/31 shl 16) or
                ((v shr 6 and 31)*255/31 shl 8) or ((v shr 1 and 31)*255/31)
        }
        val result=IntArray(640*512)
        for (i in 0 until grid.length()) {
            val cell=grid.getJSONArray(i)
            val start=cell.getInt(0)
            val palette=cell.getInt(1)
            require(start in 0..139504 && palette in 0..147424)
            for (y in 0..31) for (x in 0..31) {
                val packed=byte(start+y*256+x/2)
                val index=if (x%2==0) packed shr 4 else packed and 15
                result[(i/20*32+y)*640+i%20*32+x]=color(palette+index*2) or -0x1000000
            }
        }
        var source=147456+1536
        for (i in 0..2) {
            val w=if (i==2) 96 else 256
            val left=listOf(0,256,511)[i]
            for (y in 0 until 224) for (x in 0 until w) {
                val rgb=color(147456+i*512+2*byte(source+y*w+x))
                if (rgb!=0) result[(288+y)*640+left+x]=rgb
            }
            source+=w*(if (i==0) 256 else 224)
        }
        return result
    }

    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(146,0,477,288),RectF(0f,0f,1240f,1080f),p)
        c.drawBitmap(image,Rect(0,288,608,512),RectF(14f,236f,1226f,692f),p)
    }

    internal fun slot(n:Int)=when (n) {
        in 2..9 -> n-2
        10 -> 31
        in 13..20 -> n-5
        21 -> 32
        in 24..31 -> n-8
        32 -> 33
        in 35..41 -> n-11
        else -> -1
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(key:String,u:Int,v:Int,w:Int,h:Int,x:Int,y:Int,dw:Int,dh:Int) {
            c.drawBitmap(art.getValue(key),Rect(u,v,u+w,v+h),
                RectF(x.toFloat(),y.toFloat(),(x+dw).toFloat(),(y+dh).toFloat()),p)
        }
        for (row in 0..8) for (col in 0..6) put("cloth",0,0,48,32,col*192,row*128,192,128)
        fun tile(code:Int,x:Int,y:Int,w:Int,h:Int) {
            val id=slot(code)
            if (id<0) return
            val key=when (code) {
                in 13..21 -> "circles"
                in 24..32,40 -> "bamboo"
                else -> "characters"
            }
            put(key,id%8*32,id/8*28,30,28,x,y,w,h)
        }
        val used=values.getValue("discards")
        for (i in 0 until 20) {
            val x=33+i%10*118
            val y=28+i/10*166
            if (i<used) tile(values.getValue("out"+i),x,y,112,156)
            else put("back",0,0,32,28,x,y,112,156)
        }
        val count=values.getValue("count")
        for (i in 0 until count) {
            val selected=count==14 && values.getValue("cursor")==i
            val y=443+i/7*334-(if (selected) 68 else 0)
            val columns=minOf(7,count-i/7*7)
            tile(values.getValue("in"+i),620-82-(columns-1)*171/2+i%7*171,y,164,260)
        }
    }
}
