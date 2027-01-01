package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import kotlin.math.*

/** Decode a static title on the cartridge worker. No graphics context or frame reads. */
internal class TitlePixels(val width: Int, val height: Int) {
    init { require(width in 1..2400 && height in 1..2400) }
    val pixels = IntArray(width * height)

    companion object {
        private data class Vertex(val x:Int, val y:Int, val z:Int, val u:Int, val v:Int, val rgb:Int)
        /** A 32x32 RGBA16 picture at [at], or one of palette numbers [w] wide when it has a [palette]. */
        private data class Texture(val at:Int, val palette:Int=-1, val w:Int=32)
        private data class Face(val a:Vertex, val b:Vertex, val c:Vertex, val texture:Texture?)

        /** Front view of a segmented display list with 32x32 RGBA16 textures. The [newer] kind may also have parts lit by
         * one lamp and textures with a palette. */
        fun model(src: ByteBuffer, start: Int, code: DrawCode = DrawCode(0)): TitlePixels {
            val newer = code.newer
            val vertices = arrayOfNulls<Vertex>(code.slots)
            val faces = ArrayList<Face>()
            var texture = -1
            var numbered = false
            var palette = -1
            var wide = 32
            var lamp = -1
            var ambient = -1
            var textured = false
            var lighting = false
            var budget = 8192
            /** The colour of a lit corner, whose colour bytes are the way it faces. */
            fun shade(p: Int): Int {
                require(lamp >= 0 && ambient >= 0)
                var dot = 0.0
                var facing = 0.0
                var aim = 0.0
                for (i in 0..2) {
                    val n = src.get(p + 12 + i).toDouble()
                    val l = src.get(lamp + 8 + i).toDouble()
                    dot += n * l; facing += n * n; aim += l * l
                }
                val light = max(0.0, dot / max(1.0, sqrt(facing * aim)))
                fun channel(i: Int) = min(255.0, (src.get(ambient + i).toInt() and 255) +
                    light * (src.get(lamp + i).toInt() and 255)).toInt()
                return (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
            }
            fun run(address: Int, depth: Int) {
                require(depth <= 8)
                var pos = address
                while (true) {
                    require(--budget >= 0 && pos in 0..src.limit()-8)
                    val word = code.read(src.getInt(pos), src.getInt(pos+4))
                    val cmd = (word ushr 32).toInt()
                    val arg = word.toInt()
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
                            val first = code.first(cmd)
                            for (i in 0 until code.count(cmd)) {
                                val p = offset + i*16
                                fun word(j:Int) = src.getShort(p+j).toInt()
                                vertices[first+i] = Vertex(word(0),word(2),word(4),word(8),word(10),
                                    if (newer && lighting) shade(p) else src.getInt(p+12) ushr 8)
                            }
                        }
                        0xfd -> { texture = offset; numbered = (cmd ushr 21 and 7) == 2 }
                        0xf0 -> { require(newer); palette = texture }
                        0xf2 -> wide = (arg ushr 12 and 0xfff)/4 + 1
                        3 -> {
                            require(newer)
                            when (cmd ushr 16 and 255) { 0x86 -> lamp = offset; 0x88 -> ambient = offset }
                        }
                        0xb9,0xba,0xbc,0xf8 -> require(newer)
                        0xbb -> textured = cmd and 1 != 0
                        DrawCode.MODES -> {
                            if (cmd and 0x20000 != 0) lighting = false
                            if (arg and 0x20000 != 0) lighting = true
                        }
                        0xb7 -> if (arg and 0x20000 != 0) lighting = true
                        0xb6 -> if (arg and 0x20000 != 0) lighting = false
                        0xbf,0xb1 -> {
                            require(newer || !lighting)
                            val corners = requireNotNull(code.faces(cmd,arg))
                            val picture = if (!textured) null else if (numbered) Texture(texture,palette,wide) else Texture(texture)
                            for (i in corners.indices step 3) {
                                fun v(j:Int) = requireNotNull(vertices[corners[i+j]])
                                val face = Face(v(0),v(1),v(2),picture)
                                // The black geometry is a separate backdrop.
                                if ((face.a.rgb or face.b.rgb or face.c.rgb) != 0) faces.add(face)
                            }
                        }
                        0xe6,0xe7,0xe8,0xf3,0xf5,0xfc -> Unit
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
            var remaining = if (newer) 80000000L else 24000000L
            for ((a,b,c,tex) in faces) {
                val ax=(a.x-left)*scale; val ay=(top-a.y)*scale
                val bx=(b.x-left)*scale; val by=(top-b.y)*scale
                val cx=(c.x-left)*scale; val cy=(top-c.y)*scale
                val det=(by-cy)*(ax-cx)+(cx-bx)*(ay-cy)
                if (abs(det)<1e-6) continue
                val xs=ceil(minOf(ax,bx,cx)).toInt()..maxOf(ax,bx,cx).toInt()
                val ys=ceil(minOf(ay,by,cy)).toInt()..maxOf(ay,by,cy).toInt()
                if (xs.isEmpty() || ys.isEmpty()) continue
                remaining -= (xs.last-xs.first+1L)*(ys.last-ys.first+1L)
                require(remaining>=0)
                for (y in ys) {
                    // The row's part inside the triangle, two pixels more on each side for rounding.
                    var from=xs.first.toDouble()
                    var to=xs.last.toDouble()
                    fun edge(step:Double,start:Double) { // start + step * x >= 0
                        if (abs(step)<1e-12) return
                        val x=-start/step
                        if (step>0) from=max(from,x-2) else to=min(to,x+2)
                    }
                    val uStep=(by-cy)/det; val uStart=((cx-bx)*(y-cy)-(by-cy)*cx)/det
                    val vStep=(cy-ay)/det; val vStart=((ax-cx)*(y-cy)-(cy-ay)*cx)/det
                    edge(uStep,uStart+1e-6)
                    edge(vStep,vStart+1e-6)
                    edge(-uStep-vStep,1-uStart-vStart+1e-6)
                    for (x in floor(from).toInt()..ceil(to).toInt()) {
                        if (x !in xs) continue
                        val i=y*out.width+x
                        val u=((by-cy)*(x-cx)+(cx-bx)*(y-cy))/det
                        val v=((cy-ay)*(x-cx)+(ax-cx)*(y-cy))/det
                        val w=1-u-v
                        if (minOf(u,v,w) < -1e-6) continue
                        val z=(a.z*u+b.z*v+c.z*w).toFloat()
                        if (z<=depth[i]) continue
                        depth[i]=z
                        val color=if (tex==null) 0xffff else {
                            val tx=((a.u*u+b.u*v+c.u*w)/32).toInt().mod(tex.w)
                            val ty=((a.v*u+b.v*v+c.v*w)/32).toInt() and 31
                            if (tex.palette<0) src.getShort(tex.at+2*(ty*32+tx)).toInt()
                            else src.getShort(tex.palette+2*(src.get(tex.at+ty*tex.w+tx).toInt() and 255)).toInt()
                        }
                        fun channel(s:Int,t:Int):Int {
                            val value=((a.rgb ushr s) and 255)*u+((b.rgb ushr s) and 255)*v+((c.rgb ushr s) and 255)*w
                            return (value*((color ushr t) and 31)/31).roundToInt()
                        }
                        out.pixels[i]=0xff000000.toInt() or (channel(16,11) shl 16) or (channel(8,6) shl 8) or channel(0,1)
                    }
                }
            }
            return out
        }

        /** Glow inside and edge, the captions' shadow, edge and ink. */
        private val EMBLEM_TINT=intArrayOf(0xffffaa,0xff6400,0x640064,0x646432,0xc8c896)

        /** Nine I4 tiles, repeating I8 noise, the RGBA32 emblem and two I8 captions.
         * A copy that shows the disk's mark keeps it in 48 x 16 IA8 at [disk].
         * [mark] is a copy's own RGBA32 picture (offset, width, height, left, top) and [line]
         * its 128 x 16 I8 line, lit by the same noise between the two colours of [lineTint]. */
        fun emblem(src:ByteBuffer, base:Int, mask:Int, noise:Int, upper:Int, lower:Int,
                tint:IntArray=EMBLEM_TINT, disk:Int=-1, mark:IntArray?=null, line:Int=-1,
                lineTint:IntArray=tint):TitlePixels {
            require(tint.size==5 && lineTint.size>=2)
            require(mark==null || mark.size==5 && mark[1] in 1..128 && mark[2] in 1..64 &&
                mark[3] in 0..191 && mark[4] in 0..192-mark[2])
            val out=TitlePixels(maxOf(if (disk<0) 192 else 216,if (mark==null) 0 else mark[3]+mark[1]),192)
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
            // The game's sum: a channel's own mix, then the outer colour to the inner one.
            fun glow(two:IntArray,shift:Int,intensity:Int,pattern:Int):Int {
                val inner=(two[0] ushr shift) and 255
                val outer=(two[1] ushr shift) and 255
                return outer+(inner-outer)*(intensity+(pattern-inner)/2).coerceIn(0,255)/255
            }
            for (y in 0 until 192) for (x in 0 until 192) {
                val block=(y/64)*3+x/64
                val pair=byte(mask+block*2048+(y%64)*32+(x%64)/2)
                val intensity=(if (x%2==0) pair ushr 4 else pair and 15)*17
                val pattern=byte(noise+(y%64)/2*32+(x%64)/2)
                val alpha=(intensity+(pattern-255)/2).coerceIn(0,255)
                over(x,y,glow(tint,16,intensity,pattern),glow(tint,8,intensity,pattern),glow(tint,0,intensity,pattern),alpha)
            }
            for (y in 0 until 160) for (x in 0 until 160) {
                val p=base+4*(160*y+x)
                over(x+16,y+20,byte(p),byte(p+1),byte(p+2),byte(p+3))
            }
            fun strip(pos:Int,width:Int,left:Int,top:Int) {
                for (shadow in 1 downTo 0) for (y in 0..7) for (x in 0 until width) {
                    val a=byte(pos+y*width+x)
                    fun mix(edge:Int,ink:Int,shift:Int):Int {
                        val from=(edge ushr shift) and 255
                        val to=(ink ushr shift) and 255
                        return if (to>=from) to-(to-from+(from-to)*a/255) else from+(to-from)*a/255
                    }
                    if (shadow==1) over(left+x+1,top+y+1,mix(tint[2],0,16),mix(tint[2],0,8),mix(tint[2],0,0),a)
                    else over(left+x,top+y,mix(tint[3],tint[4],16),mix(tint[3],tint[4],8),mix(tint[3],tint[4],0),a)
                }
            }
            strip(upper,72,89,72)
            strip(lower,96,87,126)
            if (mark!=null) for (y in 0 until mark[2]) for (x in 0 until mark[1]) {
                val p=mark[0]+4*(mark[1]*y+x)
                over(mark[3]+x,mark[4]+y,byte(p),byte(p+1),byte(p+2),byte(p+3))
            }
            if (line>=0) for (y in 0 until 16) for (x in 0 until 128) {
                val ink=byte(line+128*y+x)
                val pattern=byte(noise+y/2*32+x/4)
                over(42+x,144+y,glow(lineTint,16,ink,pattern),glow(lineTint,8,ink,pattern),glow(lineTint,0,ink,pattern),ink)
            }
            if (disk>=0) for (y in 0 until 16) for (x in 0 until 48) {
                val pair=byte(disk+48*y+x)
                val white=pair ushr 4
                fun mix(blue:Int)=blue+(255-blue)*white/15
                over(168+x,105+y,mix(0x30),mix(0x24),mix(0x92),(pair and 15)*17)
            }
            return out
        }
    }
}
