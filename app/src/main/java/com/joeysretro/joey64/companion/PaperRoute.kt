package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object PaperRoute {
    fun compose(mark: Bitmap): Bitmap {
        require(mark.width==320 && mark.height==65)
        val src = IntArray(320*65)
        mark.getPixels(src,0,320,0,0,320,65)
        val out = IntArray(322*130)
        for (tile in 0..9) for (y in 0..63) for (x in 0..63) {
            val pair = src[y*320+tile*32+x/2]
            val index = if (x%2==0) (pair shr 4) and 15 else pair and 15
            val at = 64*320+tile*32+index*2
            val n = ((src[at] and 255) shl 8) or (src[at+1] and 255)
            if (n and 1==0) continue
            fun channel(shift:Int) = ((n shr shift) and 31)*255/31
            out[(tile/5*64+64-y)*322+tile%5*64+x+1] =
                0xff000000.toInt() or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        return Bitmap.createBitmap(out,322,130,Bitmap.Config.ARGB_8888)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(1)
        fun land(color:Long, vararg coords:Int) {
            p.color=color.toInt()
            val path = android.graphics.Path()
            path.moveTo(coords[0].toFloat(),coords[1].toFloat())
            for (i in 2 until coords.size step 2) path.lineTo(coords[i].toFloat(),coords[i+1].toFloat())
            path.close()
            c.drawPath(path,p)
        }
        val l=c.clipBounds.left
        val r=c.clipBounds.right
        p.color=0xff82cbf4.toInt()
        c.drawRect(l.toFloat(),0f,r.toFloat(),1080f,p)
        p.color=0xffffbd28.toInt()
        c.drawCircle(930f,154f,99f,p)
        land(0xff14805a,l,398,112,295,771,377,1071,273,r,311,r,1080,l,1080)
        land(0xff075946,l,603,280,540,777,638,r,470,r,1080,l,1080)
        land(0xffbba782,l,754,r,754,r,847,l,847)
        land(0xff53545b,l,815,r,815,r,1080,l,1080)
        p.color=0xfff0d575.toInt()
        for (i in -4..4) c.drawRect(530f+i*312,945f,710f+i*312,975f,p)
        p.isFilterBitmap=true
        val w = minOf(716f,(r-l-96)/2f)
        c.drawBitmap(mark,null,RectF(620-w,530-w*.4f,620+w,530+w*.4f),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(1)
        p.isFilterBitmap = true
        fun panel(x:Float,y:Float,w:Float,h:Float,color:Long) {
            p.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,36f,36f,p)
        }
        panel(c.clipBounds.left-40f,-40f,c.clipBounds.right-c.clipBounds.left+80f,1160f,0xff10233a)
        panel(14f,33f,741f,1014f,0xffda4742)
        panel(23f,42f,723f,996f,0xff0b1019)
        for (i in 0..2) {
            panel(773f,33f+344*i,453f,326f,0xff4c97ac)
            panel(782f,42f+344*i,435f,308f,0xff0b1019)
        }
        p.color = 0xff58928c.toInt()
        c.drawCircle(385f,530f,355f,p)
        p.color = 0xff2c6668.toInt()
        c.drawCircle(385f,530f,347f,p)
        // Keep the native radar's projection, scaling the art and positions together.
        val street = art.getValue("radar")
        val radar = RectF(181.57f,326.57f,588.43f,733.43f)
        val scale = if ("alphavilleRoute" in values) {
            // Alphaville stores the road sideways, with ten world units per texel.
            c.save()
            c.rotate(-90f,385f,530f)
            c.drawBitmap(street,null,radar,p)
            c.restore()
            radar.width()/640f
        } else {
            c.drawBitmap(street,null,radar,p)
            .89f
        }
        fun marker(x:Int,y:Int,r:Float,color:Long) {
            val u = 385f-x*scale
            val v = 530f-y*scale
            p.color = 0xff051426.toInt()
            c.drawCircle(u,v,r+4,p)
            p.color = color.toInt()
            c.drawCircle(u,v,r,p)
        }
        for (i in 0 until 6) {
            val done = values.getValue("done$i")!=0
            marker(values.getValue("stopX$i"),values.getValue("stopY$i"),17f,
                if (done) 0xff64828a else 0xffffe674)
        }
        marker(values.getValue("bikeX"),values.getValue("bikeY"),24f,0xff53edff)
    }
}

