package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object NightWatch {
    // The low two bits of each control word select the distance width for thirty tokens.
    fun unpack(rom:ByteBuffer,start:Int,size:Int,length:Int):ByteBuffer {
        require(start>=0 && length>=4 && start<=rom.limit()-length && size in 1..524288)
        val src=rom.duplicate().apply { position(start); limit(start+length) }
        fun byte()=src.get().toInt() and 255
        require(byte()+256*byte()+65536*byte()==size)
        byte()
        val out=ByteArray(size)
        var p=0
        while(p<size) {
            var flags=src.int
            val bits=14-(flags and 3)
            for(j in 0..29) {
                if(p==size) break
                if(flags>=0) out[p++]=src.get()
                else {
                    val token=byte()*256+byte()
                    val dist=1+(token and ((1 shl bits)-1))
                    val n=3+(token ushr bits)
                    require(dist<=p && n<=size-p)
                    repeat(n) { out[p]=out[p-dist]; p++ }
                }
                flags=flags shl 1
            }
        }
        if(start==0xcd9d80) {
            val b=ByteBuffer.wrap(out)
            for(i in 0 until size-1 step 2) {
                val v=b.getShort(i).toInt() and 65535
                // The HUD skull uses the final entry as its background.
                val rgb=((v and 31) shl 11) or ((v and 992) shl 1) or ((v ushr 9) and 62)
                b.putShort(i,(rgb or if(v==0 || i==0x19fe) 0 else 1).toShort())
            }
        }
        return ByteBuffer.wrap(out)
    }

    // Project the title model onto its own frontal plane. Each mesh uses
    // local vertex numbers within batches of at most 32 points.
    fun logo(rom:ByteBuffer):Bitmap {
        val mesh=unpack(rom,0x101914,11460,7056)
        val sheet=unpack(rom,0xc9ef4,32768,13596)
        val colors=unpack(rom,0xcd9d80,68512,49488)
        val w=1600
        val h=840
        val pixels=IntArray(w*h)
        var budget=12000000
        fun texel(tile:Int,pal:Int,u:Int,v:Int):Int {
            val x=sheet.get(tile*2048+32*(v and 63)+(u and 63)/2).toInt()
            val ix=(if(u and 1==0) x ushr 4 else x) and 15
            val col=colors.getShort(pal+ix*2).toInt() and 65535
            if(col and 1==0)return 0
            return -0x1000000 or (((col ushr 11)*255/31) shl 16) or ((((col shr 6) and 31)*255/31) shl 8) or ((col shr 1) and 31)*255/31
        }
        fun u16(i:Int)=mesh.getShort(i).toInt() and 65535
        data class Point(val x:Int,val y:Int,val u:Int,val v:Int)
        fun triangle(a:Point,b:Point,c:Point,tile:Int,pal:Int) {
            val dx=b.x-a.x
            val dy=b.y-a.y
            val ex=c.x-a.x
            val ey=c.y-a.y
            val area=dx*ey-dy*ex
            if(area==0)return
            budget-=(maxOf(a.y,b.y,c.y)-minOf(a.y,b.y,c.y)+1)*(maxOf(a.x,b.x,c.x)-minOf(a.x,b.x,c.x)+1)
            require(budget>=0)
            for(y in maxOf(0,minOf(a.y,b.y,c.y))..minOf(h-1,maxOf(a.y,b.y,c.y))) {
                for(x in maxOf(0,minOf(a.x,b.x,c.x))..minOf(w-1,maxOf(a.x,b.x,c.x))) {
                    val s=((x-a.x)*ey-(y-a.y)*ex).toFloat()/area
                    val t=((y-a.y)*dx-(x-a.x)*dy).toFloat()/area
                    if(s<0 || t<0 || s+t>1.00001f) continue
                    val u=a.u+(b.u-a.u)*s+(c.u-a.u)*t
                    val v=a.v+(b.v-a.v)*s+(c.v-a.v)*t
                    val color=texel(tile,pal,(u+.5f).toInt(),(v+.5f).toInt())
                    if(color!=0)pixels[y*w+x]=color
                }
            }
        }
        fun part(record:Int,ox:Int,oy:Int,letters:Boolean=false) {
            val start=u16(record+2)-1
            val end=u16(record+30)-1
            val nt=u16(record-8)
            val nq=u16(record-6)
            val tri=u16(record+42)-1
            val quad=u16(record+46)-1
            require(nt+nq<=128 && end>start && end-start<=2048)
            fun point(i:Int):Point {
                val off=start+8*i
                require(off+8<=end)
                val x=mesh.getShort(off).toInt()
                val z=mesh.getShort(off+4).toInt()
                require(x in -512..512 && z in -512..512)
                val depth=mesh.getShort(off+2).toInt()
                require(depth in -32..32)
                val scale=1665f/(if(letters) 577 else 566-depth)
                return Point(800+((ox+z)*scale).toInt(),905-((147+oy+x)*scale).toInt(),u16(off+6) and 255,u16(off+6) ushr 8)
            }
            var side=0
            var pos=end+10
            if(!letters) while(pos<tri && mesh.get(pos).toInt()!=-1) {
                side+=mesh.get(pos).toInt() and 255
                pos+=5
            }
            for(pass in 0..1) for(i in 0 until nt+nq) {
                val q=i>=nt
                val code=mesh.getInt(if(q) quad+(i-nt)*4 else tri+4*i)
                val base=if(q) (code ushr 4) and 255 else code and 255
                fun at(j:Int)=point(base+if(q) (code ushr (27-5*j)) and 31 else (code ushr (24-8*j)) and 255)
                if((base<side)!=(pass==0))continue
                val tile=if(letters) 12-4*(i/2).coerceAtMost(3) else if(base<side) 6 else 5
                val pal=if(letters) 0x1620 else if(tile==6) 0x1600 else 0x15e0
                val a=at(0)
                val b=at(1)
                val c=at(2)
                if(q) {
                    val d=at(3)
                    triangle(a,b,d,tile,pal)
                    triangle(b,c,d,tile,pal)
                } else triangle(a,b,c,tile,pal)
            }
        }
        part(0x17f0,181,0)
        part(0x1f2c,100,0)
        part(0xfa4,32,1)
        part(0x2884,-89,0)
        part(0x2c54,-30,-3)
        part(0xac4,-5,-3)
        part(0x534,16,13)
        part(0x20d8,-10,89,true)
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    private class Chamber(val c:Canvas,val art:Map<String,Bitmap>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun rect(x:Int,y:Int,w:Int,h:Int,rgb:Int) {
            p.color=rgb or -0x1000000
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        fun oval(x:Int,y:Int,w:Int,h:Int,rgb:Int) {
            p.color=rgb or -0x1000000
            c.drawOval((x-w).toFloat(),(y-h).toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        fun brass(x:Int,y:Int,rx:Int,h:Int) {
            rect(x-rx,y,rx*2,h,0x1a110f)
            rect(x-rx+3,y+3,rx*2-6,h-6,0x75432b)
            rect(x-rx+4,y+4,rx*2-8,3,0xe5b576)
            rect(x-rx+4,y+h-9,rx*2-8,5,0x3b251d)
        }
        fun boss(x:Int,y:Int) {
            oval(x,y,12,12,0x180e0a)
            oval(x,y-1,9,9,0x976443)
            oval(x-2,y-4,5,4,0xf7cc84)
        }
        fun room(title:Boolean=false) {
            rect(-342,0,1924,1080,0x08090d)
            for(i in 0..12) for(j in -6..5) {
                val x=620+193*j-(i%2)*96
                val y=i*84
                rect(x,y,189,80,0x24242a)
                rect(x+3,y+4,186,76,if((i+j)%3==0)0x1b1b22 else 0x14151b)
            }
            for(s in intArrayOf(-1,1)) {
                val x=620+s*571
                rect(x-47,0,94,1080,0x0b0a0e)
                rect(x-32,0,64,1080,0x513931)
                rect(x-29,0,58,1080,0x281d1b)
                for(y in 20..1080 step 104) if(!title || y !in 175..905) boss(x,y)
            }
            brass(620,66,625,32)
            brass(620,982,625,32)
        }
        fun vessel(x:Int,n:Int,max:Int,red:Boolean) {
            oval(x,309,214,209,0x0b080a)
            oval(x,309,203,199,0x87563b)
            oval(x,309,199,195,0x4c2e24)
            oval(x,309,184,180,0x120f12)
            rect(x-214,309,428,643,0x0b080a)
            for(s in intArrayOf(-1,1)) {
                val edge=x+s*193
                rect(edge-10,309,20,624,0x4c2e24)
                rect(edge-10,309,3,624,0xa16f49)
                for(y in 344..920 step 96) boss(edge,y)
            }
            val skull=art["@padded/skull"] ?: art.getValue("skull")
            c.drawCenteredImage(skull,null,x.toFloat(),142f,150f,150f,p)
            brass(x,300,163,41)
            brass(x,891,163,41)
            rect(x-126,341,252,550,0x312b2e)
            rect(x-116,341,232,550,0x080a0e)
            val top=880-528*n/max
            if(top<880) {
                rect(x-104,top,208,880-top,if(red)0x8e0e1a else 0x086372)
                rect(x-91,top,182,880-top,if(red)0xdc2330 else 0x14a3ab)
                rect(x-67,top,134,880-top,if(red)0xc00919 else 0x058898)
                rect(x-104,top,208,minOf(9,880-top),if(red)0xff8070 else 0x66f9ef)
            }
            for(s in intArrayOf(-1,1)) {
                p.color=0x4bffffff
                c.drawRect(x+72f*s-5,353f,x+72f*s+5,879f,p)
                for(j in 0..8) {
                    val l=if(j%2==0)29 else 14
                    rect(if(s>0)x+142 else x-142-l,349+j*66,l,6,0xd6b487)
                }
                boss(x+s*139,320)
                boss(x+s*139,911)
            }
        }
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        with(Chamber(c,art)) {
            room()
            val enabled=values.getValue("enabled")==1
            val capacity=values.getValue("cap"+values.getValue("actor"))*4096/255
            c.save()
            c.translate(0f,14f)
            vessel(if(enabled)360 else 620,values.getValue("life"),capacity,true)
            if(enabled)vessel(880,values.getValue("adrenaline"),256,false)
            c.restore()
        }
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        with(Chamber(c,art)) {
            room(true)
            for(i in 0..3) {
                val w=578-i*7
                val h=352-i*7
                rect(620-w,540-h,2*w,2*h,intArrayOf(0x0a0909,0x9b623d,0x42251c,0x030305)[i])
            }
            for(x in intArrayOf(102,1138)) for(y in intArrayOf(258,822)) boss(x,y)
            val h=1050f*mark.height/mark.width
            c.drawBitmap(mark,null,RectF(95f,540-h/2,1145f,540+h/2),p)
        }
    }
}
