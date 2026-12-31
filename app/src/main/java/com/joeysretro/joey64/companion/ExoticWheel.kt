package com.joeysretro.joey64.companion

import android.graphics.*

/** Five polished spokes echo the wheel between the two halves of the title. */
internal object ExoticWheel {
    private const val NIGHT = 0xff060921.toInt()
    private const val STEEL = 0xff536893.toInt()
    private const val ICE = 0xffe1faff.toInt()
    private val clamp = Shader.TileMode.CLAMP

    private fun wheel(c: Canvas, y: Float, scale: Float, rank: Bitmap?): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun disc(r: Float, top: Int, bottom: Int) {
            p.shader = LinearGradient(-r*.45f,-r,r*.45f,r,top,bottom,clamp)
            c.drawCircle(0f,0f,r,p)
        }
        fun facet(color: Int, vararg points: Float) {
            val path = Path()
            path.moveTo(points[0],points[1])
            for (i in 2 until points.size step 2) path.lineTo(points[i],points[i+1])
            path.close()
            p.shader = null
            p.color = color
            c.drawPath(path,p)
        }
        c.save()
        c.translate(620f,y)
        p.shader = RadialGradient(0f,0f,890f,intArrayOf(0xff648aff.toInt(),0xff172b79.toInt(),NIGHT,Color.BLACK),
            floatArrayOf(0f,.37f,.75f,1f),clamp)
        val edges = c.clipBounds
        c.drawRect(edges.left.toFloat(),-y,edges.right.toFloat(),1080-y,p)
        c.save()
        c.rotate(22f)
        repeat(8) {
            facet(0x123b85ff,-24f,100f,-100f,1130f,90f,1130f,24f,100f)
            facet(0x123b85ff,-12f,100f,-46f,1130f,42f,1130f,12f,100f)
            c.rotate(45f)
        }
        c.restore()
        c.scale(scale,scale)
        disc(380f,STEEL,NIGHT)
        disc(377f,0xff242843.toInt(),Color.BLACK)
        c.save()
        repeat(80) {
            facet(0xff080a16.toInt(),-12f,-375f,4f,-375f,18f,-346f,7f,-346f)
            c.rotate(4.5f)
        }
        c.restore()
        disc(344f,Color.BLACK,STEEL)
        disc(332f,ICE,STEEL)
        disc(321f,NIGHT,ICE)
        disc(308f,STEEL,NIGHT)
        disc(284f,Color.BLACK,0xff294487.toInt())
        disc(253f,NIGHT,STEEL)
        c.save()
        repeat(40) {
            p.shader = null
            p.color = NIGHT
            c.drawCircle(0f,-235f,7f,p)
            c.rotate(9f)
        }
        c.restore()
        c.save()
        repeat(5) {
            facet(NIGHT,-90f,-126f,-38f,-298f,88f,-292f,42f,-128f)
            facet(STEEL,-84f,-140f,-43f,-297f,48f,-302f,26f,-142f)
            facet(ICE,-84f,-140f,-43f,-297f,-17f,-302f,-41f,-140f)
            facet(0xffadc7e7.toInt(),-41f,-140f,-17f,-302f,45f,-303f,8f,-140f)
            facet(0xff293965.toInt(),8f,-140f,45f,-303f,69f,-292f,37f,-140f)
            c.rotate(72f)
        }
        c.restore()
        disc(188f,ICE,NIGHT)
        disc(181f,STEEL,ICE)
        c.save()
        repeat(5) {
            c.save()
            c.translate(0f,-163f)
            disc(11f,NIGHT,ICE)
            disc(8f,ICE,NIGHT)
            c.restore()
            c.rotate(72f)
        }
        c.restore()
        disc(143f,NIGHT,STEEL)
        if (rank == null) {
            disc(131f,ICE,NIGHT)
            disc(104f,NIGHT,ICE)
            disc(84f,ICE,STEEL)
            disc(59f,NIGHT,STEEL)
        } else {
            disc(137f,Color.BLACK,NIGHT)
            p.shader = null
            p.color = Color.WHITE
            val ratio = 187f/maxOf(rank.width,rank.height)
            val x = rank.width*ratio/2
            val h = rank.height*ratio/2
            c.drawCenteredImage(rank,null,0f,-h,2*x,2*h,p)
        }
        c.restore()
        p.shader = null
        p.color = Color.WHITE
        return p
    }

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val lower = art["@title/lower"] ?: art.getValue("lower")
        val p = wheel(c,552f,.69f,null)
        c.drawCenteredImage(mark,null,620f,34f,532f,227f,p)
        c.drawBitmap(lower,null,RectF(238f,844f,1002f,1035f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = wheel(c,417f,1f,art.getValue("rank"+values.getValue("rank0")))
        val time = values.getValue("elapsed")
        fun row(word: String, y: Float, h: Float) {
            val widths = word.map { ch ->
                if (ch == ':') h*.18f else art.getValue(ch.toString()).run { width*h/height }
            }
            val gap = h*.12f
            var x = 620f-(widths.sum()+gap*(word.length-1))/2
            word.forEachIndexed { i,ch ->
                val w = widths[i]
                if (ch == ':') {
                    c.drawCircle(x+w/2,y-h*.2f,w/2,p)
                    c.drawCircle(x+w/2,y+h*.2f,w/2,p)
                } else {
                    c.drawBitmap(art.getValue(ch.toString()),null,RectF(x,y-h/2,x+w,y+h/2),p)
                }
                x += w+gap
            }
        }
        row("ELAPSED",862f,58f)
        row((time/60).toString().padStart(2,'0')+":"+(time%60).toString().padStart(2,'0'),975f,110f)
    }
}
