package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import kotlin.math.*

/** Decode a static title on the cartridge worker. No graphics context or frame reads. */
internal class TitlePixels(val width: Int, val height: Int) {
    init { require(width in 1..2400 && height in 1..2400) }
    val pixels = IntArray(width * height)

    companion object {
        private data class Vertex(val x:Int, val y:Int, val z:Int, val u:Int, val v:Int, val rgb:Int)
        private data class Face(val a:Vertex, val b:Vertex, val c:Vertex, val texture:Int)

        /** Front view of an unlit segmented display list with 32x32 RGBA16 textures. */
        fun model(src: ByteBuffer, start: Int): TitlePixels {
            val vertices = arrayOfNulls<Vertex>(16)
            val faces = ArrayList<Face>()
            var texture = -1
            var textured = false
            var lighting = false
            var budget = 8192
            fun run(address: Int, depth: Int) {
                require(depth <= 8)
                var pos = address
                while (true) {
                    require(--budget >= 0 && pos in 0..src.limit()-8)
                    val cmd = src.getInt(pos)
                    val arg = src.getInt(pos+4)
                    pos += 8
                    val offset = arg and 0xffffff
                    when (cmd ushr 24) {
                        0xb8 -> return
                        6 -> {
                            require(arg ushr 24 == 7)
                            run(offset, depth+1)
                            if (cmd and 0xff0000 != 0) return
                        }
                        4 -> {
                            val first = (cmd ushr 16) and 15
                            for (i in 0..((cmd ushr 20) and 15)) {
                                val p = offset + i*16
                                fun word(j:Int) = src.getShort(p+j).toInt()
                                vertices[first+i] = Vertex(word(0),word(2),word(4),word(8),word(10),src.getInt(p+12) ushr 8)
                            }
                        }
                        0xfd -> texture = offset
                        0xbb -> textured = cmd and 1 != 0
                        0xb7 -> if (arg and 0x20000 != 0) lighting = true
                        0xb6 -> if (arg and 0x20000 != 0) lighting = false
                        0xbf -> {
                            require(!lighting)
                            fun v(shift:Int) = requireNotNull(vertices[((arg ushr shift) and 255)/10])
                            val face = Face(v(16),v(8),v(0),if (textured) texture else -1)
                            // The black geometry is a separate backdrop.
                            if ((face.a.rgb or face.b.rgb or face.c.rgb) != 0) faces.add(face)
                        }
                        0xe6,0xe7,0xe8,0xf2,0xf3,0xf5,0xfc -> Unit
                        else -> error("Unsupported display command")
                    }
                }
            }
            run(start, 0)
            val points = faces.flatMap { listOf(it.a,it.b,it.c) }
            val left = points.minOf { it.x }
            val top = points.maxOf { it.y }
            val scale = 1879.0/(points.maxOf { it.x }-left)
            val out = TitlePixels(1880, ceil((top-points.minOf { it.y })*scale).toInt()+1)
            val depth = FloatArray(out.pixels.size) { Float.NEGATIVE_INFINITY }
            var remaining = 24000000L
            for ((a,b,c,tex) in faces) {
                val ax=(a.x-left)*scale; val ay=(top-a.y)*scale
                val bx=(b.x-left)*scale; val by=(top-b.y)*scale
                val cx=(c.x-left)*scale; val cy=(top-c.y)*scale
                val det=(by-cy)*(ax-cx)+(cx-bx)*(ay-cy)
                if (abs(det)<1e-6) continue
                val xs=ceil(minOf(ax,bx,cx)).toInt()..maxOf(ax,bx,cx).toInt()
                val ys=ceil(minOf(ay,by,cy)).toInt()..maxOf(ay,by,cy).toInt()
                remaining -= xs.count()*ys.count()
                require(remaining>=0)
                for (y in ys) for (x in xs) {
                    val i=y*out.width+x
                    val u=((by-cy)*(x-cx)+(cx-bx)*(y-cy))/det
                    val v=((cy-ay)*(x-cx)+(ax-cx)*(y-cy))/det
                    val w=1-u-v
                    if (minOf(u,v,w) < -1e-6) continue
                    val z=(a.z*u+b.z*v+c.z*w).toFloat()
                    if (z<=depth[i]) continue
                    depth[i]=z
                    val color=if (tex<0) 0xffff else {
                        val tx=((a.u*u+b.u*v+c.u*w)/32).toInt() and 31
                        val ty=((a.v*u+b.v*v+c.v*w)/32).toInt() and 31
                        src.getShort(tex+2*(ty*32+tx)).toInt()
                    }
                    fun channel(s:Int,t:Int):Int {
                        val value=((a.rgb ushr s) and 255)*u+((b.rgb ushr s) and 255)*v+((c.rgb ushr s) and 255)*w
                        return (value*((color ushr t) and 31)/31).roundToInt()
                    }
                    out.pixels[i]=0xff000000.toInt() or (channel(16,11) shl 16) or (channel(8,6) shl 8) or channel(0,1)
                }
            }
            return out
        }

        /** Nine I4 tiles, repeating I8 noise, the RGBA32 emblem and two I8 captions. */
        fun emblem(src:ByteBuffer, base:Int, mask:Int, noise:Int, upper:Int, lower:Int):TitlePixels {
            val out=TitlePixels(192,192)
            fun byte(i:Int)=src.get(i).toInt() and 255
            fun over(x:Int,y:Int,r:Int,g:Int,b:Int,a:Int) {
                val index=y*out.width+x
                val old=out.pixels[index]
                val back=((old ushr 24)*(255-a)+127)/255
                val alpha=a+back
                if (alpha==0) return
                fun channel(value:Int,shift:Int)=((value*a+((old ushr shift) and 255)*back)/alpha) shl shift
                out.pixels[index]=(alpha shl 24) or channel(r,16) or channel(g,8) or channel(b,0)
            }
            for (y in 0 until 192) for (x in 0 until 192) {
                val block=(y/64)*3+x/64
                val pair=byte(mask+block*2048+(y%64)*32+(x%64)/2)
                val intensity=(if (x%2==0) pair ushr 4 else pair and 15)*17
                val pattern=byte(noise+(y%64)/2*32+(x%64)/2)
                val alpha=(intensity+(pattern-255)/2).coerceIn(0,255)
                val blue=(intensity+(pattern-170)/2).coerceIn(0,255)
                over(x,y,255,100+155*alpha/255,170*blue/255,alpha)
            }
            for (y in 0 until 160) for (x in 0 until 160) {
                val p=base+4*(160*y+x)
                over(x+16,y+20,byte(p),byte(p+1),byte(p+2),byte(p+3))
            }
            fun strip(pos:Int,width:Int,left:Int,top:Int) {
                for (shadow in 1 downTo 0) for (y in 0..7) for (x in 0 until width) {
                    val a=byte(pos+y*width+x)
                    val shade=100-100*a/255
                    if (shadow==1) over(left+x+1,top+y+1,shade,0,shade,a)
                    else over(left+x,top+y,200-shade,200-shade,150-shade,a)
                }
            }
            strip(upper,72,89,72)
            strip(lower,96,87,126)
            return out
        }
    }
}
