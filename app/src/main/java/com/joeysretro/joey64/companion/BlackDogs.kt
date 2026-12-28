package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object BlackDogs {
    private fun block(rom:ByteBuffer,start:Int):ByteBuffer {
        require(rom.getInt(start)==0x59617930)
        val n=rom.getInt(start+4)
        require(n in 1..81920)
        val result=ByteArray(n)
        var links=start+rom.getInt(start+8)
        var bytes=start+rom.getInt(start+12)
        var index=0
        var pattern=0
        var control=start+16
        var pos=0
        while(pos<n) {
            if(index==0) {
                pattern=rom.getInt(control)
                control+=4
                index=32
            }
            if(pattern ushr (--index) and 1!=0)result[pos++]=rom.get(bytes++)
            else {
                val link=rom.getShort(links).toInt() and 65535
                links+=2
                val back=1+(link and 4095)
                val count=if(link<4096)18+(rom.get(bytes++).toInt() and 255) else 2+(link ushr 12)
                require(back<=pos && count<=n-pos)
                repeat(count) {
                    result[pos]=result[pos-back]
                    pos++
                }
            }
        }
        return ByteBuffer.wrap(result)
    }
    private fun rgb(v:Int):Int {
        fun channel(s:Int)=(v shr s and 31)*255/31
        return -0x1000000 or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
    }

    // Project the opening display lists once, including the separate subtitle mesh.
    private class Point(val x:Float,val y:Float,val depth:Float,val u:Float,val v:Float,val light:Float)
    private fun letters(rom:ByteBuffer):Bitmap {
        val width=1240
        val height=440
        val pixels=IntArray(width*height)
        val z=FloatArray(pixels.size) { Float.MAX_VALUE }
        val blocks=intArrayOf(0xa14d60,0xa1f1ee,0xa1e6e4,0xa23bf0,0xa245d8,0xa217da,
            0xa20208,0xa24fc0,0xa22c28,0xa2214a,0xa20d32)
        val shift=floatArrayOf(0f,-281.3f,-215.3f,-159.1f,-91.2f,-27.2f,31f,91.2f,153.3f,223.1f,287.1f)
        for(i in blocks.indices) {
            val mesh=block(rom,blocks[i])
            val palette=mesh.getInt(20) and 65535
            val texture=mesh.getInt(68) and 65535
            val side=if(i==0)32 else 64
            val points=arrayOfNulls<Point>(32)
            fun vertex(at:Int):Point {
                val x=mesh.getShort(at)*.19f+shift[i]
                val y=mesh.getShort(at+2)*.19f+(if(i==0)-500f else -496f)
                val h=mesh.getShort(at+4)*.19f+400
                val depth=h*.6428f-y*.766f
                val light=((if(i==0).14f else .24f)+mesh.get(at+13)*.006f+mesh.get(at+14)*.002f).coerceIn(.17f,1.2f)
                return Point(620f+x*1000/depth,148f-(y*1.37845f+h*1.64278f)*505/depth,depth,
                    mesh.getShort(at+8)/64f,mesh.getShort(at+10)/64f,light)
            }
            fun paint(a:Point,b:Point,c:Point) {
                val ax=a.x-c.x
                val ay=a.y-c.y
                val bx=b.x-c.x
                val by=b.y-c.y
                val det=ax*by-bx*ay
                if(kotlin.math.abs(det)<.001f)return
                val left=maxOf(0,minOf(a.x,b.x,c.x).toInt())
                val right=minOf(width-1,maxOf(a.x,b.x,c.x).toInt())
                val top=maxOf(0,minOf(a.y,b.y,c.y).toInt())
                val bottom=minOf(height-1,maxOf(a.y,b.y,c.y).toInt())
                for(y in top..bottom)for(x in left..right) {
                    val dx=x+.5f-c.x
                    val dy=y+.5f-c.y
                    val s=(dx*by-bx*dy)/det
                    val t=(ax*dy-ay*dx)/det
                    val r=1f-s-t
                    if(minOf(s,t,r)<-.00001f)continue
                    val d=s*a.depth+t*b.depth+r*c.depth+(if(i==0)24f else 0f)
                    val at=y*width+x
                    if(z[at]<=d)continue
                    z[at]=d
                    val u=(s*a.u+t*b.u+r*c.u).toInt() and (side-1)
                    val v=(s*a.v+t*b.v+r*c.v).toInt() and (side-1)
                    val idx=(mesh.get(texture+(v*side+u)/2).toInt() shr (4-u%2*4)) and 15
                    val color=rgb(mesh.getShort(palette+2*idx).toInt())
                    val l=a.light*s+b.light*t+c.light*r
                    fun shade(k:Int)=((color shr k and 255)*l).toInt().coerceIn(0,255)
                    pixels[at]=-0x1000000 or (shade(16) shl 16) or (shade(8) shl 8) or shade(0)
                }
            }
            for(at in 0 until palette step 8) {
                val cmd=mesh.getInt(at)
                when(cmd ushr 24) {
                    1 -> {
                        val n=cmd shr 12 and 255
                        val base=(cmd and 255)/2-n
                        val start=mesh.getInt(at+4) and 65535
                        for(j in 0 until n)points[base+j]=vertex(start+j*16)
                    }
                    5 -> paint(points[cmd shr 17 and 127]!!,points[cmd shr 9 and 127]!!,points[cmd shr 1 and 127]!!)
                    223 -> break
                }
            }
        }
        return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
    }

    fun art(source:ByteBuffer,title:Boolean):Map<String,Bitmap> {
        val rom=source.duplicate().order(ByteOrder.BIG_ENDIAN)
        val halves=arrayOf(block(rom,0xa16e90),block(rom,0xa1bc56))
        // Repeat only the outer star strips on wider panels, outside the subtitle.
        val sky=IntArray(480*240) { i ->
            val column=i%480-80
            val x=when {
                column<0 -> (-column-1)%16
                column>=320 -> 319-(column-320)%16
                else -> column
            }
            val y=i/480
            val tile=y%128/32*5+x/64
            rgb(halves[y/128].getShort(tile*4096+y%32*128+x%64*2).toInt())
        }
        val badge=letters(rom)
        val result=mutableMapOf("planet" to Bitmap.createBitmap(sky,480,240,Bitmap.Config.ARGB_8888),"badge" to badge)
        if(title) {
            result["logo"]=badge
            return result
        }
        fun gauge(start:Int,palette:Int,w:Int,h:Int):Bitmap {
            val data=block(rom,start)
            val pixels=IntArray((w+2)*(h+2))
            for(i in 0 until w*h) {
                val v=(data.get(i/2).toInt() shr (4-i%2*4)) and 15
                if(v!=0)pixels[(i/w+1)*(w+2)+i%w+1]=if(palette==0)(v*17 shl 24) or 0xff00 else rgb(rom.getShort(palette+2*v).toInt())
            }
            val out=IntArray(pixels.size*16) { i -> pixels[i/((w+2)*16)*(w+2)+i/4%(w+2)] }
            return Bitmap.createBitmap(out,(w+2)*4,(h+2)*4,Bitmap.Config.ARGB_8888)
        }
        result["frame"]=gauge(0xab1dc2,0,64,24)
        result["blue"]=gauge(0xab1e7c,0x1cc4b8,48,16)
        result["green"]=gauge(0xab1eda,0x1cc4d8,48,16)
        return result
    }
    private fun scene(c:Canvas,art:Map<String,Bitmap>,p:Paint,y:Float) {
        val w=if(y<500f)720f else 656f
        p.color=-0x1000000
        c.drawRect(-341f,0f,1581f,1080f,p)
        c.drawBitmap(art.getValue("planet"),null,RectF(620-w*1.5f,540-w*.75f,620+w*1.5f,540+w*.75f),p)
        c.drawBitmap(art.getValue("badge"),null,RectF(0f,y-220,1240f,y+220),p)
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        scene(c,art,p,263f)
        p.color=-0x1000000
        c.drawRect(-341f,481f,1581f,1080f,p)
        fun stamp(key:String,x:Int,y:Int) {
            val b=art.getValue(key)
            val l=50f+(x-1)*20
            val t=540f+(y-1)*20
            c.drawBitmap(b,null,RectF(l,t,l+b.width*5,t+b.height*5),p)
        }
        stamp("frame",0,0)
        fun meter(key:String,x:Int,y:Int) {
            val ratio=Float.fromBits(values.getValue(key))
            c.save()
            c.clipRect(0f,480f,50f+x*20+(ratio*96).toInt()*10,1080f)
            stamp(key,x,y)
            c.restore()
        }
        meter("blue",2,3)
        meter("green",6,12)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        scene(c,art,Paint(Paint.FILTER_BITMAP_FLAG),592f)
    }
}
