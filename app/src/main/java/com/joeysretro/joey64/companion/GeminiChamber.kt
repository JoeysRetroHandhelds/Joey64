package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object GeminiChamber {
    private class Bay(val c:Canvas,val art:Map<String,Bitmap>) {
        private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun rect(l:Int,t:Int,r:Int,b:Int,color:Long) {
            p.color=color.toInt()
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun tile(key:String,x:Int,y:Int,w:Int,h:Int,row:PageStrip?=null) {
            p.alpha=255
            val b=art.getValue(key)
            val padded=art["@padded/"+key]
            val dx=if (padded==null) 0f else w.toFloat()/b.width
            val dy=if (padded==null) 0f else h.toFloat()/b.height
            val image=padded ?: b
            if (row!=null) row.tile(image,x-dx,y-dy,w+2*dx,h+2*dy)
            else if (key=="cell" || key=="pistol") {
                val width=w+2*dx
                val start=PageInk.start(image,620f,width)
                c.drawBitmap(image,null,RectF(start,y-dy,start+width,y+h+dy),p)
            } else c.drawBitmap(image,null,RectF(x-dx,y-dy,x+w+dx,y+h+dy),p)
        }
        private fun beam(x:Int,y:Int,w:Int,h:Int) {
            rect(x-8,y-8,x+w+8,y+h+8,0xff0c172c)
            rect(x-4,y-4,x+w+4,y+h+4,0xff287fa2)
            rect(x,y,x+w,y+h,0xff86f7ff)
        }
        fun corridor() {
            rect(-342,0,1582,1080,0xff080d24)
            for (i in -2..2) {
                val x=620+i*500-244
                tile("vent",x,0,488,244)
                tile("rib",x,256,488,244)
                tile("door",x,512,488,244)
                tile("vent",x,768,488,244)
            }
            rect(-342,0,1582,1080,0x79030d27)
            // Nested bulkheads recede toward the central hatch.
            for (n in 0..3) {
                val w=intArrayOf(938,658,444,306)[n]
                val h=intArrayOf(714,533,396,298)[n]
                val y=434-h
                val x=620-w
                val end=620+w
                val bar=44-n*7
                for (side in listOf(x,end-bar)) {
                    rect(side-7,y,side+bar+7,y+2*h,0xff0b1027)
                    rect(side,y,side+bar,y+2*h,0xff415779)
                    rect(side,y,side+bar/4,y+2*h,0xff748cb0)
                    for (cy in listOf(434-h/2,434+h/2))
                        beam(side+bar/4,cy-h/6,bar/2,h/3)
                }
                for (top in listOf(y,y+2*h-bar)) {
                    rect(x-7,top-6,end+7,top+bar+6,0xff0b1027)
                    rect(x,top,end,top+bar,0xff334976)
                    rect(x,top,end,top+4,0xff7c96c1)
                    beam(620-w/3,top+bar/4,2*w/3,bar/2)
                }
            }
            rect(337,159,903,709,0xff0c162b)
            tile("light",350,164,540,270)
            tile("door",350,435,540,270)
            rect(337,159,903,709,0x43010c29)
            rect(337,419,903,449,0xff111a34)
            rect(337,425,903,443,0xff3b4d79)
            rect(337,425,903,429,0xff879cbc)
            rect(-342,0,1582,1080,0x4d000320)
            p.shader=android.graphics.LinearGradient(0f,425f,0f,755f,0x000316,0xff000316.toInt(),android.graphics.Shader.TileMode.CLAMP)
            c.drawRect(-342f,425f,1582f,1080f,p)
            p.shader=null
        }
        fun case(inset:Int,color:Long) {
            val l=120f+inset
            val r=1120f-inset
            val t=80f+inset
            val b=1000f-inset
            val cut=128f-inset*.58f
            val shape=Path().apply {
                moveTo(l,t); lineTo(r,t); lineTo(r,b-cut)
                lineTo(r-cut,b); lineTo(l,b); close()
            }
            p.color=color.toInt()
            c.drawPath(shape,p)
        }
        fun count(n:Int,cx:Int) {
            val text=n.toString().padStart(3,'0')
            val row=PageStrip(c,p)
            for ((i,ch) in text.withIndex()) tile(ch.toString(),i*112,724,100,100,row)
            row.draw(cx.toFloat())
        }
    }

    fun background(c:Canvas,art:Map<String,Bitmap>) = Bay(c,art).corridor()

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        // Solo uses save+0x15c and four 0x76-byte records. Always show
        // the pistol slot, even while another weapon is selected.
        val actor=values.getValue("actor")
        val ammo=values.getValue("ammo$actor")
        val max=values.getValue("max$actor")
        if (max !in 1..999 || ammo !in 0..max) return
        with(Bay(c,art)) {
            corridor()
            case(-10,0xff040c21)
            case(0,0xff44719a)
            case(8,0xffa2d7fb)
            case(15,0xff315078)
            case(32,0xff142638)
            case(42,0xff45bad7)
            case(49,0xff03122b)
            rect(180,144,1060,672,0xff136884)
            rect(186,150,1054,666,0xff04233d)
            for (i in 0..10) {
                rect(190,166+46*i,1050,168+46*i,0xff0d4058)
            }
            for (x in listOf(208,966)) {
                tile("tube",x,174,66,132)
                tile("plate",x,375,66,66)
                tile("tube",x,510,66,132)
                for (y in listOf(174,306,375,441,510,642)) rect(x-3,y-4,x+69,y+4,0xff41869a)
            }
            tile("pistol",350,210,576,396)
            count(ammo,380)
            count(max,860)
            tile("cell",572,720,96,108)
            rect(272,851,968,930,0xff001421)
            for (i in 0..9) {
                val x=282+i*68
                val lit=ammo*10>max*i
                rect(x,860,x+64,920,if (lit) 0xff129f6b else 0xff15364b)
                rect(x+4,864,x+60,904,if (lit) 0xff3bfe69 else 0xff22506a)
                rect(x+4,864,x+60,871,if (lit) 0xffb9ffaa else 0xff45738b)
            }
        }
    }
}
