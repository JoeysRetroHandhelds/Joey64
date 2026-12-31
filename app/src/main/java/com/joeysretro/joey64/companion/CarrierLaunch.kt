package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import kotlin.math.*

internal object CarrierLaunch {
    private data class Vertex(val x:Float,val y:Float,val z:Int,val color:Int)

    // The title isn't a sprite. Project the cartridge model face-on once at load.
    // The first material is the backdrop. The other lists draw the bevels,
    // gold face and inset letters through a 16-entry vertex cache.
    fun model(data:ByteBuffer):Bitmap {
        val src=data.duplicate()
        fun u8()=src.get().toInt() and 255
        fun u16()=src.short.toInt() and 65535
        val count=u16()
        val sonicWings=count==1464 && data.limit()==27392
        require(count in 1..1024 || sonicWings)
        val scale=if(sonicWings) .185f else .5f
        val center=if(sonicWings) 204f else 180f
        src.position(5)
        val vertices=Array(count) {
            val x=src.short.toInt()
            val depth=src.short.toInt()
            val y=src.short.toInt()
            src.position(src.position()+6)
            Vertex(660+x*scale,center-y*scale,depth,src.int ushr 8)
        }
        val width=1320
        val height=608
        val pixels=IntArray(width*height)
        val depth=IntArray(pixels.size) { Int.MAX_VALUE }
        fun face(a:Vertex,b:Vertex,c:Vertex,material:Int) {
            val dx=b.x-a.x
            val dy=b.y-a.y
            val ex=c.x-a.x
            val ey=c.y-a.y
            val det=dx*ey-dy*ex
            if(det==0f) return
            val left=max(0,minOf(a.x,b.x,c.x).toInt())
            val right=min(width-1,maxOf(a.x,b.x,c.x).toInt())
            val top=max(0,minOf(a.y,b.y,c.y).toInt())
            val bottom=min(height-1,maxOf(a.y,b.y,c.y).toInt())
            for(y in top..bottom) for(x in left..right) {
                val u=((x-a.x)*ey-(y-a.y)*ex)/det
                val v=((y-a.y)*dx-(x-a.x)*dy)/det
                val w=1-u-v
                if(minOf(u,v,w)<-.0001f) continue
                val z=(a.z*w+b.z*u+c.z*v).roundToInt()
                val i=y*width+x
                if(z>depth[i]) continue
                depth[i]=z
                fun channel(bit:Int):Int {
                    val value=((a.color shr bit) and 255)*w+((b.color shr bit) and 255)*u+((c.color shr bit) and 255)*v
                    return value.roundToInt().coerceIn(0,255)
                }
                // The side walls store normals instead of RGB.
                val color=if(material==99) {
                    (channel(16)*3/4 shl 16) or (channel(8)/2 shl 8) or channel(0)/2
                } else if(material==101) {
                    val light=(96-z).coerceIn(0,55)
                    0x653504+light*0x020201
                } else (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
                pixels[i]=color or -0x1000000
            }
        }
        src.position(src.position()+2)
        val lists=u8()
        src.position(src.position()+27)
        repeat(lists) {
            u16()
            val material=u16()
            src.position(src.position()+16)
            val cache=IntArray(16)
            repeat(u16()) {
                val cmd=u16()
                when(cmd ushr 12) {
                    0 -> {
                        val load=u8()
                        repeat(1+(load ushr 4)) { cache[(load and 15)+it]=cmd+it }
                    }
                    4 -> if(material!=106) {
                        fun at(n:Int)=vertices[cache[(cmd ushr n) and 15]]
                        face(at(8),at(4),at(0),material)
                    }
                    else -> error("Unexpected title list")
                }
            }
        }
        return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
    }

    private class Deck(val c:Canvas,val art:Map<String,Bitmap>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun ink(rgb:Int):Paint {
            p.color=rgb or -0x1000000
            return p
        }
        fun rect(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),ink(rgb))
        }
        fun poly(rgb:Int,vararg xy:Int) {
            val path=Path()
            path.moveTo(xy[0].toFloat(),xy[1].toFloat())
            for(i in 2 until xy.size step 2) path.lineTo(xy[i].toFloat(),xy[i+1].toFloat())
            path.close()
            c.drawPath(path,ink(rgb))
        }
        fun gradient(t:Int,b:Int,top:Int,bottom:Int) {
            p.shader=LinearGradient(0f,t.toFloat(),0f,b.toFloat(),top,bottom,Shader.TileMode.CLAMP)
            c.drawRect(-340f,t.toFloat(),1580f,b.toFloat(),p)
            p.shader=null
        }
        fun sprite(name:String,x:Int,y:Int,h:Int,alpha:Int=255) {
            val image=art[name] ?: return
            val scale=h.toFloat()/image.height
            val bitmap=art["@padded/"+name] ?: image
            val w=bitmap.width*scale/2
            val dy=bitmap.height*scale/2
            p.alpha=alpha
            c.drawCenteredImage(bitmap,null,x.toFloat(),y-dy,2*w,2*dy,p)
            p.alpha=255
        }
        fun runway() {
            gradient(0,1080,0xff043760.toInt(),0xff07899c.toInt())
            for(side in intArrayOf(-1,1)) {
                fun x(d:Int)=620+side*d
                for(i in 1..110) {
                    val dx=380+i*137%606
                    val y=i*187%1091
                    val w=8+i*19%40
                    poly(if(i%3==0) 0x187f9b else 0x0a6082,x(dx),y,x(dx+w),y-7,x(dx+w+14),y-32,x(dx+w),y)
                }
                for(i in 0..3) {
                    val a=268+i*27
                    val b=470+i*38
                    poly(intArrayOf(0x5ebfca,0x8cdae1,0x3da5be,0xc9f5ee)[i],
                        x(190),20,x(a),72,x(b),1080,x(b-10),1080,x(a-2),146)
                }
            }
            fun hull(w:Int,color:Int) {
                poly(color,402-w,16-w,838+w,16-w,1016+w,200,1016+w,1080,
                    224-w,1080,224-w,200)
            }
            hull(16,0x0d1e2a)
            hull(10,0x92a9b4)
            hull(3,0x243542)
            hull(0,0x45596a)
            for(y in 278..1080 step 104) {
                rect(225,y,1015,y+3,0x344958)
                rect(225,y+3,1015,y+5,0x5c7280)
            }
            val amber=0xffbe3d
            val steel=0xb7cfcd
            val dark=0x0e202e
            for(s in intArrayOf(-1,1)) {
                val x=620+s*364
                rect(x-8,210,x+8,1080,amber)
                for(y in 224..1080 step 70) {
                    rect(x-7,y,x+7,y+40,dark)
                    rect(x-30,y,x-24,y+13,steel)
                    rect(x+24,y,x+30,y+13,steel)
                }
                val rail=620+s*202
                rect(rail-8,294,rail+8,1080,0x152b39)
                rect(rail-3,294,rail+3,1080,0x80a0aa)
                val lamp=620+s*300
                for(y in 165..253 step 44) {
                    c.drawOval(lamp-15f,y-15f,lamp+15f,y+15f,ink(dark))
                    c.drawOval(lamp-10f,y-10f,lamp+10f,y+10f,ink(0xff4c32))
                }
            }

            poly(0x182b38,368,106,416,55,824,55,872,106,872,262,368,262)
            rect(384,109,856,246,0x061b20)
            rect(433,78,807,85,amber)
            for(y in 301..375 step 37) {
                poly(steel,549,y+28,620,y,691,y+28,691,y+44,620,y+16,549,y+44)
            }
            poly(dark,445,475,474,446,766,446,795,475,795,890,766,919,474,919,445,890)
            rect(460,483,780,882,0x09242a)
            for(y in 958..1030 step 57) {
                poly(amber,510,y+34,620,y,730,y+34,730,y+49,620,y+15,510,y+49)
            }
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val time=values["seconds"]?.takeIf { it in 0..999 } ?: return
        val stock=values["stock"]?.takeIf { it in 0..2 } ?: return
        with(Deck(c,art)) {
            runway()
            time.toString().padStart(3,'0').forEachIndexed { i,ch ->
                sprite(ch.toString(),620+120*(i-1),178,99)
            }
            sprite("jet",620,683,351)
            for(i in 0..1) {
                val x=if(i==0) 330 else 910
                rect(x-52,483,x+52,883,0x869fac)
                rect(x-47,488,x+47,878,0x0b1f2a)
                for(y in intArrayOf(510,850)) rect(x-28,y,x+28,y+6,0x627c84)
                if(i<stock) sprite("rocket",x,683,264)
            }
        }
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        with(Deck(c,art)) {
            rect(-340,0,1580,1080,0x020913)
            for(y in -1..6) for(x in -6..5) {
                sprite("plate",710+x*180,90+y*180,180,190)
            }
            gradient(0,540,0xf5000610.toInt(),0x40021937)
            gradient(540,1080,0x40021937,0xf5000610.toInt())
            val dy=575f*mark.height/mark.width
            c.drawBitmap(mark,null,RectF(45f,465-dy,1195f,465+dy),p)
        }
    }
}
