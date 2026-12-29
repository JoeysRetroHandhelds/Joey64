package com.joeysretro.joey64.companion

import android.graphics.*

internal object CrayonDuel {
    fun title(c:Canvas,image:Bitmap) {
        c.drawColor(Color.BLACK)
        c.drawBitmap(image,null,RectF(17f,379f,1223f,701f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        c.drawColor(0xff201e2a.toInt())
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        for (side in 0..1) {
            val center=330f+580*side
            val id=v.getValue("fighter$side")
            fun stamp(key:String,w:Float,h:Float,y:Float,src:Rect?=null) {
                c.drawBitmap(art.getValue(key),src,RectF(center-w/2,y,center+w/2,y+h),p)
            }
            stamp("tag$side",176f,88f,62f)
            // The portrait tiles are stored bottom row first.
            c.save()
            c.translate(0f,802f)
            c.scale(1f,-1f)
            stamp("face$side",480f,432f,185f)
            c.restore()
            // The short left names are 32 pixels across, packed two rows per
            // line of the wide name slot. Keep their original row stride.
            if (side==0 && id!=9) {
                for (i in 0..7) {
                    val x=i%2*32
                    stamp("name0",384f,12f,665f+12*i,Rect(x,i/2,x+32,i/2+1))
                }
            } else {
                val w=if (id==9) 40 else 32
                val h=if (id==0) 8 else 9
                stamp("name$side",12f*w,12f*h,665f,Rect(0,0,w,h))
            }
            stamp("frame",480f,80f,857f,Rect(9,1,69,9))
            // Each colour covers half the life counter, draining towards the portrait side.
            val hp=v.getValue("life$side")
            fun meter(key:String,amount:Int) {
                val width=3f*amount.coerceIn(0,160)
                if (width==0f) return
                val left=if (side==0) center-240f else center+240f-width
                c.drawBitmap(art.getValue(key),Rect(6,3,70,7),RectF(left,877f,left+width,917f),p)
            }
            meter("red",160)
            meter("yellow",hp)
            meter("green",hp-160)
        }
    }
}
