package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object StarBowl {
    // The opening splash draws two rows of RGBA letters over a repeating 555 star.
    fun compose(mark:Bitmap):Bitmap {
        val packed=IntArray(128*346)
        mark.getPixels(packed,0,128,0,0,128,346)
        fun byte(i:Int)=packed[i] and 255
        val out=IntArray(320*180) { i ->
            val x=i%320
            val y=i/320
            val at=128*330+2*((y+6)%32*32+(x+16)%32)
            val v=byte(at)*256+byte(at+1)
            fun rgb(s:Int)=((v shr s) and 31)*255/31
            -0x1000000 or (rgb(11) shl 16) or (rgb(6) shl 8) or rgb(1)
        }
        fun line(y:Int,indices:IntArray,xs:IntArray) {
            val widths=intArrayOf(32,20,16,24,8,24,24,20,24,24,16)
            for((n,id) in indices.withIndex()) {
                val w=widths[id]
                for(i in 0 until w*30) {
                    val at=128*(30*id+i/w)+i%w*4
                    val a=byte(at+3)
                    if(a==0) continue
                    val j=(y+i/w)*320+xs[n]+i%w
                    fun mix(k:Int,s:Int)=(byte(at+k)*a+((out[j] ushr s) and 255)*(255-a)+127)/255
                    out[j]=-0x1000000 or (mix(0,16) shl 16) or (mix(1,8) shl 8) or mix(2,0)
                }
            }
        }
        line(63,intArrayOf(0,1,2,3,4,5),intArrayOf(112,140,156,166,186,190))
        line(88,intArrayOf(6,5,7,8,3,2,6,9,10,5),intArrayOf(73,91,109,123,141,171,181,199,217,229))
        return Bitmap.createBitmap(out,320,180,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        c.drawBitmap(mark,null,RectF(-340f,0f,1580f,1080f),Paint(3))
    }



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

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(3)
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        for(i in -2..1) for(j in 0..1) {
            val x=620f+i*540
            val y=j*540f
            c.save()
            c.scale(if(i%2==0) 1f else -1f,if(j%2==0) 1f else -1f,x+270,y+270)
            tile("rock",x,y,540f,540f)
            c.restore()
        }
        for(i in -1..0) {
            c.save()
            if(i==0) c.scale(-1f,1f,620f,0f)
            tile("lane",70f,-12f,550f,1104f)
            c.restore()
        }
        tile("trio",134f,30f,201f,201f)
        c.drawBitmap(padded(art.getValue("player")),null,RectF(362f,30f,882f,230f),p)

        // Project the game's four quads and arrowhead directly from the lane floor.
        for(base in 0..16 step 4) {
            val path=android.graphics.Path()
            for(i in base until base+if(base==16) 3 else 4) {
                val x=620f-values.getValue("x"+i)*1.1f
                val y=953f-values.getValue("z"+i)*0.99f
                if(i==base) path.moveTo(x,y) else path.lineTo(x,y)
            }
            path.close()
            p.color=-0x1000000 or (values.getValue("rgb"+base) ushr 8)
            c.drawPath(path,p)
        }
    }
}
