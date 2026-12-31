package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Path

@Suppress("UNUSED_PARAMETER")
internal object BaseArmory {
    private val shapes=java.util.WeakHashMap<Bitmap,Array<Path>>()

    // Read the two title display lists once. Keep projected faces as paths
    // so edges are rasterized at the display's resolution.
    private fun mesh(data:IntArray, vertex:Int, start:Int, end:Int,
                     scale:Float, cy:Float, front:Int):Array<Path> {
        fun byte(i:Int)=data[(204+i/192)*512+320+i%192] and 255
        fun short(i:Int)=(byte(i)*256+byte(i+1)).toShort().toInt()
        val paths=Array(3) { Path() }
        // Both checked display lists begin at their first vertex. The
        // European copy relocates the vertex buffers and the commands.
        var base=-1
        var offset=0
        for(i in start until end step 8) {
            val op=byte(i)
            if(op==1) {
                val address=byte(i+5)*65536+byte(i+6)*256+byte(i+7)
                if(base<0) base=address
                offset=vertex+address-base
            }
            if(op!=5 && op!=6) continue
            for(j in i until i+(if(op==6) 8 else 4) step 4) {
                val a=offset+byte(j+1)*8
                val b=offset+byte(j+2)*8
                val d=offset+byte(j+3)*8
                fun x(k:Int)=620f-short(k)*scale
                fun y(k:Int)=cy-short(k+2)*scale
                val z=maxOf(short(a+4),short(b+4),short(d+4))
                val layer=if(z<=front) 2 else if(z<0) 1 else 0
                val cross=(x(b)-x(a))*(y(d)-y(a))-(x(d)-x(a))*(y(b)-y(a))
                val second=if(cross>0) b else d
                val third=if(cross>0) d else b
                paths[layer].apply {
                    moveTo(x(a),y(a))
                    lineTo(x(second),y(second))
                    lineTo(x(third),y(third))
                    close()
                }
            }
        }
        return paths
    }

    // The backdrop uses double-height scanlines. Each half of the name has
    // its own palette and a different stride. Odd rows swap four-byte groups.
    fun compose(mark: Bitmap): Bitmap {
        require(mark.width==512 && mark.height==512)
        val data = IntArray(512*512)
        mark.getPixels(data,0,512,0,0,512,512)
        val result = IntArray(320*288)
        fun layer(column:Int, top:Int, width:Int, height:Int, palette:Int, x:Int, y:Int) {
            val colors = IntArray(256) {
                val at = (palette+it/64)*512+320+(it%64)*2
                val value = ((data[at] and 255) shl 8) or (data[at+1] and 255)
                fun channel(shift:Int) = ((value shr shift) and 31)*255/31
                if (value and 1==0) 0 else (0xff000000.toInt() or
                    (channel(11) shl 16) or (channel(6) shl 8) or channel(1))
            }
            for (j in 0 until height/2) for (i in 0 until width) {
                val row = j*2+1
                val color = colors[data[(top+row)*512+column+(i xor 4)] and 255]
                if (color!=0) result[(y+j)*320+x+i] = color
            }
        }
        layer(0,0,320,480,192,0,0)
        layer(320,0,120,96,196,27,240)
        layer(320,96,128,96,200,170,240)
        val bitmap=Bitmap.createBitmap(result,320,288,Bitmap.Config.ARGB_8888)
        val wheel=mesh(data,0,95*192,95*192+0xb30,.85f,520f,-38)
        val name=mesh(data,110*192,221*192,221*192+0x10c8,.295f,192f,-76)
        synchronized(shapes) { shapes[bitmap]=wheel+name }
        return bitmap
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(1)
        p.color = 0xff000000.toInt()
        c.drawRect(c.clipBounds.left.toFloat(),0f,c.clipBounds.right.toFloat(),1080f,p)
        p.isFilterBitmap = true
        val box=RectF(-100f,0f,1340f,1080f)
        val wall=android.graphics.Rect(0,0,320,240)
        c.drawBitmap(mark,wall,box,p)
        for(edge in listOf(-100f,1340f)) {
            c.save()
            c.scale(-1f,1f,edge,0f)
            c.drawBitmap(mark,wall,box,p)
            c.restore()
        }
        c.drawCenteredImage(mark,android.graphics.Rect(0,240,320,288),620f,780f,1280f,192f,p)
        val paths=synchronized(shapes) { shapes.getValue(mark) }
        val colors=intArrayOf(0xff251908.toInt(),0xffa56a0c.toInt(),0xffedac25.toInt(),
            0xff292629.toInt(),0xff765324.toInt(),0xffffbd19.toInt())
        for(i in paths.indices) {
            p.color=colors[i]
            c.drawPath(paths[i],p)
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(1)
        fun box(x: Float, y: Float, w: Float, h: Float, rgb: Long) {
            p.color = rgb.toInt()
            c.drawRect(x,y,x+w,y+h,p)
        }
        box(c.clipBounds.left.toFloat(),0f,(c.clipBounds.right-c.clipBounds.left).toFloat(),1080f,0xff0b1514)
        box(69f,55f,1102f,970f,0xff000000)
        p.isFilterBitmap = true
        for (i in 0..2) {
            val y = 30f+340*i
            c.drawBitmap(art.getValue("left"),null,RectF(0f,y,90f,y+340),p)
            c.drawBitmap(art.getValue("right"),null,RectF(1150f,y,1240f,y+340),p)
            val x = 90f+1060f*i/3
            val end = 90f+1060f*(i+1)/3
            c.drawBitmap(art.getValue("top"),null,RectF(x,0f,end,88f),p)
            c.drawBitmap(art.getValue("bottom"),null,RectF(x,992f,end,1080f),p)
        }
        box(616f,88f,8f,350f,0xff29554d)
        val clip = values.getValue("full")
        val step = minOf(30f,420f/clip)
        val shell = step*22/30
        for (j in 0 until clip) {
            box(353f-(clip*step-(step-shell))/2+j*step,347f,shell,39f,
                if (j<values.getValue("loaded")) 0xffffca2e else 0xff373931)
        }
        for (j in 0..3) box(111f,433f+169*j,1018f,6f,0xff29554d)
    }
}
