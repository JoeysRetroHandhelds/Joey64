package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object RelicBook {
    fun compose(mark: Bitmap): Bitmap {
        require(mark.width==480 && mark.height==963)
        val src = IntArray(480*963)
        mark.getPixels(src,0,480,0,0,480,963)
        fun byte(x:Int,y:Int) = src[y*480+x] and 255
        val out = IntArray(960*648)
        fun rgb(entry:Int, green:Int=255, blue:Int=255):Int {
            fun channel(shift:Int, tint:Int) = ((entry shr shift) and 31)*tint/31
            return 0xff000000.toInt() or (channel(11,255) shl 16) or
                (channel(6,green) shl 8) or channel(1,blue)
        }
        // Each painting tile starts at a 3600-byte stride. Only 40 by 36
        // pixels are displayed, with two-pixel halves exchanged on odd rows.
        for (tile in 0 until 108) for (y in 0 until 36) for (x in 0 until 40) {
            val at = 153*480+tile*3600+y*80+(x xor ((y and 1)*2))*2
            val color = rgb(((src[at] and 255) shl 8) or (src[at+1] and 255))
            val pos = (tile/12*36+y)*1920+(tile%12*40+x)*2
            out[pos]=color
            out[pos+1]=color
            out[pos+960]=color
            out[pos+961]=color
        }
        fun put(x:Int,y:Int,n:Int,palX:Int,palY:Int,shadow:Boolean) {
            val entry = (byte(palX,palY) shl 8) or byte(palX+1,palY)
            if (entry and 1==0) return
            val color = if (shadow) 0xff100c09.toInt() else if (n==2) rgb(entry,221,41) else rgb(entry)
            val l = if (shadow) x-8 else x
            val t = if (shadow) y+10 else y
            for (j in t until t+n) for (i in l until l+n) out[j*960+i] = color
        }
        for (shadow in listOf(true,false)) {
            for (y in 0 until 80) for (x in 0 until 288) {
                val index = byte(x xor ((y and 1)*4),y)
                put(66+x*3,34+y*3,3,x/16*16+index%8*2,80+index/8,shadow)
            }
            for (y in 0 until 40) for (x in 0 until 192) {
                val pair = byte((x/2) xor ((y and 1)*4),112+y)
                val index = if (x%2==0) pair shr 4 else pair and 15
                put(568+x*2,166+y*2,2,x/64*32+index*2,152,shadow)
            }
        }
        return Bitmap.createBitmap(out,960,648,Bitmap.Config.ARGB_8888)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(1)
        p.isFilterBitmap = true
        val l = c.clipBounds.left.toFloat()
        val r = c.clipBounds.right.toFloat()
        val paper=android.graphics.Rect(0,306,56,458)
        for(i in -6..5) for(j in 0..2) {
            val x=620+i*168f
            val y=j*456f
            c.save()
            c.scale(if(i%2==0) 1f else -1f,if(j%2==0) 1f else -1f,x+84,y+228)
            c.drawBitmap(mark,paper,RectF(x,y,x+168,y+456),p)
            c.restore()
        }
        p.color=0x50522b03.toInt()
        c.drawRect(l,0f,r,1080f,p)
        p.color=0xffffffff.toInt()
        val w = minOf(800f,(r-l)/2)
        val h = w*324/480
        c.drawBitmap(mark,null,RectF(620-w,540-h,620+w,540+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(1)
        p.isFilterBitmap = true
        fun box(l:Float,t:Float,r:Float,b:Float,color:Long) {
            p.color = color.toInt()
            c.drawRect(l,t,r,b,p)
        }
        box(c.clipBounds.left.toFloat(),0f,c.clipBounds.right.toFloat(),1080f,0xff28140b)
        box(31f,24f,1209f,1056f,0xff97642c)
        box(38f,31f,1202f,1049f,0xff100b07)
        box(59f,52f,1181f,1028f,0xff624317)
        box(62f,55f,1178f,1025f,0xff100b07)
        for ((i,key) in listOf("chest","idol","coins").withIndex()) {
            val y = 356f+i*263
            box(88f,y-132,1152f,y-129,0xff97642c)
            p.color = 0xff785125.toInt()
            c.drawCircle(187f,y,110f,p)
            p.color = 0xffddb975.toInt()
            c.drawCircle(187f,y,105f,p)
            val tile = art.getValue("@padded/"+key)
            val h = 72f*tile.height/tile.width
            val left = PageInk.start(tile,187f,144f)
            c.drawBitmap(tile,null,RectF(left,y-h,left+144f,y+h),p)
        }
    }
}
