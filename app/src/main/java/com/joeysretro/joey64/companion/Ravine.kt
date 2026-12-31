package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect
import android.graphics.Path

@Suppress("UNUSED_PARAMETER")
internal object Ravine {
    private data class V(val x:Int,val y:Int,val z:Int,val light:Int)

    // The title is a 19 by 14 tile grid, a separately paletted subtitle
    // and individual display lists from the metallic menu alphabet.
    fun compose(mark:Bitmap):Bitmap {
        val raw=IntArray(608*512)
        mark.getPixels(raw,0,608,0,0,608,512)
        fun byte(i:Int)=raw[i] and 255
        fun word(i:Int)=256*byte(i)+byte(i+1)
        val out=IntArray(608*448)
        fun color(row:Int,index:Int):Int {
            val rgb=word(row*608+2*index)
            fun channel(n:Int)=((rgb shr n) and 31)*255/31
            return -0x1000000 or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        for(y in 0..447) for(x in 0..607) {
            val tile=y/32*19+x/32
            val rgb=color(480,byte(tile*1024+y%32*32+x%32))
            out[y*608+x]=-0x1000000 or (((rgb and 0xfefefe) ushr 1)+((rgb and 0xfcfcfc) ushr 2))
        }
        for(y in 0..47) for(x in 0..319) {
            val k=(y/24*5+x/64)*1536+y%24*64+x%64
            val index=byte(448*608+k/480*608+k%480)
            if(word(481*608+2*index) and 1!=0) out[(y+155)*608+x+234]=color(481,index)
        }
        val depth=IntArray(out.size){-1000}
        val cache=arrayOfNulls<V>(32)
        fun triangle(i:Int) {
            val a=cache[byte(i)/2]!!
            val b=cache[byte(i+1)/2]!!
            val c=cache[byte(i+2)/2]!!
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
                    val k=y*608+x
                    if(z<depth[k]) continue
                    depth[k]=z
                    val light=(a.light+u*(b.light-a.light)+w*(c.light-a.light)).toInt().coerceIn(52,250)
                    out[k]=-0x1000000 or (light*0x10101)
                }
        }
        fun model(offset:Int,center:Int) {
            var i=491*608+offset-0x9d10
            while(byte(i)!=223) {
                when(byte(i)) {
                    1 -> {
                        val start=482*608+word(i+6)-0x5a20
                        val n=word(i+1) shr 4
                        for(j in 0 until n) {
                            val k=start+j*16
                            val x=word(k).toShort().toInt()
                            val y=word(k+2).toShort().toInt()
                            val z=word(k+4).toShort().toInt()
                            val shine=152+byte(k+14).toByte()/2+byte(k+13).toByte()/2-byte(k+12).toByte()/3
                            cache[byte(i+3)/2-n+j]=V(center+x,85-y*3/2,z,shine)
                        }
                    }
                    5 -> triangle(i+1)
                    6 -> { triangle(i+1); triangle(i+5) }
                }
                i+=8
            }
        }
        model(0xa270,96)
        model(0xa480,146)
        model(0xa170,186)
        model(0x9ea0,226)
        model(0x9dd0,274)
        model(0x9dd0,365)
        model(0x9d10,413)
        model(0x9f50,463)
        model(0x9dd0,513)
        for(y in 0..146) for(x in 0..604) {
            val k=y*608+x
            if(depth[k]>-1000 && depth[k+1827]==-1000) out[k+1827]=0xff13121c.toInt()
        }
        val wide=IntArray(704*448)
        for(y in 0..447) {
            out.copyInto(wide,y*704+96,y*608,y*608+608)
            for(x in 0..95) {
                // Continue the cliff beside the wing with rock from below the light.
                val u=x*62/96
                val pixel=if(y in 217..342 && u>10) {
                    val blend=minOf(32,y-217,342-y,(u-10)*4)
                    val rock=out[(321+(y-217)*2/3)*608+u*2/3]
                    val base=out[y*608+if(y in 249..311) 10 else u]
                    fun mix(shift:Int)=((((rock ushr shift) and 255)*blend+
                        ((base ushr shift) and 255)*(32-blend))/32) shl shift
                    -0x1000000 or mix(0) or mix(8) or mix(16)
                } else out[y*608+u]
                wide[y*704+95-x]=pixel
            }
        }
        return Bitmap.createBitmap(wide,704,448,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(3)
        val half=(620f-c.clipBounds.left).coerceIn(620f,733f)
        c.drawBitmap(mark,Rect(96,0,704,448),RectF(620f-half,0f,620f+half,1080f),p)
        c.drawBitmap(mark,Rect(0,0,96,448),RectF(-340f,0f,620f-half,1080f),p)
        c.save()
        c.scale(-1f,1f,620f,0f)
        c.drawBitmap(mark,Rect(650,0,704,448),RectF(-340f,0f,620f-half,1080f),p)
        c.restore()
    }

    private var source:Bitmap?=null
    private lateinit var atlas:Bitmap

    @Synchronized
    private fun cockpit(art:Map<String,Bitmap>):Bitmap {
        val numbers=art.getValue("numbers")
        if(source!==numbers) {
            val pixels=IntArray(100*80)
            for(i in 0..3) art.getValue("face$i").getPixels(pixels,i%2*32+i/2*3200,100,0,0,32,32)
            for(n in 0..9) {
                val x=when(n) { 0 -> 40; in 1..4 -> (8-n)*8; else -> (n-5)*8 }
                numbers.getPixels(pixels,6401+10*n,100,x,if(n in 1..4) 0 else 16,8,16)
            }
            atlas=Bitmap.createBitmap(pixels,100,80,Bitmap.Config.ARGB_8888)
            source=numbers
        }
        return atlas
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(3)
        fun image(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        for(i in 0..2) image("wall"+i*3,-340f,360f*i,1920f,360f)
        p.color=0x9909060d.toInt()
        c.drawRect(-340f,0f,1580f,1080f,p)
        c.save()
        c.translate(58f,0f)
        p.color=0xff1a2022.toInt()
        c.drawRect(54f,94f,498f,538f,p)
        p.color=0xff4fc884.toInt()
        c.drawRect(62f,102f,490f,530f,p)
        val sheet=cockpit(art)
        c.drawBitmap(sheet,Rect(0,0,64,64),RectF(68f,108f,484f,524f),p)
        c.translate(50f,0f)
        val level=values.getValue("shield")
        image("case",538f,86f,640f,480f)
        image("craft",618f,166f,320f,320f)
        val path=Path()
        path.moveTo(778f,326f)
        for(i in 0..level) {
            val a=Math.toRadians(18.0+i*3.02)
            path.lineTo(778f+350*kotlin.math.cos(a).toFloat(),326f+350*kotlin.math.sin(a).toFloat())
        }
        path.close()
        c.save()
        c.clipPath(path)
        image("arc",PageInk.start(art.getValue("arc"),778f,480f),86f,480f,480f)
        c.restore()
        c.restore()
        image("pct",200f,616f,840f,378f)
        val digits=level.toString()
        val strip=PageStrip(c,p)
        for((i,d) in digits.withIndex()) {
            val x=(d-'0')*10
            strip.tile(sheet,i*142f,668f,176f,266f,Rect(x,64,x+10,80))
        }
        // Leave the painted percent sign at the right of the plate clear.
        strip.draw(588f)
    }
}
