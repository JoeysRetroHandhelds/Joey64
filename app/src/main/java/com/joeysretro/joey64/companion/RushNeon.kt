package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.nio.ByteBuffer
import java.util.WeakHashMap
import kotlin.math.*

internal object RushNeon {
    private class Vertex(data:ByteBuffer,p:Int) {
        private val short={ offset:Int -> data.getShort(p+offset).toInt() }
        val x=(short(4)+1640)*.4f
        val y=(short(0)+410)*.4f
        val z=short(2)
        val u=short(8)/32f
        val v=short(10)/32f
        val light=(data.get(p+12).toInt() and 255)/255f
    }

    // Orthographic view down the title camera's final axis. Skip scenery,
    // retain chrome, flag, vertex shading and the raised edges of the lettering.
    fun logo(data:ByteBuffer):Bitmap {
        val width=1394
        val height=284
        val pixels=IntArray(width*height)
        val depth=FloatArray(pixels.size) { -1000f }
        val vertices=arrayOfNulls<Vertex>(32)
        var texture=0
        fun triangle(t:Int) {
            if (texture !in listOf(0x1cf0,0x1d60,0x1dd0)) return
            val w=if (texture==0x1d60) 32 else 64
            val h=if (texture==0x1cf0) 64 else 32
            val image=data.getInt(texture+4)
            val palette=data.getInt(texture+60)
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
                    val u=floor(i*a.u+j*b.u+k*c.u+.5f).toInt() and (w-1)
                    val v=floor(i*a.v+j*b.v+k*c.v+.5f).toInt() and (h-1)
                    val index=data.get(image+(v*w+u)/2).toInt()
                    val color=data.getShort(palette+2*((index ushr (if (u%2==0) 4 else 0)) and 15)).toInt()
                    val light=(i*a.light+j*b.light+k*c.light)*255f/31
                    fun channel(shift:Int)=(((color ushr shift) and 31)*light).roundToInt()
                    pixels[n]=0xff000000.toInt() or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
                }
        }
        for (p in 0x73a0 until 0x81a8 step 8) {
            val cmd=data.getInt(p)
            when (cmd ushr 24) {
                1 -> {
                    val count=(cmd ushr 12) and 255
                    val first=((cmd and 255) ushr 1)-count
                    val address=data.getInt(p+4)
                    repeat(count) { vertices[first+it]=Vertex(data,address+it*16) }
                }
                5 -> triangle(p+1)
                6 -> { triangle(p+1); triangle(p+5) }
                0xde -> texture=data.getInt(p+4)
                0xdf -> break
            }
        }
        return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
    }

    private class Road(val path:Path,val cx:Float,val cz:Float,val scale:Float)
    private val roads=WeakHashMap<Bitmap,Road>()

    // Keep the vector data alive exactly as long as the owning art bank.
    @Synchronized fun route(data:ByteBuffer,offset:Int):Bitmap {
        val count=data.getShort(offset).toInt()
        require(count in 2..4096 && offset+2+6*count<=data.limit())
        val xs=IntArray(count) { data.getShort(offset+2+it*6).toInt() }
        val zs=IntArray(count) { data.getShort(offset+6+it*6).toInt() }
        val cx=(xs.min()+xs.max())*.5f
        val cz=(zs.min()+zs.max())*.5f
        val scale=min(1010f/(xs.max()-xs.min()),660f/(zs.max()-zs.min()))
        require(scale.isFinite())
        val path=Path()
        for (i in xs.indices) {
            val x=620+(cx-xs[i])*scale
            val y=634+(zs[i]-cz)*scale
            if (i==0 || abs(xs[i]-xs[i-1])>90 || abs(zs[i]-zs[i-1])>90) path.moveTo(x,y)
            else path.lineTo(x,y)
        }
        val key=Bitmap.createBitmap(intArrayOf(0),1,1,Bitmap.Config.ARGB_8888)
        roads[key]=Road(path,cx,cz,scale)
        return key
    }

    private class Sign(val c:Canvas,val art:Map<String,Bitmap>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun rect(x:Float,y:Float,w:Float,h:Float,ink:Long) {
            p.color=ink.toInt()
            c.drawRect(x,y,x+w,y+h,p)
        }
        fun pic(key:String,x:Float,y:Float,h:Float,row:PageStrip?=null) {
            val b=art.getValue(key)
            val dx=h*b.width/b.height/2
            p.alpha=255
            val padded=art["@padded/"+key]
            val pad=if (padded==null) 0f else h/b.height
            if (row==null) c.drawCenteredImage(padded ?: b,null,x,y-h/2-pad,2*(dx+pad),h+2*pad,p)
            else row.tile(padded ?: b,x-dx-pad,y-h/2-pad,2*(dx+pad),h+2*pad)
        }
        fun wall() {
            rect(-342f,0f,1924f,1080f,0xff000012)
            c.save()
            c.rotate(-36f,620f,540f)
            for (y in -12..12) for (x in -4..4)
                pic("tile",620f+384*x,540f+96*y,96f)
            c.restore()
            rect(-342f,0f,1924f,1080f,0xc0000d2b)
        }
        fun lamp(x:Float,y:Float,r:Float,ink:Long) {
            p.color=ink.toInt()
            c.drawOval(x-r,y-r,x+r,y+r,p)
        }
        fun rail(y:Float) {
            rect(-342f,y-14,1924f,28f,0xff08070c)
            rect(-342f,y-10,1924f,20f,0xff45495d)
            rect(-342f,y-7,1924f,4f,0xff959db3)
            for (i in -22..22) lamp(620f+46*i,y,5f,0xff151624)
        }
    }

    fun background(c:Canvas,art:Map<String,Bitmap>) {
        with(Sign(c,art)) {
            wall()
            rect(-342f,333f,1924f,354f,0xff15161d)
            for (i in 0..15) rect(-342f,358f+i*20,1924f,4f,0xff0b0d14)
            rail(334f)
            rail(686f)
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val key=art["road"+values.getValue("course")] ?: return
        val road=synchronized(this) { roads[key] } ?: return
        with(Sign(c,art)) {
            wall()
            rect(-342f,0f,1924f,1080f,0xb0000316)
            rail(34f)
            rail(1046f)
            for (i in -11..11) rect(620f+96*i,248f,2f,770f,0x44244878)
            for (i in 0..8) rect(-342f,248f+96*i,1924f,2f,0x44244878)
            rect(-342f,125f,1924f,28f,0xff021e31)
            rect(-342f,134f,1924f,9f,0xff3acbea)
            rect(339f,55f,562f,166f,0xff121422)
            rect(348f,64f,544f,148f,0xff566174)
            rect(354f,70f,532f,136f,0xff070718)
            for (x in listOf(382f,858f)) for(y in listOf(91f,185f)) {
                lamp(x,y,10f,0xff32324c)
                lamp(x,y,5f,0xffaeb9c0)
            }
            val row=PageStrip(c,p)
            pic("place"+values.getValue("rank0"),500f,138f,102f,row)
            pic("slash",620f,138f,91f,row)
            pic("total",740f,138f,91f,row)
            row.draw(620f)
            p.style=Paint.Style.STROKE
            p.strokeCap=Paint.Cap.ROUND
            fun lane(w:Float,color:Long) {
                p.color=color.toInt()
                p.strokeWidth=w
                c.drawPath(road.path,p)
            }
            lane(46f,0x440072ff)
            lane(32f,0xff065f9a)
            lane(24f,0xff35efff)
            lane(16f,0xff131f4b)
            p.style=Paint.Style.FILL
            // Keep the player's dot exact. Displace nearby rivals by the
            // shortest available ring and draw a leader back to the road.
            val used=ArrayList<Pair<Float,Float>>()
            for (i in 0..7) {
                val x=620+(road.cx-Float.fromBits(values.getValue("x$i")))*road.scale
                val y=634+(Float.fromBits(values.getValue("z$i"))-road.cz)*road.scale
                if (!x.isFinite() || !y.isFinite()) return
                var u=x.coerceIn(40f,1200f)
                var v=y.coerceIn(277f,997f)
                search@for (ring in 0..4) for (step in 0..15) {
                    val angle=step*PI/8
                    val a=(u+ring*60*cos(angle)).toFloat()
                    val b=(v+ring*60*sin(angle)).toFloat()
                    if (a in 38f..1202f && b in 274f..1000f &&
                        used.all { (px,py) -> hypot(px-a,py-b)>=60f }) {
                        u=a; v=b; break@search
                    }
                }
                used.add(u to v)
                if ((u!=x || v!=y) && x in 38f..1202f && y in 274f..1000f) {
                    val line=Path().apply { moveTo(x,y); lineTo(u,v) }
                    p.color=0xffa2bddd.toInt()
                    p.style=Paint.Style.STROKE
                    p.strokeWidth=2f
                    c.drawPath(line,p)
                    p.style=Paint.Style.FILL
                }
            }
            for (i in used.indices.reversed()) {
                val (u,v)=used[i]
                if (i==0) lamp(u,v,28f,0xffffe73f)
                lamp(u,v,22f,0xff04051a)
                pic("dot$i",u,v,32f)
            }
        }
    }
}
