package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.cos
import kotlin.math.sin

internal object OverdriveTracker {
    // The second season reuses the five courses. The extra event has its own model.
    fun route(course: Int): Int {
        require(course in 0..10)
        return if (course == 10) 5 else course % 5
    }

    private val centers = java.util.WeakHashMap<Bitmap, Float>()

    private fun top(route: Bitmap): Float = synchronized(centers) {
        centers.getOrPut(route) {
            val ink = requireNotNull(PageInk.measure(route.height,route.width) { y,x -> route.getPixel(x,y) })
            367f - (ink.start + ink.end)*route.height*4
        }
    }

    private const val black = 0xff080d14.toInt()
    private const val silver = 0xffd5e4ea.toInt()
    private const val orange = 0xffff871b.toInt()

    private fun skin(c: Canvas,p: Paint) {
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff586572.toInt(),0xff141922.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        for (s in listOf(-1f,1f)) {
            c.save()
            c.translate(620f,540f)
            c.scale(s,1f)
            for (i in -5..5) {
                p.color = black
                val y = i*120f
                c.drawPath(Path().apply {
                    moveTo(490f,y)
                    lineTo(960f,y-158f)
                    lineTo(960f,y-129f)
                    lineTo(490f,y+28f)
                    close()
                },p)
                p.color = silver
                c.drawCircle(666f,y-14f,7f,p)
            }
            c.restore()
        }
    }

    private fun glass(c: Canvas,p: Paint,x: Float,y: Float,w: Float,h: Float) {
        for ((d,colour) in listOf(0f to black,6f to silver,13f to 0xff66707b.toInt(),23f to black)) {
            val u = w-d
            val v = h-d
            val r = 68f-d*.5f
            p.color = colour
            c.drawPath(Path().apply {
                moveTo(x-u+r,y-v)
                lineTo(x+u-r,y-v)
                lineTo(x+u,y-v+r)
                lineTo(x+u,y+v-r)
                lineTo(x+u-r,y+v)
                lineTo(x-u+r,y+v)
                lineTo(x-u,y+v-r)
                lineTo(x-u,y-v+r)
                close()
            },p)
        }
    }

    private fun wings(c: Canvas,p: Paint,y: Float) {
        for (s in listOf(-1f,1f)) {
            c.save()
            c.translate(620f,y)
            c.scale(s,1f)
            p.color = orange
            for (i in 0..2) {
                val end = 462f-i*91
                val v = 16f*i
                c.drawPath(Path().apply {
                    moveTo(42f,v)
                    lineTo(end,v)
                    lineTo(end-57f,v+10f)
                    lineTo(42f,v+10f)
                    close()
                },p)
            }
            c.restore()
        }
        p.color = silver
        c.drawPath(Path().apply {
            moveTo(620f,y-23f)
            lineTo(651f,y+21f)
            lineTo(620f,y+65f)
            lineTo(589f,y+21f)
            close()
        },p)
    }

    fun title(c: Canvas,mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        skin(c,p)
        glass(c,p,620f,540f,613f,369f)
        wings(c,p,267f)
        wings(c,p,771f)
        p.color = Color.WHITE
        val h = 528f*mark.height/mark.width
        val start = PageInk.start(mark,620f,1056f)
        c.drawBitmap(mark,null,RectF(start,540f-h,start+1056f,540f+h),p)
    }

    fun draw(c: Canvas,art: Map<String,Bitmap>,values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        skin(c,p)
        val index = route(values.getValue("course"))
        glass(c,p,620f,367f,612f,if (index == 3) 361f else 342f)
        for (i in -10..10) {
            val x = 620f+i*52
            p.color = 0xff18313a.toInt()
            c.drawRect(x-1f,61f,x+1f,673f,p)
            if (i in -5..5) c.drawRect(50f,366f+i*52,1190f,368f+i*52,p)
        }
        p.color = Color.WHITE
        val route = art.getValue("route$index")
        val start = PageInk.start(route,620f,1040f)
        val top = top(route)
        c.drawBitmap(route,null,RectF(start,top,start+1040f,top+route.height*8),p)

        // One texture pixel spans 256 world units. The taller mesh starts at
        // (-96,64) instead of (-64,32), with a one-pixel transparent border.
        val originX = start + (if (index == 3) 97 else 65)*8
        val originY = top + (if (index == 3) 33 else 1)*8
        val xs = FloatArray(12) { originX + Float.fromBits(values.getValue("x$it"))/32 }
        val ys = FloatArray(12) { originY + Float.fromBits(values.getValue("z$it"))/32 }
        val px = xs.copyOf()
        val py = ys.copyOf()
        for (i in 1..11) {
            // A short leader identifies a rival's actual position in a starting pack.
            search@ for (ring in 0..10) {
                for (step in 0..ring*8) {
                    val angle = step*2*Math.PI/(ring*8+1)
                    val x = xs[i]+ring*18*cos(angle).toFloat()
                    val y = ys[i]+ring*18*sin(angle).toFloat()
                    if (x !in 76f..1164f || y !in 77f..657f) continue
                    for (j in 0 until i) {
                        val dx = px[j]-x
                        val dy = py[j]-y
                        val gap = if (j==0) 46f else 31f
                        if (dx*dx+dy*dy<gap*gap) break
                        if (j==i-1) {
                            px[i] = x
                            py[i] = y
                            break@search
                        }
                    }
                }
            }
            p.color = 0xff82b1bb.toInt()
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f
            c.drawPath(Path().apply { moveTo(xs[i],ys[i]); lineTo(px[i],py[i]) },p)
            p.style = Paint.Style.FILL
        }
        for (i in 1..11) {
            val x = px[i]
            val y = py[i]
            p.color = silver
            c.drawCircle(x,y,14f,p)
            c.drawBitmap(art.getValue("rival"),null,RectF(x-17f,y-17f,x+17f,y+17f),p)
        }
        p.color = black
        c.drawCircle(xs[0],ys[0],29f,p)
        p.color = orange
        c.drawCircle(xs[0],ys[0],23f,p)
        p.color = Color.WHITE
        c.drawCircle(xs[0],ys[0],10f,p)
        for (x in listOf(339f,901f)) {
            glass(c,p,x,888f,271f,162f)
            p.color = orange
            c.drawRect(x-167f,800f,x-71f,810f,p)
            c.drawRect(x+71f,800f,x+167f,810f,p)
        }
        // Podium trophy and lap flag.
        p.color = orange
        for (x in listOf(314f,364f)) c.drawCircle(x,796f,20f,p)
        p.color = black
        for (x in listOf(314f,364f)) c.drawCircle(x,796f,13f,p)
        p.color = orange
        c.drawRect(313f,776f,365f,798f,p)
        c.drawCircle(339f,798f,26f,p)
        c.drawRect(334f,813f,344f,834f,p)
        c.drawRect(315f,832f,363f,840f,p)
        p.color = silver
        c.drawRect(868f,776f,875f,841f,p)
        for (i in 0..3) for (j in 0..2) {
            p.color = if ((i+j)%2==0) Color.WHITE else 0xff384459.toInt()
            c.drawRect(875f+i*15,776f+j*15,890f+i*15,791f+j*15,p)
        }
    }
}
