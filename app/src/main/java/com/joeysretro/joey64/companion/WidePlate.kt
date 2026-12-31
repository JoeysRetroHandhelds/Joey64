package com.joeysretro.joey64.companion

import android.graphics.*

/** Fit a full 4:3 title. Extend only the outer ten texels, so no type repeats. */
internal object WidePlate {
    fun pack(pixels:IntArray,trimEdge:Boolean):Bitmap {
        require(pixels.size==320*240)
        if(trimEdge) {
            for(y in 0 until 240) {
                // The sky has a dark line in the outside column on each side.
                pixels[y*320]=pixels[y*320+1]
                pixels[y*320+319]=pixels[y*320+318]
            }
        }
        return spread(pixels,320,240,96,32)
    }

    /** A title as tall as the page: carry its own scenery out to the sides. */
    fun sides(image:Bitmap):Bitmap {
        val pixels=IntArray(image.width*image.height)
        image.getPixels(pixels,0,image.width,0,0,image.width,image.height)
        return spread(pixels,image.width,image.height,SIDE,0)
    }

    const val SIDE=96

    private fun spread(pixels:IntArray,w:Int,h:Int,side:Int,end:Int):Bitmap {
        val wide=w+2*side
        val high=h+2*end
        val out=IntArray(wide*high)
        for(y in 0 until h) pixels.copyInto(out,(end+y)*wide+side,y*w,y*w+w)
        // A growing box filter softens the scenery away from the live area.
        fun extend(base:Int,along:Int,step:Int,len:Int,depth:Int) {
            val sums=Array(3) { IntArray(len+100) }
            for(d in 0 until depth) {
                val n=minOf(9,d/2)
                val radius=d/2+1
                for(i in -radius until len+radius) {
                    val pos=base+i.coerceIn(0,len-1)*along
                    var red=0
                    var green=0
                    var blue=0
                    for(k in 0..n) {
                        val pixel=out[pos+k*step]
                        red+=Color.red(pixel)
                        green+=Color.green(pixel)
                        blue+=Color.blue(pixel)
                    }
                    val j=i+radius
                    sums[0][j+1]=sums[0][j]+red
                    sums[1][j+1]=sums[1][j]+green
                    sums[2][j+1]=sums[2][j]+blue
                }
                val scale=maxOf(.4f,1-d/95f)/((2*radius+1)*(n+1))
                for(i in 0 until len) {
                    fun channel(s:IntArray)=((s[i+2*radius+1]-s[i])*scale).toInt().coerceIn(0,255)
                    out[base+i*along-(d+1)*step]=Color.rgb(channel(sums[0]),channel(sums[1]),channel(sums[2]))
                }
            }
        }
        extend(end*wide+side,wide,1,h,side)
        extend(end*wide+side+w-1,wide,-1,h,side)
        if(end>0) {
            extend(end*wide,1,wide,wide,end)
            extend((end+h-1)*wide,1,-wide,wide,end)
        }
        return Bitmap.createBitmap(out,wide,high,Bitmap.Config.ARGB_8888)
    }

    fun draw(c:Canvas,image:Bitmap) {
        val z=minOf(4.5f,c.clipBounds.width()/320f)
        val area=RectF(620-256*z,540-152*z,620+256*z,540+152*z)
        c.drawColor(Color.BLACK)
        c.drawBitmap(image,null,area,Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
