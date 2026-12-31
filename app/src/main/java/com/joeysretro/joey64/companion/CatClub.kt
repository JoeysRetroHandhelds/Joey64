package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect

@Suppress("UNUSED_PARAMETER")
internal object CatClub {
    private data class V(val x:Int,val y:Int,val z:Int)

    // Each menu glyph has a separate Fast3D display list and local origin.
    fun compose(mark:Bitmap):Bitmap {
        val raw=IntArray(512*112)
        mark.getPixels(raw,0,512,0,0,512,112)
        fun byte(i:Int)=raw[i] and 255
        fun word(i:Int)=256*byte(i)+byte(i+1)
        val out=IntArray(1120*720)
        val cache=arrayOfNulls<V>(32)
        val depth=IntArray(out.size){-1000}
        fun triangle(i:Int) {
            val a=cache[byte(i+5)/2]!!
            val b=cache[byte(i+6)/2]!!
            val c=cache[byte(i+7)/2]!!
            val dx=b.x-a.x
            val dy=b.y-a.y
            val ex=c.x-a.x
            val ey=c.y-a.y
            val det=dx*ey-dy*ex
            if(det==0) return
            for(y in minOf(a.y,b.y,c.y)..maxOf(a.y,b.y,c.y))
                for(x in minOf(a.x,b.x,c.x)..maxOf(a.x,b.x,c.x)) {
                    val u=((x-a.x)*ey-(y-a.y)*ex)/det.toFloat()
                    val w=((y-a.y)*dx-(x-a.x)*dy)/det.toFloat()
                    if(u<0 || w<0 || u+w>1.0001f) continue
                    val z=(a.z+u*(b.z-a.z)+w*(c.z-a.z)).toInt()
                    val k=y*1120+x
                    if(z<depth[k]) continue
                    depth[k]=z
                    out[k]=when {
                        a.z==b.z && a.z==c.z -> 0xffffc300.toInt()
                        a.x+b.x+c.x<3*560 -> 0xffb66b00.toInt()
                        else -> 0xffd58b00.toInt()
                    }
                }
        }
        // The first vertex command points to the start of the captured vertices.
        val vertexStart=word(76*512+6)
        fun glyph(list:Int,cx:Int,cy:Int) {
            var i=76*512+list-0x50c0
            while(byte(i)!=184) {
                when(byte(i)) {
                    4 -> {
                        val base=word(i+6)-vertexStart
                        for(j in 0 until minOf(32,(76*512-base)/16)) {
                            val k=base+j*16
                            val z=word(k+4).toShort().toInt()
                            val x=word(k).toShort().toInt()
                            val y=word(k+2).toShort().toInt()
                            cache[j]=V(cx-x*4-z/2,cy-y*4+z/2,-z)
                        }
                    }
                    191 -> triangle(i)
                }
                i+=8
            }
        }
        glyph(0x50c0,137,339)
        glyph(0x5480,334,339)
        glyph(0x5b30,535,319)
        glyph(0x5e98,123,621)
        glyph(0x6548,301,605)
        glyph(0x6888,471,601)
        glyph(0x6bc8,629,623)
        glyph(0x7278,797,600)
        glyph(0x78f8,980,615)
        for(t in 0..1) for(j in 0..63) for(i in 0..63) {
            val pair=byte((100+t*5)*512+j*32+i/2)
            val index=if(i%2==0) pair shr 4 else pair and 15
            val rgb=word((104+t*5)*512+2*index)
            fun ch(n:Int)=((rgb shr n) and 31)*255/31
            if(t==0 || (index!=14 && index!=6 && (i!=33 || j<48))) out[(650+j)*1120+t*64+i]=-0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
        }
        return Bitmap.createBitmap(out,1120,720,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(3)
        for(i in -3..8) for(j in 0..6)
            c.drawBitmap(mark,Rect(0,650,64,714),RectF(180f*i,180f*j,180f*i+180,180f*j+180),p)
        val strip=PageStrip(c,p)
        strip.tile(mark,18f,176f,1204f,738f,Rect(0,0,1120,646))
        strip.tile(mark,699f,201f,431f,326f,Rect(64,654,128,709))
        strip.draw(620f)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(3)
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawCenteredImage(art.getValue(key),null,x,y-h/2,w,h,p)
        }
        for(i in -4..4) for(j in 0..3) tile("wood",620f+256*i,135f+j*270,256f,270f)
        // Lounge floor spans eight cells. Its central six are the checked carpet.
        for(i in -1..1) for(j in -1..1) tile("rug",620f+228*i,540f+228*j,228f,228f)
        fun x(v:Int)=620f+v*.294f
        fun y(v:Int)=540f+(v-755)*.294f
        tile("speaker",x(-60),y(-442),80f,140f)
        c.drawCircle(x(677),y(-220),62f,p)
        tile("disc",x(677),y(-220),116f,116f)
        val cx=x(values.getValue("catX"))
        val cy=y(values.getValue("catZ"))
        val rx=x(values.getValue("pestX"))
        val ry=y(values.getValue("pestZ"))
        val near=kotlin.math.abs(cx-rx)<125 && kotlin.math.abs(cy-ry)<116
        fun pin(key:String,x:Float,y:Float,shift:Float) {
            val center=x+shift
            p.color=0xff151126.toInt()
            if(near) {
                p.strokeWidth=7f
                c.drawLine(center,y,x,y,p)
                c.drawCircle(x,y,10f,p)
            }
            c.drawCircle(center,y,58f,p)
            p.color=if(key=="cat") 0xffdbff00.toInt() else 0xff66e8ff.toInt()
            c.drawCircle(center,y,52f,p)
            val size=if(key=="cat") 72f else 88f
            tile(key,center,y,size,size)
        }
        val shift=if(!near) 0f else if(cx<rx) 66f else -66f
        pin("cat",cx,cy,-shift)
        pin("pest",rx,ry,shift)
    }
}
