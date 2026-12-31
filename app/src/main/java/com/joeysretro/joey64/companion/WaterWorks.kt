package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.*

import java.nio.ByteBuffer

internal object WaterWorks {
    private class Point(val x:Int,val y:Int,val z:Int,val light:Int)

    // Six indexed meshes used by the rotating title. Positions and normals come from the cartridge.
    fun logo(data:ByteBuffer,meshStart:Int=0xf81b8):Bitmap {
        val w=1600
        val h=510
        val pixels=IntArray(w*h)
        val depths=IntArray(w*h) { -1000 }
        var left=12
        fun letter(address:Int,count:Int,faces:Int) {
            val start=meshStart+(address-0xf81b8)
            val wide=(0 until count).maxOf { data.getShort(start+16*it).toInt() }
            val pts=Array(count) {
                val a=start+16*it
                val x=data.getShort(a).toInt()
                val y=data.getShort(a+2).toInt()
                val z=data.getShort(a+4).toInt()
                val light=(data.get(a+14)*3+data.get(a+13)*2-data.get(a+12))/5
                Point(left+((x+wide)*.336).roundToInt()+z/7,264-(y*.336).roundToInt()-z/9,z,light)
            }
            left+=(wide*.672).roundToInt()+18
            var at=start+16*count
            fun vertex():Point=pts[data.getInt(at).also { at+=4 }]
            repeat(faces) {
                val a=vertex()
                val b=vertex()
                val c=vertex()
                val bx=b.x-a.x
                val by=b.y-a.y
                val cx=c.x-a.x
                val cy=c.y-a.y
                val det=bx*cy-by*cx
                if(det==0) return@repeat
                for(y in max(0,minOf(a.y,b.y,c.y))..min(h-1,maxOf(a.y,b.y,c.y))) {
                    for(x in max(0,minOf(a.x,b.x,c.x))..min(w-1,maxOf(a.x,b.x,c.x))) {
                        val u=((x-a.x)*cy-(y-a.y)*cx)/det.toFloat()
                        val v=((y-a.y)*bx-(x-a.x)*by)/det.toFloat()
                        val t=1-u-v
                        if(minOf(t,u,v)<-.00001f) continue
                        val z=(a.z*t+b.z*u+c.z*v).roundToInt()
                        val i=y*w+x
                        if(depths[i]>=z) continue
                        depths[i]=z
                        val l=(a.light*t+b.light*u+c.light*v+70-y/5+z).toInt().coerceIn(10,160)
                        pixels[i]=-0x1000000 or ((l/6) shl 16) or ((l*3/4) shl 8) or min(255,50+l*2)
                    }
                }
            }
        }
        letter(0xf81b8,72,104)
        letter(0xf8b18,50,74)
        letter(0xf91b0,40,58)
        letter(0xf96e8,34,49)
        letter(0xf9b60,36,50)
        letter(0xf9ff8,50,73)
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    private class Window(val c:Canvas,val art:Map<String,Bitmap>) {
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
            c.drawBitmap(bitmap,null,RectF(x-w,y-dy,x+w,y+dy),p)
            p.alpha=255
        }
        fun oval(x:Int,y:Int,w:Int,h:Int,color:Int) {
            c.drawOval((x-w).toFloat(),(y-h).toFloat(),(x+w).toFloat(),(y+h).toFloat(),ink(color))
        }
        fun upright(keys:List<String>,x:Int,y:Int,unit:Float) {
            val bounds=PageInk()
            var left=0f
            for(key in keys) {
                val glyph=art[key] ?: return
                val width=glyph.height*unit
                bounds.addQuarterTurn(glyph,left,width)
                left+=width+unit
            }
            left=bounds.shift(x.toFloat())
            for(key in keys) {
                val glyph=art.getValue(key)
                val tile=art["@padded/"+key] ?: glyph
                val width=glyph.height*unit
                val w=tile.width*unit/2
                val h=tile.height*unit/2
                c.save()
                c.translate(left+width/2,y.toFloat())
                c.rotate(-90f)
                c.drawBitmap(tile,null,RectF(-w,-h,w,h),p)
                c.restore()
                left+=width+unit
            }
        }
        fun line(keys:List<Int>,x:Int,y:Int,maxWidth:Int,size:Int) {
            val span=keys.sumOf { (art[it.toString()]?.height ?: 0)+1 }-1
            upright(keys.map { it.toString() },x,y,min(size.toFloat(),maxWidth.toFloat()/span))
        }
        fun title(mark:Bitmap) {
            gradient(0,1080,0xff13073e.toInt(),0xff49013b.toInt())
            for(i in 0 until 12) {
                val y=i*96
                rect(-341,y,1581,y+16,if(i%3==0) 0x253357 else 0x190636)
                rect(-341,y+21,1581,y+36,0x100744)
            }
            for(i in 0 until 14) {
                val x=-304+i*148
                val y=68+(i*389)%966
                val radius=48+(i*47)%91
                oval(x,y,radius,radius,if(i%2==0) 0x4372b2 else 0x50087e)
                oval(x,y,radius*3/4,radius*3/4,0x240d47)
            }
            oval(620,683,574,320,0x633f49)
            oval(620,650,559,306,0xa7dfe7)
            oval(620,651,546,298,0x554fb2)
            oval(620,663,532,282,0x716cc4)
            for(i in 0..11) {
                val radius=500-38*i
                oval(620,678,radius,radius/2,if(i%2==0) 0x7779c8 else 0x878bcd)
            }
            val height=924f*mark.height/mark.width
            c.drawBitmap(mark,null,RectF(158f,444f,1082f,444f+height),p)
        }
        fun gauge(name:String,x:Int,ratio:Float) {
            val edge=910-566*ratio.coerceIn(0f,1f)
            if(name=="tube") {
                rect(x-43,360,x+43,894,0x091347)
                sprite("tube",x,627,566)
                val y=360+(534*(1-ratio.coerceIn(0f,1f))).roundToInt()
                if(y<894) {
                    rect(x-41,y,x+41,894,0x1067c0)
                    rect(x-28,y,x-14,894,0x45cbff)
                    oval(x,y,41,8,0x75e6ff)
                }
            } else {
                sprite("stone",x,627,566)
                c.save()
                c.clipRect(x-60f,edge,x+60f,910f)
                sprite("lava",x,627,566)
                c.restore()
            }
        }
        fun panel(v:Map<String,Int>) {
            gradient(0,680,0xff1b2a84.toInt(),0xff96defc.toInt())
            for(j in 0..13) for(i in -12..12) {
                val x=620+i*128+(j%2)*64
                val y=670+j*32
                poly(if(j%2==0) 0xb73627 else 0xe1b02b,x,y-33,x+66,y,x,y+33,x-66,y)
            }
            for(x in intArrayOf(148,1092)) {
                oval(x,935,104,36,0x28327a)
                rect(x-98,309,x+98,933,0x192660)
                oval(x,310,98,36,0x5f9fd1)
                oval(x,308,74,22,0xb6eaff)
                rect(x-90,322,x+90,929,0x4775ac)
                rect(x-78,328,x+78,926,0x10274c)
            }
            gauge("stone",148,v.getValue("quake").toFloat()/v.getValue("limit"))
            gauge("tube",1092,v.getValue("leak")/51200f)
            oval(620,625,349,321,0x14265e)
            oval(620,625,341,311,0x90ebff)
            oval(620,625,321,291,0x3477b7)
            oval(620,625,307,277,0x132353)
            line(listOf(13,4,23,19),620,461,300,5)
            val piece=when(v.getValue("coming")) {
                in 0..3 -> 0
                4,5 -> 1
                in 6..9 -> 2
                10 -> 3
                11 -> 4
                else -> 5
            }
            val next="p"+piece
            upright(listOf(next),620,680,340f/art.getValue(next).height)
            line(listOf(18,2,14,17,4),399,80,632,6)
            line(listOf(11,4,21,4,11),984,80,390,6)
            line(v.getValue("score").toString().map { 26+it.digitToInt() },399,193,694,8)
            line(v.getValue("level").toString().map { 26+it.digitToInt() },984,193,300,8)
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        Window(c,art).panel(values)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        Window(c,art).title(mark)
    }
}
