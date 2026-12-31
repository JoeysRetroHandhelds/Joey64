package com.joeysretro.joey64.companion

import android.graphics.*

internal object CrayonDuel {
    fun title(c:Canvas,image:Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun layer(src: Rect, dst: RectF) = c.drawBitmap(image, src, dst, p)
        c.drawColor(0xff558ee0.toInt())
        for (i in 0..17) {
            p.color = Color.rgb(45 + 8*i, 94 + 7*i, 197 + 3*i)
            c.drawRect(0f, i*60f, 1240f, i*60f+60f, p)
        }
        layer(Rect(160,124,288,164), RectF(36f,24f,548f,184f))
        layer(Rect(288,124,416,172), RectF(720f,414f,1232f,606f))
        c.drawCenteredImage(image,Rect(0,124,160,196),620f,522f,1240f,558f,p)
        c.drawCenteredImage(image,Rect(0,0,464,124),620f,148f,1206f,322f,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun piece(key:String,x:Int,y:Int,w:Int,h:Int) {
            c.drawBitmap(art.getValue(key),null,RectF(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat()),p)
        }
        if ("band" in art) {
            for (i in 0..4) {
                for (j in 0..2) piece("wall",272*i,256*j+124,273,257)
                piece("band",272*i,0,273,136)
                piece("rail",272*i,813,273,136)
                piece("floor",272*i,944,273,136)
            }
            for (x in intArrayOf(0,588,1176)) piece("panel",x,136,64,678)
            piece("stars",460,961,320,106)
            piece("plant",0,718,168,168)
            piece("comet",1050,155,190,143)
        } else {
            for (i in 0..4) {
                piece("wall",248*i,0,249,946)
                piece("grass",248*i,945,249,248)
            }
            for (j in 0..3) piece("crate",0,j*237,237,238)
            for (j in 0..1) piece("post",219,j*473,118,474)
        }
        c.drawColor(0x660e091d)
        for (side in 0..1) {
            val center=330f+580*side
            val id=v.getValue("fighter$side")
            fun stamp(key:String,w:Float,h:Float,y:Float,src:Rect?=null) {
                c.drawCenteredImage(art.getValue(key),src,center,y,w,h,p)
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
                val name=PageStrip(c,p)
                for (i in 0..7) {
                    val x=i%2*32
                    name.tile(art.getValue("name0"),0f,665f+12*i,384f,12f,Rect(x,i/2,x+32,i/2+1))
                }
                name.draw(center)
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
