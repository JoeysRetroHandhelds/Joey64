package com.joeysretro.joey64.companion

import android.graphics.*

/** A chrome bezel frames the rotating CI4 radar drawn by indexedMap. */
internal object HydroScope {
    private const val NAVY = 0xff021325.toInt()
    private const val ICE = 0xffadebff.toInt()
    private const val YELLOW = 0xffffd82d.toInt()
    private const val ORANGE = 0xfffa5610.toInt()
    private const val RED = 0xffbd1e0a.toInt()

    private fun water(c: Canvas): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val edge = c.clipBounds
        p.shader = RadialGradient(620f,395f,1010f,intArrayOf(0xff138ca4.toInt(),0xff065477.toInt(),NAVY),
            floatArrayOf(0f,.48f,1f),Shader.TileMode.CLAMP)
        c.drawRect(edge.left.toFloat(),0f,edge.right.toFloat(),1080f,p)
        p.shader = null
        return p
    }

    private fun pontoon(c: Canvas, p: Paint, side: Float, x: Float) {
        c.save()
        c.translate(620f+side*x,0f)
        c.scale(side,1f)
        fun panel(color: Int, vararg xy: Float) {
            val path = Path()
            path.moveTo(xy[0],xy[1])
            for (i in 2 until xy.size step 2) path.lineTo(xy[i],xy[i+1])
            path.close()
            p.color = color
            c.drawPath(path,p)
        }
        panel(0x503bb0bf,-50f,170f,225f,1080f,-79f,1080f,-95f,750f)
        panel(0x903dd7e9.toInt(),62f,361f,175f,1080f,125f,1080f)
        panel(ICE,71f,484f,135f,1080f,114f,1080f)
        panel(NAVY,0f,62f,91f,338f,96f,806f,63f,952f,-66f,952f,-94f,805f,-87f,337f)
        panel(ORANGE,0f,82f,82f,342f,88f,799f,55f,939f,-57f,939f,-84f,799f,-79f,345f)
        panel(YELLOW,0f,82f,56f,344f,58f,800f,35f,939f,-57f,939f,-84f,799f,-79f,345f)
        panel(Color.WHITE,0f,90f,-50f,351f,-54f,800f,-37f,939f,-57f,939f,-84f,799f,-79f,345f)
        panel(RED,0f,149f,43f,383f,0f,324f,-44f,383f)
        panel(NAVY,0f,346f,44f,413f,44f,615f,-44f,615f,-44f,413f)
        for (i in 0..5) {
            val y = 430f+30*i
            p.color = 0xff538192.toInt()
            c.drawRect(-33f,y,33f,y+11f,p)
        }
        repeat(3) { i ->
            val y = 637f+69*i
            panel(RED,-43f,y+46f,0f,y,43f,y+46f,43f,y+74f,0f,y+32f,-43f,y+74f)
        }
        p.color = NAVY
        c.drawRect(-41f,878f,41f,939f,p)
        repeat(3) { i ->
            val left = i*25f-33f
            p.color = ICE
            c.drawRect(left,889f,left+16f,928f,p)
        }
        c.restore()
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = water(c)
        if (c.clipBounds.right >= 1470) for (side in listOf(-1f,1f)) pontoon(c,p,side,733f)
        p.color = NAVY
        c.drawRect(8f,88f,1232f,992f,p)
        p.color = ICE
        c.drawRect(22f,102f,1218f,978f,p)
        // Title palette entries in the cartridge are BGRA.
        p.colorFilter = ColorMatrixColorFilter(floatArrayOf(
            0f,0f,1f,0f,0f, 0f,1f,0f,0f,0f, 1f,0f,0f,0f,0f, 0f,0f,0f,1f,0f))
        c.drawBitmap(mark,null,RectF(28f,108f,1212f,972f),p)
    }

    private val brighten = ColorMatrixColorFilter(floatArrayOf(
        1f,0f,0f,0f,20f, 0f,1f,0f,0f,52f, 0f,0f,1f,0f,55f, 0f,0f,0f,1f,0f))

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        // Paint around the map. The original 64 by 62 bezel ends mid-arc on three sides.
        c.save()
        val edge = c.clipBounds
        c.clipPath(Path().apply {
            fillType = Path.FillType.EVEN_ODD
            moveTo(edge.left.toFloat(),0f)
            lineTo(edge.right.toFloat(),0f)
            lineTo(edge.right.toFloat(),1080f)
            lineTo(edge.left.toFloat(),1080f)
            close()
            addCircle(620f,424f,307f,Path.Direction.CW)
        })
        val p = water(c)
        for (side in listOf(-1f,1f)) pontoon(c,p,side,505f)
        c.restore()
        p.style = Paint.Style.STROKE
        p.color = NAVY
        p.strokeWidth = 84f
        c.drawCircle(620f,424f,346f,p)
        fun chrome(radius: Float, width: Float, top: Int, bottom: Int) {
            p.shader = LinearGradient(360f,164f,880f,684f,top,bottom,Shader.TileMode.CLAMP)
            p.strokeWidth = width
            c.drawCircle(620f,424f,radius,p)
        }
        chrome(346f,58f,0xff485375.toInt(),ICE)
        chrome(346f,45f,Color.WHITE,0xff414361.toInt())
        chrome(346f,28f,ICE,0xff758097.toInt())
        chrome(327f,7f,0xff677289.toInt(),Color.WHITE)
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = NAVY
        c.drawRect(228f,845f,1012f,1033f,p)
        p.color = ICE
        c.drawRect(228f,845f,1012f,851f,p)
        c.drawRect(228f,1027f,1012f,1033f,p)
        val keys = values.getValue("rank").toString().map { it.toString() } + listOf("of","a","b")
        val icons = keys.map { art.getValue(it) }
        val heights = keys.map { if (it=="of") 63f else 120f }
        val widths = icons.mapIndexed { i,b -> (b.width-2)*heights[i]/(b.height-2) }
        val gaps = keys.indices.map { i ->
            when {
                i==0 -> 0f
                keys[i]=="of" || keys[i-1]=="of" -> 46f
                else -> 9f
            }
        }
        var x = 620f-(widths.sum()+gaps.sum())/2
        p.color = Color.WHITE
        icons.forEachIndexed { i,b ->
            x += gaps[i]
            val h = heights[i]/2
            // Each combined sprite has one transparent texel around its visible edges.
            val pad = heights[i]/(b.height-2)
            p.colorFilter = if (keys[i]=="a" || keys[i]=="b") brighten else null
            c.drawBitmap(b,null,RectF(x-pad,939f-h-pad,x+widths[i]+pad,939f+h+pad),p)
            x += widths[i]
        }
    }
}
