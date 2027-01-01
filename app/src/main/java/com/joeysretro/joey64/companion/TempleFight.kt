package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect

@Suppress("UNUSED_PARAMETER")
internal object TempleFight {
    private data class Point(val x:Float,val y:Float,val glow:Float,val z:Float=0f)

    fun fromCartridge(rom: java.nio.ByteBuffer): Bitmap {
        if (rom.get(0x3e).toInt() == 'J'.code) {
            // Both wordmarks are models. The crest and portrait still use the tiled banks.
            val main = TempleTitle.unpack(rom,0x78b720,30572,65072)
            val sub = TempleTitle.unpack(rom,0x792e90,7439,13104)
            val tiles = ByteArray(512*152)
            TempleTitle.unpack(rom,0x794ba0,4389,10480).copyInto(tiles,97*512,56,56+19*512)
            TempleTitle.unpack(rom,0x796260,302,896).copyInto(tiles,117*512,32,64)
            TempleTitle.unpack(rom,0x877ea0,9068,16920).copyInto(tiles,118*512,24)
            return compose(main,sub) { tiles[it].toInt() and 255 }
        }
        val plane = TempleTitle.plane(rom)
        return compose { plane[it].toInt() and 255 }
    }

    // Read the resident model once. Project the front cap's indexed triangles
    // with the cartridge normals, then add the two tiled CI4 title ornaments.
    fun compose(mark:Bitmap):Bitmap {
        val raw=IntArray(512*152)
        mark.getPixels(raw,0,512,0,0,512,152)
        return compose { raw[it] and 255 }
    }

    private fun compose(main:ByteArray?=null, sub:ByteArray?=null, byte:(Int)->Int):Bitmap {
        fun word(i:Int)=byte(i)*256+byte(i+1)
        val out=IntArray(1720*740)
        val v=arrayOfNulls<Point>(128)
        val depths=if(main!=null) FloatArray(out.size){Float.POSITIVE_INFINITY} else null
        fun face(ai:Int,bi:Int,ci:Int) {
            val a=v[ai]!!
            val b=v[bi]!!
            val c=v[ci]!!
            val dx=b.x-a.x
            val dy=b.y-a.y
            val ex=c.x-a.x
            val ey=c.y-a.y
            val det=dx*ey-dy*ex
            if(det==0f) return
            for(y in minOf(a.y,b.y,c.y).toInt()..maxOf(a.y,b.y,c.y).toInt())
                for(x in minOf(a.x,b.x,c.x).toInt()..maxOf(a.x,b.x,c.x).toInt()) {
                    val u=((x-a.x)*ey-(y-a.y)*ex)/det
                    val w=((y-a.y)*dx-(x-a.x)*dy)/det
                    if(u<-.001f || w<-.001f || u+w>1.001f) continue
                    val z=a.z+u*(b.z-a.z)+w*(c.z-a.z)
                    if (depths!=null) {
                        val pos=y*1720+x
                        if (z>=depths[pos]) continue
                        depths[pos]=z
                    }
                    val g=(a.glow+u*(b.glow-a.glow)+w*(c.glow-a.glow)).coerceIn(0f,1f)
                    if(main!=null && y<400 && z>0f) {
                        out[y*1720+x]=-0x1000000 or ((95+g*110).toInt() shl 16) or 0x1018
                        continue
                    }
                    out[y*1720+x]=-0x1000000 or ((121+g*235).toInt().coerceAtMost(255) shl 16) or
                        ((52+g*212).toInt().coerceAtMost(255) shl 8) or (12+235*g*g*g).toInt()
                }
        }
        fun project(model:ByteArray,x:Float,y:Float,sx:Float,sy:Float) {
            val src=java.nio.ByteBuffer.wrap(model)
            val count=src.getInt(32)
            val end=40+count*16
            require(count in 1..4096 && end+16<=model.size)
            v.fill(null)
            for(i in end+16 until model.size-8 step 8) {
                val command=src.getLong(i)
                fun index(shift:Int)=(command ushr shift and 127).toInt()
                when (model[i+1].toInt()) {
                    8 -> {
                        val n=index(39)
                        val slot=index(32)
                        val first=command.toInt() and 65535
                        require(first+n<=count && slot+n<=64)
                        for(j in 0 until n) {
                            val k=40+(first+j)*16
                            v[slot+j]=Point(x-sx*src.getShort(k),y-sy*src.getShort(k+2),
                                .52f+.004f*model[k+12]+.003f*model[k+13],src.getShort(k+4).toFloat())
                        }
                    }
                    9 -> face(index(14),index(7),index(0))
                    10 -> {
                        face(index(35),index(28),index(21))
                        face(index(14),index(7),index(0))
                    }
                    else -> error("Unknown title command")
                }
            }
        }
        if (main!=null && sub!=null) {
            project(main,860f,198f,2.08f,.97f)
            project(sub,130f,480f,.35f,.81f)
        } else for(i in 0x25d0 until 0x51a8 step 8) {
            if(byte(i)==4) {
                val start=word(i+6)-0xc670
                for(j in 0 until ((word(i+2) and 1023)+1)/16) {
                    val k=start+j*16
                    v[byte(i+1)+2*j]=Point(870f-2*word(k).toShort(),320f-2*word(k+2).toShort(),
                        .52f+.004f*byte(k+12).toByte()+.003f*byte(k+13).toByte())
                }
            } else {
                face(byte(i+1),byte(i+2),byte(i+3))
                face(byte(i+5),byte(i+6),byte(i+7))
            }
        }
        fun tile(start:Int,pal:Int,stride:Int,x:Int,y:Int,w:Int,h:Int) {
            for(j in 0 until h) for(i in 0 until w) {
                val pair=byte(start+j*stride/2+i/2)
                val index=if(i%2==0) pair shr 4 else pair and 15
                if(index==15) continue
                val rgb=word(pal+2*index)
                fun ch(n:Int)=((rgb shr n) and 31)*255/31
                out[(y+j)*1720+x+i]=-0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
            }
        }
        var pos=41*512
        if (main==null) for(row in 0..4) for(col in 0..4) {
            if(col==0 && (row==1 || row==3)) continue
            val stride=if(col==0) 48 else 64
            val h=listOf(36,36,38,36,37)[row]
            tile(pos,116*512,stride,listOf(0,47,98,156,207)[col],400+listOf(0,36,72,110,146)[row],
                listOf(47,51,58,51,48)[col],if(col==0 && row<4) h+36 else h)
            pos+=stride*(if(col==0 && row<4) h+37 else h+1)/2
        }
        pos=97*512
        for(i in 0..5) {
            val w=listOf(128,96,48,96,96,48)[i]
            val h=listOf(32,33,64,32,34,34)[i]
            tile(pos,117*512,w,300+listOf(0,0,95,0,0,95)[i],400+listOf(0,31,31,63,94,94)[i],
                if(w==48) 33 else if(w==96) 95 else 128,h)
            pos+=w*h/2
        }
        for(j in 0..127) for(i in 0..127) {
            val rgb=word(118*512+2*byte(119*512+j*128+i))
            if(rgb and 1==0) continue
            fun ch(n:Int)=((rgb shr n) and 31)*255/31
            out[(400+j)*1720+627-i]=-0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
        }
        return Bitmap.createBitmap(out,1720,if (main==null) 740 else 600,Bitmap.Config.ARGB_8888)
    }

    private fun backdrop(c:Canvas,p:Paint) {
        for(i in -5..19) for(j in 0..13) {
            p.color=(if((i+j) and 1==0) 0xff123775.toInt() else 0xff254e90.toInt()) - j*0x010305
            c.drawRect(20f+i*80,j*80f,100f+i*80,j*80f+80,p)
        }
    }

    fun stadiumTitle(c:Canvas,mark:Bitmap) {
        val p=Paint(3)
        backdrop(c,p)
        c.drawCenteredImage(mark,null,620f,246f,1176f,588f,p)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(3)
        backdrop(c,p)
        val portrait=Rect(500,400,628,528)
        val start=PageInk.start(mark,620f,412f,portrait)
        c.drawBitmap(mark,portrait,RectF(start,34f,start+412f,446f),p)
        c.drawBitmap(mark,Rect(300,400,428,528),RectF(90f,68f,392f,370f),p)
        if (mark.height==600) {
            c.drawBitmap(mark,Rect(0,0,1720,400),RectF(102f,462f,1138f,1000f),p)
            c.drawBitmap(mark,Rect(0,400,255,583),RectF(126f,601f,1114f,939f),p)
            return
        }
        c.drawCenteredImage(mark,Rect(0,400,255,583),620f,422f,754f,598f,p)
        c.drawCenteredImage(mark,Rect(0,0,1720,400),620f,538f,1148f,337f,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        if ("lifeA" in values) return StadiumBout.draw(c,art,values)
        val p=Paint(1)
        for(i in -5..19) for(j in 0..13) {
            val light=if((i+j) and 1==0) 0 else 1
            p.color=(if(light==0) 0xff2875c9.toInt() else 0xffa5d5ff.toInt()) - kotlin.math.abs(6-j)*0x050704
            val x=20f+80*i
            c.drawRect(x,j*80f,x+80,j*80f+80,p)
        }
        fun panel(x:Float,y:Float,w:Float,h:Float) {
            for((i,color) in listOf(0xff101335,0xffffdb65,0xffc87508,0xfffff1b9,0xff091337).withIndex()) {
                val edge=i*7f
                p.color=color.toInt()
                c.drawRect(x+edge,y+edge,x+w-edge,y+h-edge,p)
            }
        }
        panel(280f,112f,680f,406f)
        fun digit(key:String,side:Int) {
            val image=art.getValue("digit${values[key]}")
            val width=294f*image.width/image.height
            val x=620f-width*(1-side)
            c.drawBitmap(image,null,RectF(x,168f,x+width,462f),p)
        }
        digit("tens",0)
        digit("ones",1)

        panel(36f,608f,570f,236f)
        panel(634f,608f,570f,236f)
        for((side,x) in listOf("A" to 321f,"B" to 919f)) {
            val name=art.getValue(name(values,side)!!)
            val scale=minOf(490f/name.width,164f/name.height)
            c.drawCenteredImage(name,null,x,726f-name.height*scale/2,name.width*scale,name.height*scale,p)
        }
    }

    // Each name's first picture in the screen's plan, and how many it has.
    private val wide=listOf(124 to 3,147 to 4,155 to 4,135 to 5,151 to 3,131 to 4,128 to 3,140 to 4,171 to 5)
    private val small=mapOf(9 to (179 to 4),10 to (163 to 4),11 to (187 to 4),12 to (183 to 4),13 to (192 to 4),
        14 to (160 to 3),16 to (167 to 4),17 to (171 to 4),18 to (175 to 4),19 to (196 to 4))

    /** The two ways to fight have their own names and their own clock. Both keep the clock
     * in the same place of the plan, so its digits say which one is on. The left name starts
     * at its edge and the right one ends at it. The fighters' own numbers go at time-out,
     * while the names are still up. */
    private fun name(v:Map<String,Int>,side:String):String? {
        fun Pair<Int,Int>.edge()=if(side=="A") first else first+second-1
        val digits=listOf(v.getValue("tens"),v.getValue("ones"))
        val n=when {
            digits.all { it in 16..25 } -> wide.indexOfFirst { it.edge()==v["wide$side"] }
            digits.all { it in 52..61 } -> small.entries.find { it.value.edge()==v["small$side"] }?.key ?: -1
            else -> -1
        }
        return if(n<0) null else "name$n"
    }

    fun matches(v:Map<String,Int>,pictures:Set<String>)=
        name(v,"A") in pictures && name(v,"B") in pictures
}
