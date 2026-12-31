package com.joeysretro.joey64.companion

import android.graphics.*

internal object AlpineRace {
    private class Slope(val c:Canvas) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        fun shape(rgb:Int,vararg xy:Int) {
            val path=Path()
            path.moveTo(xy[0].toFloat(),xy[1].toFloat())
            for (i in 2 until xy.size step 2) path.lineTo(xy[i].toFloat(),xy[i+1].toFloat())
            path.close()
            p.color=Color.BLACK or rgb
            c.drawPath(path,p)
        }

        fun mountain(x:Int,y:Int,h:Int) {
            shape(0x4861a1,x-h,y+h,x,y,x+h,y+h)
            shape(0x8baee0,x-h,y+h,x,y,x-h/6,y+h/2,x+20,y+h/3,x-h/4,y+h)
            shape(0xe0f4ff,x-h/2,y+h/2,x,y,x+h/3,y+h/3,x+16,y+h/6,
                x+45,y+h/3,x-12,y+h/5,x-h/4,y+h/2,x-h/5,y+h/4)
        }

        fun scene() {
            for (i in 0..95) {
                p.color=Color.rgb(21+i,38+i,108+i)
                c.drawRect(-360f,i*9f,1600f,i*9f+10,p)
            }
            for (i in -2..3) mountain(113+i*384,333+i*i*38,522)
            mountain(-68,238,665)
            mountain(1260,305,601)
            shape(0xb1d5ef,-360,677,623,829,1600,640,1600,1080,-360,1080)
            shape(0xf4fbff,-360,945,1600,718,1600,1080,-360,1080)
            for (side in listOf(-1,1)) {
                val x=620+side*486
                shape(0x9eb8da,x-13,953,x+13,953,x+side*188+29,1080,x+side*188-29,1080)
                shape(0x283a6b,x-6,743,x+6,743,x+6,960,x-6,960)
                shape(if(side<0) 0xe61039 else 0x184cd2,x,744,x-side*115,777,x,810)
            }
        }

        fun sign(x:Int,y:Int,w:Int,h:Int) {
            fun face(inset:Int,rgb:Int) {
                val l=x+inset
                val r=x+w-inset
                val t=y+inset
                val b=y+h-inset
                shape(rgb,l+26,t,r,t,r-26,b,l,b)
            }
            face(0,0x101436)
            face(7,0xe3f4ff)
            face(13,0x617cc0)
            face(22,0x131f51)
        }
    }

    fun title(c:Canvas,image:Bitmap)=with(Slope(c)) {
        scene()
        val start=PageInk.start(image,620f,1216f)
        c.drawBitmap(image,null,RectF(start,4f,start+1216f,916f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>)=with(Slope(c)) {
        scene()
        val row=PageStrip(c,p)
        fun stamp(name:String,x:Int,y:Int,unit:Int,width:Int,height:Int) {
            val left=x-unit
            val top=y-unit
            val im=art.getValue("@padded/"+name)
            row.tile(im,left.toFloat(),top.toFloat(),(width+2)*unit.toFloat(),(height+2)*unit.toFloat())
        }
        sign(148,104,944,369)
        val seconds=values.getValue("seconds")
        stamp("clock"+seconds/10,228,184,14,32,16)
        stamp("clock"+seconds%10,648,184,14,32,16)
        row.draw(620f)
        sign(47,499,454,211)
        stamp("place"+values.getValue("rank"),106,552,7,48,16)
        row.draw(274f)
        sign(504,499,689,211)
        val digits=values.getValue("speed").toString()
        var x=849-(digits.length*92+28+35*7)/2
        for (digit in digits) {
            stamp(digit.toString(),x,577,7,16,8)
            x+=92
        }
        stamp("unit",x+28,577,7,48,8)
        row.draw(848.5f)
    }
}
