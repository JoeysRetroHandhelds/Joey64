package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

/** A fixed overhead view of the training floor, independent of the rotating camera. */
internal object CubeDuel {
    private const val side=1024
    private data class Vertex(val x:Int,val y:Int,val rgb:Int)

    // Training arena display lists load a 64-pixel repeat every 100 world units.
    // The five permanent wall matrices follow the tile in the verified snapshot.
    fun floor(data:ByteBuffer,offset:Int,tile:Bitmap):Bitmap {
        val texture=IntArray(64*64)
        tile.getPixels(texture,0,64,0,0,64,64)
        val pixels=IntArray(side*side) { i -> texture[(i/side%64)*64+i%64] }
        var at=offset
        for(count in intArrayOf(32,20,20,20,32)) {
            fun m(i:Int)=data.getShort(at+2*i).toInt()
            fun top(i:Int):Vertex {
                val pos=at+32+i*16
                val x=data.getShort(pos).toInt()
                val z=data.getShort(pos+4).toInt()
                val worldX=m(12)+x*m(0)+z*m(8)
                val worldZ=m(14)+x*m(2)+z*m(10)
                require(worldX in -799..799 && worldZ in -799..799)
                return Vertex((worldX+800)*side/1600,(worldZ+800)*side/1600,
                    (data.getInt(pos+12) ushr 8) or Color.BLACK)
            }
            for(i in 0 until count step 4) {
                if((i..i+3).any { data.getShort(at+34+it*16).toInt()!=120 }) continue
                // Same two triangles as the model's top quad, in plan view.
                val a=top(i)
                val b=top(i+1)
                val c=top(i+2)
                val d=top(i+3)
                if(count==32) {
                    triangle(pixels,a,d,b)
                    triangle(pixels,a,b,c)
                } else {
                    triangle(pixels,a,c,d)
                    triangle(pixels,a,b,c)
                }
            }
            at+=32+16*count
        }
        return Bitmap.createBitmap(pixels,side,side,Bitmap.Config.ARGB_8888)
    }

    private fun triangle(pixels:IntArray,a:Vertex,b:Vertex,c:Vertex) {
        val color=a.rgb
        fun edge(p:Vertex,q:Vertex,x:Int,y:Int)=(q.x-p.x)*(y-p.y)-(q.y-p.y)*(x-p.x)
        val sign=edge(a,b,c.x,c.y).compareTo(0)
        if(sign==0) return
        for(y in minOf(a.y,b.y,c.y)..maxOf(a.y,b.y,c.y)) {
            for(x in minOf(a.x,b.x,c.x)..maxOf(a.x,b.x,c.x)) {
                if(sign*edge(a,b,x,y)>=0 && sign*edge(b,c,x,y)>=0 && sign*edge(c,a,x,y)>=0)
                    pixels[y*side+x]=color
            }
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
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
        image("floor",204f,210f,832f,832f)
        // These two destructible crates are submitted ahead of the white walls.
        for(i in 0..1) {
            val model=if(i==0) 0x801744a8.toInt() else 0x80174b98.toInt()
            if(values["object0"]!=model && values["object1"]!=model) continue
            val left=620f+(values.getValue("crateX$i")-70)*.52f
            val top=626f+(values.getValue("crateZ$i")-70)*.52f
            image("crate",left,top,72.8f,72.8f)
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
            c.drawCenteredImage(art.getValue("tag$i"),null,flagX,flagY-30f,96f,60f,p)
        }
    }
}
