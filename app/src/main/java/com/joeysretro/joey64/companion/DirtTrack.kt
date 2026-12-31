package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import kotlin.math.*

internal object DirtTrack {
    private fun key(a: Int, b: Int, c: Int, d: Int) = "sp2/$a/$b/$c/$d"

    // SP2 centreline samples are millimetres. Keep the two outgoing links,
    // including shortcuts. Opaque pixels preserve all 24 payload bits exactly.
    fun route(data: ByteBuffer, offset: Int, art: MutableMap<String, Bitmap>) {
        require(offset in 0..data.limit()-24 && data.getInt(offset) == 0x53503200)
        val n = data.getInt(offset+12)
        require(n in 2..1024 && n <= (data.limit()-offset-24)/48)
        val nodes = IntArray(n*3)
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        for (i in 0 until n) {
            val p = offset+24+i*48
            val x = data.getInt(p)
            val z = data.getInt(p+4)
            val next = data.getShort(p+12).toInt()
            val fork = data.getShort(p+14).toInt()
            require(abs(x.toLong()) < 8000000 && abs(z.toLong()) < 8000000)
            require(next in 0 until n && fork in -1 until n)
            nodes[i*3] = x or -0x1000000
            nodes[i*3+1] = z or -0x1000000
            nodes[i*3+2] = next or ((fork+1) shl 11) or -0x1000000
            left = min(left,x)
            top = min(top,z)
            right = max(right,x)
            bottom = max(bottom,z)
        }
        art[key(left,top,right,bottom)] = Bitmap.createBitmap(nodes,3,n,Bitmap.Config.ARGB_8888)
    }

    private fun ground(c: Canvas, art: Map<String,Bitmap>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val tile = art.getValue("soil")
        for (y in 0..6) for (x in -2..5) {
            c.drawBitmap(tile,null,RectF(x*360f,y*180f,x*360f+360,y*180f+180),p)
        }
        p.shader = LinearGradient(0f,0f,0f,1080f,0xae311704.toInt(),0xe3130c08.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-350f,0f,1590f,1080f,p)
        p.shader = null
        // Diagonal knobby tread imprints in the dirt.
        c.save()
        c.translate(315f,540f)
        c.rotate(31f)
        for (index in 0..1) {
            val u = if (index == 0) -294f else 690f
            for (j in -19..19) {
                val y = j*50f
                p.color = 0x48140902
                c.drawRoundRect(u-19,y,u+19,y+29,4f,4f,p)
                for (side in -1..1 step 2) {
                    val xx = u+side*43f
                    c.drawRoundRect(xx-13,y+15,xx+13,y+53,4f,4f,p)
                }
            }
        }
        c.restore()
    }

    fun background(c: Canvas, art: Map<String,Bitmap>) {
        ground(c,art)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // The finish banner runs through the whole viewport.
        for (i in -5..16) for (j in 0..2) {
            val x = i*110f
            val y = 718f + j*97 + sin(x/235f)*45
            val end = 718f + j*97 + sin((x+110)/235f)*45
            p.color = if ((i+j) and 1 == 0) 0xcbeee6d1.toInt() else 0xe60c0a08.toInt()
            c.drawPath(Path().apply {
                moveTo(x,y); lineTo(x+111,end); lineTo(x+111,end+98); lineTo(x,y+98); close()
            },p)
        }
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        fun f(name: String) = Float.fromBits(values.getValue(name))
        fun mm(name: String) = (f(name)*1000).roundToInt()
        val left = mm("left")
        val top = mm("top")
        val right = mm("right")
        val bottom = mm("bottom")
        val course = art[key(left,top,right,bottom)]
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun circle(x: Float,y: Float,r: Float,color: Long) {
            p.color = color.toInt()
            c.drawCircle(x,y,r,p)
        }
        val strip = PageStrip(c,p)
        fun label(text: String,x: Float,y: Float,h: Float,center: Float? = x) {
            fun width(ch: Char): Float {
                val b = art.getValue(ch.toString())
                return b.width*h/b.height
            }
            var u = x - text.fold(0f) { total,ch -> total+width(ch)-h*.13f }/2 - h*.065f
            for (ch in text) {
                val w = width(ch)
                strip.tile(art.getValue(ch.toString()),u,y-h/2,w,h)
                u += w-h*.13f
            }
            if (center!=null) strip.draw(center)
        }
        ground(c,art)
        if (course != null) {
            val s = min(595f/(right-left),840f/(bottom-top))
            fun x(v: Float) = 373f+(v-(left+right)*.5f)*s
            fun y(v: Float) = 540f+(v-(top+bottom)*.5f)*s
            val n = course.height
            val nodes = IntArray(n*3)
            course.getPixels(nodes,0,3,0,0,3,n)
            fun u(i: Int) = x((nodes[i*3] shl 8 shr 8).toFloat())
            fun v(i: Int) = y((nodes[i*3+1] shl 8 shr 8).toFloat())
            val track = Path()
            for (i in 0 until n) {
                val links = nodes[i*3+2] and 0xffffff
                val next = links and 2047
                val fork = (links shr 11)-1
                if (fork >= 0) {
                    track.moveTo(u(fork),v(fork))
                    track.lineTo(u(i),v(i))
                } else if (i == 0 || (nodes[i*3-1] and 2047) != i) track.moveTo(u(i),v(i))
                track.lineTo(u(next),v(next))
            }
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            fun stroke(width: Float,color: Long) {
                p.strokeWidth = width
                p.color = color.toInt()
                c.drawPath(track,p)
            }
            val lane = (s*11500).coerceIn(19f,54f)
            stroke(lane+18,0x990e0905)
            stroke(lane+9,0xffffda44)
            stroke(lane+3,0xff65311a)
            stroke(lane-3,0xffeb9d4d)
            stroke(lane*.64f,0xff99481a)
            stroke(lane*.27f,0xffce7c38)
            p.style = Paint.Style.FILL
            c.save()
            c.translate(u(0),v(0))
            c.rotate(atan2(v(1)-v(0),u(1)-u(0))*180f/PI.toFloat())
            val cell = (lane+10)/6
            for (a in -1..0) for (b in -3..2) {
                p.color = if ((a+b) and 1 == 0) -1 else 0xff100f0e.toInt()
                c.drawRect(a*cell,b*cell,(a+1)*cell,(b+1)*cell,p)
            }
            c.restore()
            for (i in values.getValue("entries")-1 downTo 0) {
                val cx = x(1000*f("px$i"))
                val cy = y(1000*f("pz$i"))
                if (cx !in 35f..717f || cy !in 40f..1040f) continue
                val rgb = (values.getValue("red$i") shl 16) or (values.getValue("green$i") shl 8) or values.getValue("blue$i")
                val r = if (i == 0) 32f else 17f
                circle(cx,cy+3,r+5,0xd00d0905)
                circle(cx,cy,r+2,if (i == 0) 0xfffffffe else 0xff100d09)
                circle(cx,cy,r-3,0xff000000L+rgb)
                circle(cx-r*.25f,cy-r*.32f,r*.27f,0x75ffffff)
                if (i == 0) circle(cx,cy,r*.31f,0xffffffff)
            }
        }
        val cx = if (course == null) 620f else 987f
        val cy = 540f
        c.save()
        c.translate(cx,cy)
        if (course == null) c.scale(1.45f,1.45f)
        circle(0f,10f,229f,0x99000000)
        circle(0f,0f,226f,0xff0c0c0c)
        p.shader = LinearGradient(0f,-220f,0f,170f,-1,0xff49484a.toInt(),Shader.TileMode.CLAMP)
        c.drawCircle(0f,0f,219f,p)
        p.shader = null
        circle(0f,0f,207f,0xff0b0b0e)
        circle(0f,0f,137f,0xff1f1d1c)
        val heat = f("heat").coerceIn(0f,12000f)
        for (i in 0 until 30) {
            c.save()
            c.rotate(-116f+i*8f)
            val hot = when {
                i < 18 -> 0xff53fa23
                i < 25 -> 0xffffdd18
                else -> 0xffff4118
            }
            p.color = (if (heat >= (i+.5f)*400) hot else (hot and 0xffffff) or 0x39000000).toInt()
            c.drawRoundRect(-10f,-196f,10f,-148f,3f,3f,p)
            c.restore()
        }
        label("TEMP",0f,161f,33f)
        val mph = (f("speed")*2.236936f).roundToInt().coerceIn(0,999).toString()
        label(mph,0f,-28f,if (mph.length == 3) 74f else 100f)
        label("MPH",0f,57f,47f)
        for (i in -1..1 step 2) {
            circle(i*98f,161f,11f,0xff75716b)
            circle(i*98f,161f,6f,0xff201f20)
        }
        c.restore()
        if (values.getValue("entries") > 1) {
            val place = values.getValue("place")+1
            label(place.toString(),cx-49,149f,137f,null)
            label(":;<="[min(place-1,3)].toString(),cx+70,120f,59f,cx)
        }
        val lap = min(values.getValue("lap")+1,values.getValue("laps"))
        label("LAP",cx,873f,58f)
        label("$lap/${values.getValue("laps")}",cx,961f,if (values.getValue("laps") >= 10) 79f else 99f)
    }
}
