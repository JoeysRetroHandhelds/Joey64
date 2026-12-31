package com.joeysretro.joey64.companion

import android.graphics.*

/** Race order follows the two straights clockwise from the upper left. */
internal object SkyCircuit {
    private const val PLAYER = 0xff00f4ff.toInt()
    private const val LEADER = 0xffffe42f.toInt()
    private const val RIVAL = 0xffed4961.toInt()

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun image(key: String, x: Float, y: Float, h: Float, width: Float? = null) {
            val bitmap = art.getValue(key)
            val w = width ?: h*bitmap.width/bitmap.height
            pen.alpha = 255
            c.drawBitmap(bitmap, null, RectF(x-w/2,y-h/2,x+w/2,y+h/2), pen)
        }
        fun digits(str: String, x: Float, y: Float, h: Float) {
            val step = h*.75f
            val strip = PageStrip(c,pen)
            pen.alpha = 255
            str.forEachIndexed { i, ch ->
                strip.tile(art.getValue(ch.toString()),i*step,y-h/2,step,h)
            }
            strip.draw(x)
        }
        fun value(key: String) = values.getValue(key)
        fun pilot(rank: Int, x: Float, y: Float, size: Float) {
            val r = size/2+5
            pen.color = when {
                value("id$rank") == 0 -> PLAYER
                rank == 0 -> LEADER
                else -> 0xff212039.toInt()
            }
            c.drawRect(x-r,y-r,x+r,y+r,pen)
            image("face"+value("pilot$rank"), x,y,size)
            digits((rank+1).toString(),x,y+r+18,27f)
        }
        val mode = value("mode")
        val count = value("count")
        val gp = mode == 1
        val vs = mode in 3..5
        val practice = mode == 2
        val map = value("map")
        fun coordinate(axis: String, i: Int) = Float.fromBits(value(axis+i))
        val mapped = map in 0..23 && (0 until 30).all {
            coordinate("x",it) in -16000f..16000f && coordinate("z",it) in -16000f..16000f
        }
        image("sky",620f,540f,1080f,1920f)
        // The cartridge's city floor recedes toward the horizon.
        for (row in 0..4) {
            val tile = 80f+row*60
            val top = 580f+row*(40f+15*(row-1))
            for (i in -5..(1580/tile).toInt()) image("city",(i+.5f)*tile,top+tile/4,tile/2)
        }
        pen.color = 0x99050a24.toInt()
        c.drawRect(-340f,580f,1580f,1080f,pen)
        if (gp) {
            // The portrait ribbon is independent of the actual course projection.
            repeat(30) { i ->
                val p = ring(i)
                pilot(i,p.first,p.second,62f)
            }
        } else if (vs) {
            repeat(count) { i -> pilot(i,1050f,530f+(i-(count-1)*.5f)*205,150f) }
        } else if (mapped || mode == 21) {
            image("face"+value("player"),if (mapped) 1030f else 345f,525f,330f)
        }
        if (mapped && mode != 21) {
            val cx = if (gp) 620f else 455f
            val w = if (gp) 804f else 825f
            val h = if (gp) 532f else 738f
            val cy = 524f
            val key = "track$map"
            // Move the projected drivers with the course, including its transparent margins.
            val origin = PageInk.start(art.getValue(key),cx,w)+w/2
            for (dy in 12 downTo 0 step 4) image(key,origin,cy+dy,h,w)
            val n = if (practice) 1 else count
            for (pass in 0..2) for (i in 0 until n) {
                val player = practice || value("id$i")==0
                val layer = if (player) 2 else if (i==0) 1 else 0
                if (layer != pass) continue
                val u = coordinate(if (practice) "selfX" else "x",i)
                val v = coordinate(if (practice) "selfZ" else "z",i)
                if (u !in -16000f..16000f || v !in -16000f..16000f) continue
                val x = origin+w*u/32000
                val y = cy+h*v/32000
                val r = if (player) 22f else if (i==0) 16f else 9f
                pen.color = Color.BLACK
                c.drawCircle(x,y,r,pen)
                pen.color = if (player) PLAYER else if (i==0) LEADER else RIVAL
                c.drawCircle(x,y,r-3,pen)
            }
        } else if (mode == 21) {
            image("left",870f,400f,107f)
            digits(value("opponents").toString(),870f,620f,167f)
        } else {
            image("face"+value("player"),620f,525f,310f)
        }
        if (gp || vs) digits("${value("pos")}/$count",190f,70f,74f)
        if (gp || vs || mode == 14) {
            image("lap",898f,70f,66f)
            digits("${value("current")}/${value("laps")}",1083f,70f,70f)
        }
        image("energy",620f,1003f,111f)
        val energy = Float.fromBits(value("energy"))
        val max = Float.fromBits(value("maxEnergy"))
        if (max > 0 && energy in 0f..max) {
            pen.color = 0xffff343c.toInt()
            c.drawRect(392f,1005f,392f+456*energy/max,1037f,pen)
        }
    }

    private fun ring(i: Int): Pair<Float,Float> {
        val j = i%15
        val side = if (i<15) 1 else -1
        val x = when (j) {
            in 0..8 -> (j-4)*104f
            9,14 -> 514f
            10,13 -> 553f
            else -> 558f
        }
        val y = if (j<9) -341f else (j-11.5f)*117f
        return 620f+side*x to 525f+side*y
    }
}
