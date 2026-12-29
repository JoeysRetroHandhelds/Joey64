package com.joeysretro.joey64.companion

import android.graphics.*

/** A fixed overhead view of the training floor, independent of the rotating camera. */
internal object CubeDuel {
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        fun box(l:Float,t:Float,r:Float,b:Float,color:Int) {
            p.color=color
            c.drawRect(l,t,r,b,p)
        }
        fun image(key:String,x:Float,y:Float,w:Float,h:Float) {
            p.color=Color.WHITE
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        val ink=0xff030610.toInt()
        box(-360f,0f,1600f,1080f,ink)
        for (i in -8..8) {
            val x=620f+52*i
            val color=if (i==0) 0xff23d73e.toInt() else 0xff097b28.toInt()
            box(x-1,210f,x+2,1042f,color)
            val y=626f+52*i
            box(204f,y-1,1036f,y+2,color)
        }
        fun position(key:String)=Float.fromBits(values.getValue(key))
        val x=List(2){620f+position("x$it")*.52f}
        val y=List(2){626f+position("z$it")*.52f}
        for (i in 0..1) {
            val color=if(i==0) 0xfffe3921.toInt() else 0xff1f9fff.toInt()
            val left=60f+i*580f
            val hp=position("hp$i").toInt()
            image("tag$i",left,21f,160f,100f)
            var number=hp
            var right=left+540f
            do {
                right-=86f
                image("d$i${number%10}",right,28f,86f,86f)
                number/=10
            } while(number>0)
            box(left,132f,left+540f,148f,0xff30384d.toInt())
            box(left,132f,left+.54f*hp,148f,color)
            // Keep the pins on the coordinates. Offset their flags in opposite
            // directions when the robots meet.
            val sign=if (y[i]<y[1-i] || y[0]==y[1] && i==0) -1f else 1f
            val label=y[i]+sign*64f
            val horizontal=label !in 204f..1038f
            val flagX=if (horizontal) x[i]+sign*82f else x[i]
            val flagY=if (horizontal) y[i] else label
            box(minOf(x[i],flagX)-3,minOf(flagY,y[i])-3,maxOf(x[i],flagX)+3,maxOf(flagY,y[i])+3,color)
            p.color=ink
            c.drawCircle(x[i],y[i],20f,p)
            p.color=color
            c.drawCircle(x[i],y[i],14f,p)
            image("tag$i",flagX-48f,flagY-30f,96f,60f)
        }
    }
}
