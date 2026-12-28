package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.*

internal object SkylineWeb {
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
        val dark=0x080f26
        val silver=0x82b5dd

        fun disc(x:Int,y:Int,r:Int,rgb:Int) {
            c.drawOval((x-r).toFloat(),(y-r).toFloat(),(x+r).toFloat(),(y+r).toFloat(),ink(rgb))
        }
        fun skyline() {
            gradient(0,1080,0xff151444.toInt(),0xffae4578.toInt())
            disc(170,184,101,0xffda94)
            disc(157,170,99,0xffefb7)
            for(i in 1..90) {
                val x=(i*229)%1920-340
                val y=i*173%510
                if((x-165)*(x-165)+(y-180)*(y-180)>130*130) disc(x,y,i%3+1,0xbebaf6)
            }
            for(layer in 0..1) {
                val w=if(layer==0) 98 else 154
                for(j in 0..20) {
                    val x=j*w-369
                    val top=if(layer==0) 382+(j*167)%316 else 597+(j*231+57)%312
                    val wall=if(layer==0) 0x342455 else 0x171b3a
                    rect(x,top,x+w,1080,wall)
                    rect(x+12,top-28,x+w-27,top,wall)
                    if(j%3==0) {
                        rect(x+25,top-109,x+29,top,wall)
                        disc(x+27,top-110,4,0xff455b)
                    }
                    rect(x+w-23,top,x+w,1080,if(layer==0) 0x231d41 else dark)
                    for(y in top+24..1080 step 46) for(dx in 14..w-42 step 30) {
                        val n=(j*31+y/7+dx*6)%9
                        if(n<6) rect(x+dx,y,x+dx+14,y+21,when(n) {
                            0 -> 0xffb55c
                            1,2 -> 0x90609d
                            else -> 0x524e80
                        })
                    }
                }
            }
            gradient(716,1080,0x00071028,0xaf050d21.toInt())
            for(side in intArrayOf(-1,1)) {
                val x=620+side*568
                rect(x-25,0,x+25,1080,dark)
                rect(x-17,0,x+17,1080,0x2e4967)
                rect(x-17,0,x-12,1080,silver)
                for(y in 19..1080 step 97) {
                    disc(x,y,8,dark)
                    disc(x,y-2,4,silver)
                }
            }
        }
        fun web() {
            val path=Path()
            fun pt(i:Int,r:Int):Pair<Float,Float> {
                val angle=i*PI/10
                return 620f+r*cos(angle).toFloat() to 540f+r*sin(angle).toFloat()
            }
            for(i in 0 until 20) {
                val (x,y)=pt(i,1000)
                val scale=min(568/abs(x-620),540/abs(y-540))
                path.moveTo(620f,540f)
                path.lineTo(620+(x-620)*scale,540+(y-540)*scale)
            }
            for(r in 120..504 step 96) {
                path.moveTo(620f+r,540f)
                for(i in 0 until 20) {
                    val (x,y)=pt(i+1,r)
                    val a=(i+.5)*PI/10
                    path.quadTo(620+r*.86f*cos(a).toFloat(),540+r*.86f*sin(a).toFloat(),x,y)
                }
            }
            p.style=Paint.Style.STROKE
            p.strokeWidth=8f
            c.drawPath(path,ink(dark))
            p.strokeWidth=3f
            c.drawPath(path,ink(0x93b9e0))
            p.style=Paint.Style.FILL
        }

        fun meters(hp:Int,fluid:Int) {
            disc(620,540,254,dark)
            disc(620,540,244,0x6986ad)
            disc(620,540,238,0x213a6a)
            disc(620,540,224,dark)
            // The two coloured bars meet at the same mask as on the HUD.
            rect(511,420,748,474,silver)
            disc(748,447,27,silver)
            rect(511,427,748,467,0x263755)
            disc(748,447,20,0x263755)
            rect(511,435,748,459,dark)
            rect(482,447,536,626,silver)
            disc(509,626,27,silver)
            rect(489,447,529,626,0x263755)
            disc(509,626,20,0x263755)
            rect(497,447,521,626,dark)
            val edge=566+178*hp/100
            for(x in 566 until edge) {
                val t=x-566
                val red=min(255,(178-t)*3)
                val green=min(245,52+t*2)
                rect(x,435,x+1,459,(red shl 16) or (green shl 8) or 46)
            }
            val level=626-124*fluid/4096
            rect(497,level,521,626,0x514ccb)
            rect(501,level,508,626,0x9fafff)
            sprite("mask",509,447,107)

        }

        fun reserves(count:Int) {
            val digits=count.toString().padStart(2,'0')
            val first=(art[digits[0].toString()]?.width ?: return)*7
            val second=(art[digits[1].toString()]?.width ?: return)*7
            val center=660
            sprite("pack",center-(first+second+32)/2,568,66)
            sprite(digits[0].toString(),center+(66-second)/2,568,84)
            sprite(digits[1].toString(),center+(66+first+32)/2,568,84)
            // Ten attachment points, filled clockwise from the top.
            for(i in 0 until 10) {
                val a=i*PI/5
                val x=620+(408*sin(a)).roundToInt()
                val y=540-(408*cos(a)).roundToInt()
                disc(x,y,86,dark)
                disc(x,y,78,if(i<count) 0xd7eeff else 0x485885)
                disc(x,y,71,if(i<count) 0x2c275d else dark)
                if(i<count) sprite("pack",x,y,104)
            }
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val hp=values["hp"] ?: return
        val fluid=values["fluid"] ?: return
        val stock=values["stock"] ?: return
        if(hp !in 1..100 || fluid !in 0..4096 || stock !in 0..10) return
        with(Window(c,art)) {
            skyline()
            web()
            meters(hp,fluid)
            reserves(stock)
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        // Original 512x240 pixels displayed at 4:3. Stop just before the baked prompt.
        val width=max(1080f*320/mark.height,c.clipBounds.width().toFloat())
        val dy=width*mark.height/640
        c.drawBitmap(mark,null,RectF(620-width/2,540-dy,620+width/2,540+dy),Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
