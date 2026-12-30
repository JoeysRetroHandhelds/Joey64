package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import java.nio.ByteBuffer
import kotlin.math.*

internal object RacingVisor {
    private class Vertex(data:ByteBuffer,p:Int) {
        val x=690f+2.9f*data.getShort(p)+.11f*data.getShort(p+4)
        val y=405f-2.9f*data.getShort(p+2)-.07f*data.getShort(p+4)
        val z= -data.getShort(p+4).toInt()
        val light=.42f+.69f*abs(data.get(p+14).toInt())/127f+.16f*data.get(p+13)/127f
    }

    // The wordmark is a lit model in the moving intro. Draw its two materials head on.
    fun logo(data:ByteBuffer):Bitmap {
        val width=1380
        val height=810
        val pixels=IntArray(width*height)
        val depth=FloatArray(pixels.size) { -1000f }
        val vertices=arrayOfNulls<Vertex>(32)
        var color=0
        fun triangle(t:Int) {
            fun point(i:Int)=vertices[(data.get(t+i).toInt() and 255)/2]!!
            val a=point(0)
            val b=point(1)
            val c=point(2)
            val det=(b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x)
            if (abs(det)<.001f) return
            for (y in max(0,minOf(a.y,b.y,c.y).toInt())..min(height-1,maxOf(a.y,b.y,c.y).toInt()))
                for (x in max(0,minOf(a.x,b.x,c.x).toInt())..min(width-1,maxOf(a.x,b.x,c.x).toInt())) {
                    val dx=x+.5f-a.x
                    val dy=y+.5f-a.y
                    val j=(dx*(c.y-a.y)-dy*(c.x-a.x))/det
                    val k=(dy*(b.x-a.x)-dx*(b.y-a.y))/det
                    val i=1-j-k
                    if (minOf(i,j,k)<-.0001f) continue
                    val n=y*width+x
                    val z=i*a.z+j*b.z+k*c.z
                    if (z<depth[n]) continue
                    depth[n]=z
                    val light=i*a.light+j*b.light+k*c.light
                    fun channel(shift:Int)=(((color ushr shift) and 255)*light).roundToInt().coerceIn(0,255)
                    pixels[n]=0xff000000.toInt() or (channel(24) shl 16) or (channel(16) shl 8) or channel(8)
                }
        }
        for (p in 0x26348 until 0x26e30 step 8) {
            val cmd=data.getInt(p)
            when (cmd ushr 24) {
                4 -> {
                    val address=data.getInt(p+4) and 0xffffff
                    val count=((cmd and 1023)+1)/16
                    repeat(count) { vertices[it]=Vertex(data,address+it*16) }
                }
                0xfa -> color=data.getInt(p+4)
                0xb1 -> { triangle(p+1); triangle(p+5) }
                0xbf -> triangle(p+5)
                0xb8 -> break
            }
        }
        return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
    }

    private class Visor(val c:Canvas,val art:Map<String,Bitmap>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        fun ink(rgb:Int):Paint {
            p.color=rgb or -0x1000000
            return p
        }

        fun poly(rgb:Int,vararg v:Int) {
            val path=Path()
            path.moveTo(v[0].toFloat(),v[1].toFloat())
            for (i in 2 until v.size step 2) path.lineTo(v[i].toFloat(),v[i+1].toFloat())
            path.close()
            c.drawPath(path,ink(rgb))
        }

        fun glass(title:Boolean) {
            val top=if(title) 0xff020f28 else 0xff13274a
            val base=if(title) 0xff412036 else 0xff0d101f
            p.shader=LinearGradient(0f,20f,0f,760f,top.toInt(),base.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(-340f,0f,1580f,1080f,ink(0xffffff))
            p.shader=null
            for (s in intArrayOf(-1,1)) {
                fun side(color:Int,vararg v:Int) {
                    for(i in v.indices step 2) v[i]=620+s*v[i]
                    poly(color,*v)
                }
                if (title) {
                    side(0x15182b,0,821,340,709,447,758,715,606,960,650,960,1080,0,1080)
                    side(0x0e1024,0,824,960,729,960,1080,0,1080)
                    side(0x242642,0,815,122,815,960,928,960,1080,0,1080)
                    side(0xf04912,103,815,122,815,960,928,960,976)
                    side(0x22ccff,140,811,960,869,960,897)
                }
                side(0x080f1a,0,0,960,0,960,1080,0,1080,0,940,390,940,590,811,670,452,600,206,485,132,0,66)
                side(0x344459,0,0,960,0,960,1080,0,1080,0,965,418,965,622,817,704,443,631,189,501,107,0,46)
                side(0x101929,0,0,960,0,960,1080,0,1080,0,1000,437,1000,653,838,741,443,666,166,515,76,0,15)
                if (!title) side(0x1bcfea,340,913,540,812,593,705,558,828)
                side(0x65f1ff,70,68,470,122,582,192,469,139)
                for (i in 0..5) {
                    val x=808+i*26
                    side(0x28374b,x,160,x+14,160,x-75,900,x-89,900)
                }
                for (i in 0..3) {
                    val x=45+i*88
                    side(0x4b6179,x,1020,x+72,1020,x+50,1045,x-22,1045)
                }
            }
        }

        fun sprite(key:String,x:Int,y:Int,h:Int,strip:PageStrip?=null) {
            val src=art.getValue(key)
            val image=art["@padded/"+key] ?: src
            val scale=h*.5f/src.height
            val w=image.width*scale
            val half=image.height*scale
            if (strip != null) strip.tile(image,x-w,y-half,2*w,2*half)
            else c.drawCenteredImage(image,null,x.toFloat(),y-half,2*w,2*half,ink(0xffffff))
        }

        fun shield(level:Int) {
            for (i in 0..31) {
                val angle=(i-16)*.063+.0055
                val path=Path()
                fun point(r:Int,a:Double,move:Boolean=false) {
                    val x=620f+r*sin(a).toFloat()
                    val y=702f-r*cos(a).toFloat()
                    if(move) path.moveTo(x,y) else path.lineTo(x,y)
                }
                point(497,angle,true)
                point(561,angle)
                point(561,angle+.052)
                point(497,angle+.052)
                path.close()
                val lit=when(i) {
                    in 0..3 -> 0xff4654
                    in 4..9 -> 0xffbf46
                    else -> 0x7bef54
                }
                c.drawPath(path,ink(if (i<level) lit else 0x415273))
            }
            sprite("shield",620,305,112)
        }

        fun boost(x:Int,on:Boolean) {
            for ((r,color) in listOf(100 to 0x040915,94 to 0x45566d,88 to 0x091324,77 to if(on) 0xff5d29 else 0x24324c,69 to 0x111b32)) {
                c.drawOval((x-r).toFloat(),757f-r,(x+r).toFloat(),757f+r,ink(color))
            }
            if (on) {
                sprite("fan",x,757,118)
                sprite("N",x,757,118)
            }
        }
    }

    fun background(c:Canvas,art:Map<String,Bitmap>) = with(Visor(c,art)) {
        glass(true)
        sprite("tm",1096,225,56)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) = with(Visor(c,art)) {
        glass(false)
        shield(values.getValue("shield"))
        val rank=values.getValue("rank")
        val suffix="ord"+rank
        val width=art.getValue(suffix).width*10
        val strip=PageStrip(c,Paint(Paint.FILTER_BITMAP_FLAG))
        sprite(rank.toString(),532,502,244,strip)
        sprite(suffix,606+width/2,540,120,strip)
        strip.draw(620f)
        for (i in 0..2) boost(348+i*272,i<values.getValue("nitro"))
    }
}
