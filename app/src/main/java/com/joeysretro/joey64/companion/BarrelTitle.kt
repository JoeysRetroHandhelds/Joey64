package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.util.zip.Inflater
import kotlin.math.*

/** Two moments from the cartridge opening. Only the stationary backdrop is used from the first. */
internal object BarrelTitle {
    const val WIDTH = 1152
    const val HEIGHT = 304

    fun backdrop(rom:ByteBuffer):IntArray {
        val source = rom.duplicate()
        source.position(0x2a4d50)
        source.limit(0x2bf2d0)
        require(source.short.toInt() == 440 && source.short.toInt() == 299)
        source.int
        val pixels = IntArray(440*299)
        var i = 0
        while (source.hasRemaining()) {
            val count = source.get().toInt() and 255
            val value = source.get().toInt() and 255
            require(i+count <= pixels.size)
            repeat(count) {
                val x = i%440
                val y = i/440
                // The display list changes the intensity on each line. The open center has its own light.
                val aperture = (x-264)*(x-264) + (y-163)*(y-163) < 59*59
                val light = if (aperture) ((y-106)/114f).coerceIn(0f,1f)*.61f+.035f else y/299f*.61f
                val gray = (value*light).roundToInt()
                pixels[i++] = -0x1000000 or (gray*0x10101)
            }
        }
        require(i == pixels.size)
        return pixels
    }

    private fun bank(rom:ByteBuffer,at:Int,length:Int,size:Int):ByteBuffer {
        val input = rom.duplicate()
        input.position(at)
        input.limit(at+length)
        require(input.short.toInt()==0x1172)
        val inflater = Inflater(true)
        try {
            val data = ByteArray(size+1)
            inflater.setInput(ByteArray(input.remaining()).also { input.get(it) })
            var n = 0
            while (!inflater.finished()) {
                val count = inflater.inflate(data,n,data.size-n)
                require(count>0 && n+count<=size)
                n += count
            }
            require(n == size)
            return ByteBuffer.wrap(data,0,size)
        } finally {
            inflater.end()
        }
    }

    private data class Point(val x:Float,val y:Float,val s:Float,val t:Float,val light:Float)

    /** Front view, with the model's normal-generated coordinates and the opening scene's directional light. */
    fun emblem(rom:ByteBuffer):IntArray {
        val model = bank(rom,0x7e1230,3753,11248)
        val lights = bank(rom,0x21990,71760,247120)
        val base = 0x9be0
        val ambient = lights.get(base).toInt() and 255
        val power = lights.get(base+8).toInt() and 255
        val reflection = IntArray(1024) { model.getShort(0x68+2*it).toInt() and 65535 }
        val w = WIDTH*2
        val h = HEIGHT*2
        val pixels = IntArray(w*h)
        fun vertex(at:Int):Point {
            val nx = model.get(at+12).toInt()
            val ny = model.get(at+13).toInt()
            val nz = model.get(at+14).toInt()
            val dot = nx*lights.get(base+16)+ny*lights.get(base+17)+nz*lights.get(base+18)
            val light = min(255f,ambient+power*max(0,dot)/16384f)/255f
            return Point(WIDTH+model.getShort(at)*.828f,HEIGHT-model.getShort(at+2)*.828f,
                15.5f+nx/8f,15.5f+ny/8f,light)
        }
        fun gold(s:Float,t:Float,light:Float):Int {
            val x=s.coerceIn(0f,30.999f)
            val y=t.coerceIn(0f,30.999f)
            val i=y.toInt()*32+x.toInt()
            val fx=x-x.toInt()
            val fy=y-y.toInt()
            fun channel(shift:Int):Int {
                fun tap(k:Int)=(reflection[k] ushr shift) and 31
                val a=tap(i)*(1-fx)+tap(i+1)*fx
                val b=tap(i+32)*(1-fx)+tap(i+33)*fx
                return (((1-fy)*a+fy*b)*light*(255f/31)).roundToInt().coerceIn(0,255)
            }
            return -0x1000000 or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        fun triangle(a:Point,b:Point,c:Point,red:Boolean) {
            val d=(b.y-c.y)*(a.x-c.x)+(c.x-b.x)*(a.y-c.y)
            if (abs(d)<.001f) return
            val left=max(0,minOf(a.x,b.x,c.x).toInt())
            val right=min(w-1,maxOf(a.x,b.x,c.x).toInt())
            val top=max(0,minOf(a.y,b.y,c.y).toInt())
            val bottom=min(h-1,maxOf(a.y,b.y,c.y).toInt())
            for (y in top..bottom) for (x in left..right) {
                val dx=x+.5f-c.x
                val dy=y+.5f-c.y
                val u=((b.y-c.y)*dx+(c.x-b.x)*dy)/d
                val v=((c.y-a.y)*dx+(a.x-c.x)*dy)/d
                val z=1f-u-v
                if (minOf(u,v,z)<-.0001f) continue
                pixels[y*w+x] = if (red) 0xffff0000.toInt() else gold(
                    u*a.s+v*b.s+z*c.s,u*a.t+v*b.t+z*c.t,u*a.light+v*b.light+z*c.light)
            }
        }
        model.position(10168)
        var points=emptyList<Point>()
        var red=false
        var faces=0
        while (model.remaining()>=8) {
            val cmd=model.int
            val arg=model.int
            when (cmd ushr 24) {
                0xb8 -> break
                0xbb -> red=true
                4 -> {
                    val start=arg and 0xffffff
                    val n=(cmd and 65535)/16
                    require(n in 1..16 && start+n*16<=model.limit())
                    points=List(n) { vertex(start+16*it) }
                }
                0xb1,0xbf -> {
                    val single=cmd ushr 24==0xbf
                    for (i in 0 until (if (single) 1 else 4)) {
                        val a=if (single) ((arg ushr 16) and 255)/10 else (arg ushr (8*i)) and 15
                        val b=if (single) ((arg ushr 8) and 255)/10 else (arg ushr (8*i+4)) and 15
                        val c=if (single) (arg and 255)/10 else (cmd ushr (4*i)) and 15
                        if (a==b || b==c || a==c) continue
                        triangle(points[a],points[b],points[c],red)
                        faces++
                    }
                }
            }
        }
        require(faces==339 && red)
        return finish(pixels,w)
    }

    /** Two samples per axis, then a soft ink shadow behind the mark. */
    private fun finish(pixels:IntArray,w:Int):IntArray {
        val mark=IntArray(WIDTH*HEIGHT)
        val mask=IntArray(mark.size)
        val temp=IntArray(mark.size)
        for (i in mark.indices) {
            val start=(i/WIDTH*w+i%WIDTH)*2
            var r=0; var g=0; var b=0; var n=0
            for (j in 0..3) {
                val color=pixels[start+(j/2)*w+j%2]
                if (color==0) continue
                r+=color ushr 16 and 255
                g+=color ushr 8 and 255
                b+=color and 255
                n++
            }
            if (n==0) continue
            mask[i]=n*255/4
            mark[i]=(mask[i] shl 24) or (r/n shl 16) or (g/n shl 8) or (b/n)
        }
        fun blur(src:IntArray,dest:IntArray,lines:Int,length:Int,step:Int,offset:Int) {
            for (line in 0 until lines) {
                val start=line*offset
                var sum=0
                for (k in -10 until length) {
                    if (k+10<length) sum+=src[start+(k+10)*step]
                    if (k>=11) sum-=src[start+(k-11)*step]
                    if (k>=0) dest[start+k*step]=sum/21
                }
            }
        }
        repeat(3) {
            blur(mask,temp,HEIGHT,WIDTH,1,WIDTH)
            blur(temp,mask,WIDTH,HEIGHT,WIDTH,1)
        }
        for (i in mark.indices) {
            val a=mark[i] ushr 24
            val alpha=a+(255-a)*min(242,mask[i]*3)/255
            if (alpha==0 || a==255) continue
            fun channel(shift:Int)=((mark[i] ushr shift) and 255)*a/alpha
            mark[i]=(alpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
        return mark
    }
}
