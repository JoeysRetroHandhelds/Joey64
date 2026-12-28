package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.*

internal object ParkGuide {
    private class Book(val c:Canvas) {
        val pen=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val plum=0x332047
        val cream=0xfff3c8

        fun ink(color:Int):Paint {
            pen.color=color or -0x1000000
            return pen
        }

        fun block(x:Int,y:Int,w:Int,h:Int,color:Int) {
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),ink(color))
        }

        fun dot(x:Int,y:Int,r:Int,color:Int) {
            c.drawOval((x-r).toFloat(),(y-r).toFloat(),(x+r).toFloat(),(y+r).toFloat(),ink(color))
        }

        fun star(x:Int,y:Int,r:Int,color:Int) {
            val path=Path()
            for(i in 0..9) {
                val radius=if (i%2==0) r.toDouble() else r*.48
                val a=i*PI/5
                val u=(x+radius*sin(a)).toFloat()
                val v=(y-radius*cos(a)).toFloat()
                if(i==0) path.moveTo(u,v) else path.lineTo(u,v)
            }
            path.close()
            c.drawPath(path,ink(color))
        }

        fun fabric() {
            block(-340,0,1920,1080,0x315384)
            for (i in -7..7) for (j in 0..8) {
                val x=620+i*142
                val y=12+j*134
                dot(x,y,44,0x4475a1)
                dot(x,y,37,0x315384)
                star(x,y,30,0x4475a1)
                dot(x+71,y+15,9,0x779ebd)
            }
        }

        fun picture(b:Bitmap,l:Int,t:Int,w:Int,h:Int) {
            c.drawBitmap(b,null,RectF(l.toFloat(),t.toFloat(),(l+w).toFloat(),(t+h).toFloat()),ink(cream))
        }

        fun ticket(x:Int,key:String,count:Int,art:Map<String,Bitmap>) {
            val gold=key=="yellow"
            val paper=if(gold) 0xffd94e else 0xf45660
            val edge=if(gold) 0xa95b14 else 0x8c283e
            block(x-255,832,510,190,plum)
            block(x-247,840,494,174,paper)
            block(x-235,851,470,152,edge)
            block(x-230,856,460,142,paper)
            for(d in intArrayOf(-1,1)) {
                dot(x+d*255,927,10,plum)
                dot(x+d*255,927,6,0x694e86)
            }
            for(j in 0..6) block(x-120,863+j*20,5,11,edge)
            star(x-175,927,39,edge)
            star(x-175,927,28,cream)
            block(x-100,864,314,126,plum)
            val text=count.toString()
            val digits=text.map { art.getValue(key+it) }
            val height=min(89f,280f/(digits.sumOf { it.width.toDouble()/it.height }+.1*(digits.size-1)).toFloat())
            val widths=digits.map { height*it.width/it.height }
            val gap=height*.1f
            // Five cartridge glyphs end in one transparent column.
            val trailing=if (text.last() in "03457") height/digits.last().height else 0f
            var left=x+57-(widths.sum()+gap*(digits.size-1)-trailing)/2
            digits.forEachIndexed { i,b ->
                val image=art["@padded/"+key+text[i]] ?: b
                val pad=if(image===b) 0f else height/b.height
                c.drawBitmap(image,null,RectF(left-pad,927-height/2-pad,left+widths[i]+pad,927+height/2+pad),pen)
                left+=widths[i]+gap
            }
        }
    }

    fun title(c:Canvas,mark:Bitmap) = with(Book(c)) {
        fabric()
        block(-120,0,1480,1080,plum)
        block(-110,0,1460,1080,cream)
        picture(mark,-100,0,1440,1080)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) = with(Book(c)) {
        fabric()
        block(61,26,1118,1032,plum)
        block(71,36,1098,1012,cream)
        block(83,48,1074,984,0xffce91)
        for (x in intArrayOf(97,1123)) for (y in 64..770 step 54) dot(x+10,y+12,8,0xb66962)
        block(128,54,984,744,plum)
        block(134,60,972,732,cream)
        picture(art.getValue("park"+values.getValue("hub")),140,66,960,720)
        block(71,808,1098,240,0x694e86)
        block(71,808,1098,9,plum)
        for (x in 84..1148 step 28) block(x,1032,16,5,0xecc3a2)
        ticket(352,"yellow",values.getValue("yellow"),art)
        ticket(888,"red",values.getValue("red"),art)
    }
}
