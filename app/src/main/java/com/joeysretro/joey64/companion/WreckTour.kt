package com.joeysretro.joey64.companion

import android.graphics.*

internal object WreckTour {
    // Four quadrants on the title screen. Drop the eight rows of overscan at either end.
    fun pack(layers:Map<String,Bitmap>):Bitmap {
        val pixels=IntArray(400*240)
        for(i in 0..3) {
            val b=layers.getValue("q"+i)
            b.getPixels(pixels,200*(i%2)+48000*(i/2),400,0,if(i<2) 8 else 0,200,120)
        }
        // The game composites the sky and tower against black.
        for(i in pixels.indices) if(pixels[i] ushr 24==0) pixels[i]=-0x1000000
        return Bitmap.createBitmap(pixels,400,240,Bitmap.Config.ARGB_8888)
    }

    private class Street(val c:Canvas,val art:Map<String,Bitmap>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun box(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            p.color=rgb or -0x1000000
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun sprite(key:String,x:Int,y:Int,scale:Int,row:PageStrip?=null) {
            val b=art["@padded/"+key] ?: art.getValue(key)
            val w=b.width*scale*.5f
            val h=b.height*scale*.5f
            if (row == null) c.drawCenteredImage(b,null,x.toFloat(),y-h,2*w,2*h,p)
            else row.tile(b,x-w,y-h,2*w,2*h)
        }
        fun night() {
            box(-342,0,1582,1080,0x07031b)
            for(i in 0..3) {
                val x=620f+960*(i%2-1)
                val y=540f+614.4f*(i/2-1)
                c.drawBitmap(art.getValue("sky"+i),null,RectF(x,y,x+960,y+614.4f),p)
            }
        }
        fun sign(t:Int,b:Int) {
            for(x in intArrayOf(240,1000)) {
                box(x-30,b,x+30,1080,0x100c17)
                box(x-22,b,x+22,1080,0x493445)
                box(x-16,b,x+10,1080,0x271830)
            }
            box(26,t,1214,b,0x110916)
            box(32,t+6,1208,b-6,0x936356)
            box(37,t+11,1203,b-11,0x482937)
            box(66,t+40,1174,b-40,0x150e24)
            for(i in 0..23) for(y in intArrayOf(t+24,b-24)) {
                val x=68+i*48
                box(x-9,y-9,x+9,y+9,0xa14625)
                box(x-6,y-6,x+6,y+6,0xffcf64)
            }
            for(i in 1..11) for(x in intArrayOf(51,1189)) {
                val y=t+24+(b-t-48)*i/12
                box(x-6,y-6,x+6,y+6,0xffcf64)
            }
        }
        fun play(v:Map<String,Int>) {
            night()
            sign(184,894)
            box(66,224,1174,854,0x739dbc)
            val id=v.getValue("hero")-1
            sprite("name"+id,620,344,16)
            for(i in 0..1) {
                val y=465+i*78
                val n=v.getValue(if(i==0) "hp" else "charge")
                box(136,y,1104,y+72,0x737692)
                box(141,y+5,1099,y+67,0x353958)
                box(148,y+12,1092,y+60,0x060717)
                if(n>0) {
                    val edge=160+920*n/68
                    box(160,y+20,edge,y+52,if(i==0) 0x00da17 else 0xef12d7)
                    box(160,y+20,edge,y+26,if(i==0) 0x7fff81 else 0xff8efa)
                }
            }
            val lives=v.getValue("count")
            val row=PageStrip(c,p)
            sprite("head"+id,427,735,13,row)
            sprite((lives/10).toString(),668,735,16,row)
            sprite((lives%10).toString(),834,735,16,row)
            row.draw(620f)
        }
        fun title(mark:Bitmap) {
            box(-342,0,1582,1080,0x211132)
            for(i in -5..5) {
                val x=620+i*198
                val y=240+(i*i*83)%429
                box(x-95,y,x+95,1080,0x100c21)
                for(j in 0..20) for(k in -2..2) {
                    val l=x+34*k
                    val t=y+21+j*44
                    box(l-10,t,l+10,t+24,if((j*13+k*7+i)%5==0) 0xf3be75 else 0x292345)
                }
            }
            sign(154,926)
            c.drawBitmap(mark,null,RectF(70f,210f,1170f,870f),p)
        }
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        Street(c,art).play(values)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        Street(c,art).title(mark)
    }
}
