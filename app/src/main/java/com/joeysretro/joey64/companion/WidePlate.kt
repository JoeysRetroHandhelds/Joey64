package com.joeysretro.joey64.companion

import android.graphics.*

/** Fit a full 4:3 title. Extend only the outer ten texels, so no type repeats. */
internal object WidePlate {
    fun pack(pixels:IntArray,trimEdge:Boolean):Bitmap {
        require(pixels.size==320*240)
        val out=IntArray(512*304)
        for(y in 0 until 240) {
            if(trimEdge) {
                // The sky has a dark line in the outside column on each side.
                pixels[y*320]=pixels[y*320+1]
                pixels[y*320+319]=pixels[y*320+318]
            }
            pixels.copyInto(out,(32+y)*512+96,y*320,y*320+320)
        }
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
        extend(32*512+96,512,1,240,96)
        extend(32*512+415,512,-1,240,96)
        extend(32*512,1,512,512,32)
        extend(271*512,1,-512,512,32)
        return Bitmap.createBitmap(out,512,304,Bitmap.Config.ARGB_8888)
    }

    fun draw(c:Canvas,image:Bitmap) {
        val z=minOf(4.5f,c.clipBounds.width()/320f)
        val area=RectF(620-256*z,540-152*z,620+256*z,540+152*z)
        c.drawColor(Color.BLACK)
        c.drawBitmap(image,null,area,Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
