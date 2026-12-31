package com.joeysretro.joey64.companion

import android.graphics.*

internal object LakeTime {
    private class Dawn(val c:Canvas) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun block(l:Int,t:Int,r:Int,b:Int,color:Int) {
            p.color=Color.BLACK or color
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun sky() {
            for (i in 0..159) {
                p.color=Color.rgb(88+i,122+i*2/3,174+i/4)
                c.drawRect(-360f,4f*i,1600f,4f*i+5,p)
            }
            p.color=Color.rgb(255,240,181)
            c.drawCircle(620f,470f,274f,p)
            for (x in -360..1600 step 19) {
                val distance=kotlin.math.abs(x-620)
                val h=distance/5+((x+360)*37%53)
                val color=if(distance>490) 0x233952 else 0x536687
                block(x,648-h/2,x+19,648,color)
                if (distance>455) {
                    val tree=Path().apply {
                        moveTo(x.toFloat(),650f)
                        lineTo(x+15f,650f-h)
                        lineTo(x+34f,650f)
                        close()
                    }
                    p.color=color or Color.BLACK
                    c.drawPath(tree,p)
                }
            }
            for(i in 0..110) {
                val y=640+i*4
                p.color=Color.rgb(58-i/3,113-i/2,158-i/2)
                c.drawRect(-360f,y.toFloat(),1600f,y+5f,p)
                val x=(i*i*13+17*i)%127-63+620
                if(i%3==0) block(x-162+i,y,x+175-i,y+3,0xe0c48a)
                val wave=(i*389)%1830-330
                block(wave,y,wave+115,y+2,0x6993ac)
            }
        }
    }

    fun title(c:Canvas,image:Bitmap)=with(Dawn(c)) {
        sky()
        c.drawCenteredImage(image,null,620f,128f,1120f,363f,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>)=with(Dawn(c)) {
        sky()
        c.drawBitmap(art.getValue("@padded/crest"),null,RectF(412f,72f,828f,552f),p)
        block(80,586,1160,938,0x09172c)
        block(89,595,1151,929,0xcf9c36)
        block(93,599,1147,925,0xffe9a1)
        block(98,604,1142,920,0x122345)
        val minutes=(Float.fromBits(values.getValue("progress"))*120).toInt()
        val time=(7+minutes/60).toString()+":"+(minutes%60).toString().padStart(2,'0')
        val row=PageStrip(c,p)
        fun stamp(key:String,x:Int,y:Int,scale:Int) {
            val im=art.getValue("@padded/"+key)
            val l=x-scale
            val t=y-scale+if(scale==30 && im.height==9) 19 else 0
            row.tile(im,l.toFloat(),t.toFloat(),scale*im.width.toFloat(),scale*im.height.toFloat())
        }
        stamp(time[0].toString(),158,642,30)
        stamp("colon",366,672,30)
        stamp(time[2].toString(),454,642,30)
        stamp(time[3].toString(),664,642,30)
        stamp("a",874,770,14)
        stamp("m",970,770,14)
        row.draw(620f)
    }
}
