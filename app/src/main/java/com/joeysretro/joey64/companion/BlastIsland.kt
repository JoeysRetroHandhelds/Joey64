package com.joeysretro.joey64.companion

import android.graphics.*

internal object BlastIsland {
    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.shader = RadialGradient(620f,540f,770f,intArrayOf(0xff03103a.toInt(),0xff010414.toInt(),Color.BLACK),floatArrayOf(0f,.64f,1f),Shader.TileMode.CLAMP)
        c.drawRect(-342f,0f,1582f,1080f,p)
        p.shader = null
        val h = 570f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(50f,540f-h,1190f,540f+h),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, plane: IntArray) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff58b6fa.toInt(),0xff003796.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-342f,0f,1582f,1080f,p)
        p.shader = null
        for (i in 0..125) {
            val x = ((i*401)%2000)-370f
            val y = ((i*89)%1080).toFloat()
            p.color = if (i%3==0) 0x1433fbff else 0x10001b76
            c.drawOval(RectF(x,y,x+58f+i%7*13f,y+9f+i%11),p)
        }
        fun image(key: String, x: Float, y: Float, w: Float, h: Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),p)
        }
        p.alpha = 255
        val left = values.getValue("left")
        val right = values.getValue("right")
        val north = values.getValue("top")
        val bottom = values.getValue("bottom")
        val step = minOf(680f/(right-left+1),952f/(north-bottom+1))
        val oy = 524f + (north+bottom)*step/2
        val theme = values.getValue("theme")
        val first = plane.size-BlastBoard.EXTRA
        val last = first + values.getValue("cells")*BlastBoard.STEP
        // Rafts inset by 5% on each edge. Centre the visible outline when
        // only one of the two outer columns is made entirely of rafts.
        var west = Float.POSITIVE_INFINITY
        var east = Float.NEGATIVE_INFINITY
        for (i in first until last step BlastBoard.STEP) {
            val kind = plane[i+1] ushr 16
            if (kind==0) continue
            val u = (plane[i] ushr 24)*step
            val half = if (kind==9) step*.45f else (step+1)/2
            west = minOf(west,u-half)
            east = maxOf(east,u+half)
        }
        val ox = 410f - if (west.isFinite()) (west+east)/2 else (left+right)*step/2
        fun x(bits: Int) = ox + (values.getValue("columns")*.5f + Float.fromBits(bits)/200f)*step
        fun y(bits: Int) = oy - (values.getValue("rows")*.5f + Float.fromBits(bits)/200f)*step
        fun squareX(i: Int) = ox + (plane[i] ushr 24)*step
        fun squareY(i: Int) = oy - ((plane[i] ushr 16) and 255)*step
        val shore = art.getValue("floor"+theme*5)
        // Exposed edges go underneath neighbouring tiles, even around inlets.
        for (i in first until last step BlastBoard.STEP) {
            val kind = plane[i+1] ushr 16
            if (kind==0 || kind==9) continue
            val u = squareX(i)
            val v = squareY(i)+step/2
            c.drawBitmap(shore,Rect(0,11,32,32),RectF(u-step/2,v-1,u+step/2+1,v+step*.32f),p)
        }
        for (i in first until last step BlastBoard.STEP) {
            val kind = plane[i+1] ushr 16
            val key = BlastBoard.floor(kind,theme) ?: continue
            val u = squareX(i)
            val v = squareY(i)
            if (kind==9) {
                val half = step*.45f
                c.drawBitmap(shore,Rect(0,24,32,32),RectF(u-half,v-half,u+half,v+half),p)
            } else {
                c.save()
                if (kind in 10..13) c.rotate((kind-10)*90f,u,v)
                image(key,u,v,step+1,step+1)
                c.restore()
            }
        }
        fun marker(u: Float, v: Float, color: Int) {
            p.color = 0xff16234c.toInt()
            c.drawCircle(u,v,step*.287f,p)
            p.color = color
            c.drawCircle(u,v,step*.228f,p)
            p.color = 0xffed4011.toInt()
            c.drawCircle(u,v,step*.125f,p)
        }
        val playerX=x(values.getValue("x"))
        val playerY=y(values.getValue("z"))
        for (i in first until last step BlastBoard.STEP) {
            val tag = (plane[i+2]-values.getValue("delta")) and 0xffffff
            when (tag) {
                BlastBoard.SWITCH -> image("switch",squareX(i),squareY(i),step*.8f,step*.8f)
                BlastBoard.MINE -> image("mine",squareX(i),squareY(i),step*.46f,step*.46f)
                BlastBoard.PLAYER -> if (values["multi"]==1) marker(x(plane[i+4]),y(plane[i+5]),0xff63dfff.toInt())
                BlastBoard.PIECE -> {
                    val key = BlastBoard.piece(plane[i+3]-values.getValue("base")) ?: continue
                    val u = x(plane[i+4])
                    val v = y(plane[i+5])
                    if (key=="crate" || key=="belt" || key=="ice") {
                        image(key,u,v,step,step)
                        continue
                    }
                    p.color = 0x660c0821
                    c.drawOval(RectF(u-step*.39f,v+step*.15f,u+step*.39f,v+step*.43f),p)
                    p.color = 0xff130d24.toInt()
                    c.drawCircle(u,v,step*.397f,p)
                    c.save()
                    c.clipPath(Path().apply { addCircle(u,v,step*.368f,Path.Direction.CW) })
                    image(key,u,v,step*.765f,step*.765f)
                    c.restore()
                }
            }
        }
        marker(playerX,playerY,0xffffea43.toInt())
        fun word(text: String, y: Float, h: Float) {
            val strip = PageStrip(c,p)
            for ((i,ch) in text.withIndex()) {
                val key = "@padded/"+ch
                val im = art.getValue(key)
                val width = h*im.width/im.height
                strip.tile(im,i*h*.77f-width/2,y-h/2,width,h)
            }
            strip.draw(984f)
        }
        val fuse=values.getValue("fuse")
        val top=if (fuse>0) 303f else 445f
        image("@padded/banner",984f,top,427f,112f)
        word(values.getValue("seconds").toString().padStart(3,'0'),top+150f,143f)
        if (fuse>0) {
            word("FUSE",648f,85f)
            word(((fuse+29)/30).toString(),784f,148f)
        }
    }
}
