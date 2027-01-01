package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object NeonRoute {
    // The HUD fits the two world extents into a 56-pixel square with integer
    // margins. Only the horizontal axis reverses on a mirrored course.
    internal class Track(row: Map<String,Int>) {
        private val x = row.getValue("minX")
        private val z = row.getValue("minZ")
        private val dx = row.getValue("maxX")-x
        private val dz = row.getValue("maxZ")-z
        private val mirror = row.getValue("mirror") == 1
        init { require(dx > 0 && dz > 0) }
        private val width = 56*dx/maxOf(dx,dz)
        private val height = 56*dz/maxOf(dx,dz)
        fun column(px: Float): Float {
            val distance = (px-x)*width/dx
            return (64-width)/2 + if (mirror) distance else width-1-distance
        }
        fun line(pz: Float) = (64-height)/2 + (pz-z)*height/dz
        val margin = ((56-height)/8*4).coerceAtMost(12)
    }

    fun valid(row: Map<String,Int>): Boolean {
        val track = Track(row)
        return (0..5).all {
            track.column(Float.fromBits(row.getValue("x$it"))) in 0f..64f &&
                track.line(Float.fromBits(row.getValue("z$it"))) in track.margin.toFloat()..(64f-track.margin)
        }
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val edge = c.clipBounds
        p.color = 0xff060920.toInt()
        c.drawRect(edge.left.toFloat(),0f,edge.right.toFloat(),1080f,p)
        val half = (540f*mark.width/mark.height).toInt().toFloat()
        c.drawBitmap(mark,null,RectF(620f-half,0f,620f+half,1080f),p)
        if (edge.right > 620+half) {
            for (i in -2 until 112) {
                p.color = ((255-i.coerceAtLeast(0)*255/112) shl 24) or 0x060920
                c.drawRect(620f-half+i,0f,621f-half+i,1080f,p)
                c.drawRect(619f+half-i,0f,620f+half-i,1080f,p)
            }
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val navy = 0xff080b25.toInt()
        val cyan = 0xff51edff.toInt()
        val amber = 0xffffb529.toInt()
        fun box(x: Float,y: Float,w: Float,h: Float,color: Int) {
            p.color = color
            c.drawRect(x,y,x+w,y+h,p)
        }
        val edge = c.clipBounds
        box(edge.left.toFloat(),0f,(edge.right-edge.left).toFloat(),1080f,navy)
        for (i in -14..14) {
            val x = 620f+i*75
            val y = 689f-(i*i*71)%480
            box(x,y,69f,1080-y,0xff192052.toInt())
            for (j in 0..20) {
                if (y+24*j>1060) break
                box(x+9,y+10+24*j,51f,5f,if ((i+j)%4==0) 0xff684e7c.toInt() else 0xff344180.toInt())
            }
        }
        box(42f,34f,1156f,1012f,cyan)
        box(49f,41f,1142f,998f,navy)
        for (i in 1..15) box(50+i*71f,42f,2f,737f,0xff122047.toInt())
        for (i in 1..10) box(50f,42+i*70f,1140f,2f,0xff122047.toInt())
        val track = Track(values)
        val crop = Rect(0,track.margin,64,64-track.margin)
        val scale = 633.6f / (crop.bottom-crop.top)
        val half = 32*scale
        val course = art.getValue("course")
        val left = PageInk.start(course,620f,2*half,crop)
        c.drawBitmap(course,crop,RectF(left,83.2f,left+2*half,716.8f),p)
        val ax = FloatArray(6) { left+track.column(Float.fromBits(values.getValue("x$it")))*scale }
        val ay = FloatArray(6) { 400+(track.line(Float.fromBits(values.getValue("z$it")))-32)*scale }
        val xs = ax.copyOf()
        val ys = ay.copyOf()
        // Keep the player fixed. Give clustered rivals short leaders to the exact locations.
        for (i in 1..5) {
            var best = Float.MAX_VALUE
            for (u in -7..7) for (v in -7..7) {
                val dist = (u*u+v*v).toFloat()
                if (dist>=best) continue
                val x = ax[i]+u*28
                val y = ay[i]+v*28
                if (x !in 88f..1152f || y !in 80f..740f) continue
                if ((0 until i).any { j ->
                    val dx = x-xs[j]
                    val dy = y-ys[j]
                    dx*dx+dy*dy < if (j==0) 4356f else 3136f
                }) continue
                best = dist
                xs[i] = x
                ys[i] = y
            }
            p.color = amber
            p.strokeWidth = 5f
            c.drawLine(ax[i],ay[i],xs[i],ys[i],p)
        }
        for (i in 5 downTo 0) {
            val x = xs[i]
            val y = ys[i]
            val size = if (i==0) 35f else 23f
            p.color = navy
            c.drawCircle(x,y,size+3,p)
            p.color = if (i==0) cyan else amber
            c.drawCircle(x,y,size,p)
            val r = if (i==0) 25f else 22f
            c.drawBitmap(art.getValue(if (i==0) "player" else "rival"),null,RectF(x-r,y-r,x+r,y+r),p)
        }
        box(49f,780f,1142f,6f,cyan)
        for (i in 0..5) {
            val x = 620f+(i-2.5f)*184
            val active = i==values.getValue("rank0")
            box(x-82,815f,164f,192f,if (active) cyan else 0xff263875.toInt())
            box(x-75,822f,150f,178f,if (active) 0xff0c3469.toInt() else navy)
            val number = art.getValue("place$i")
            val half = 61f*number.width/number.height
            c.drawCenteredImage(number,null,x,847f,2*half,122f,p)
            if (active) box(x-51,979f,102f,10f,cyan)
        }
    }
}
