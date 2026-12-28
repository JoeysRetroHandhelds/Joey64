package com.joeysretro.joey64.companion

import android.graphics.*

/** Theed briefing viewer and the Flash Speeder's six missile wells. */
internal object NabooRack {
    private const val BRASS = 0xffbf9051.toInt()
    private const val LIGHT = 0xffffe4a6.toInt()
    private const val DARK = 0xff30201a.toInt()
    private const val BLACK = 0xff0d0c0d.toInt()

    private fun housing(c: Canvas, half: Float): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val edges = c.clipBounds
        p.shader = LinearGradient(0f,0f,0f,1080f,DARK,BLACK,Shader.TileMode.CLAMP)
        c.drawRect(edges.left.toFloat(),0f,edges.right.toFloat(),1080f,p)
        for (side in listOf(-1f,1f)) {
            c.save()
            c.translate(620f+side*half,0f)
            c.scale(side,1f)
            p.shader = LinearGradient(0f,0f,88f,0f,BRASS,DARK,Shader.TileMode.CLAMP)
            c.drawRect(0f,0f,88f,1080f,p)
            p.shader = null
            p.color = LIGHT
            c.drawRect(0f,0f,4f,1080f,p)
            p.color = DARK
            c.drawRect(12f,0f,19f,1080f,p)
            for (y in listOf(77f,540f,1003f)) {
                p.color = BLACK
                c.drawCircle(49f,y,17f,p)
                p.color = BRASS
                c.drawCircle(49f,y,12f,p)
                p.color = DARK
                c.drawRect(41f,y-2f,57f,y+2f,p)
            }
            c.restore()
        }
        return p
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = housing(c,517.5f)
        c.drawBitmap(mark,null,RectF(102.5f,0f,1137.5f,1080f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = housing(c,595f)
        p.color = BLACK
        c.drawRect(25f,0f,1215f,1080f,p)
        for (y in listOf(201f,746f)) {
            p.shader = LinearGradient(0f,y-11f,0f,y+11f,BRASS,DARK,Shader.TileMode.CLAMP)
            c.drawRect(24f,y-11f,1216f,y+11f,p)
            p.shader = null
            p.color = LIGHT
            c.drawRect(24f,y-11f,1216f,y-8f,p)
        }
        c.save()
        c.translate(331f,473f)
        c.scale(1f,.91f)
        for ((r,color) in listOf(270f to DARK,261f to BRASS,255f to LIGHT,248f to DARK)) {
            p.color = color
            c.drawCircle(0f,0f,r,p)
        }
        p.color = Color.WHITE
        val scope = Path()
        scope.addCircle(0f,0f,236f,Path.Direction.CW)
        c.clipPath(scope)
        c.drawBitmap(art.getValue("theed"),null,RectF(-266f,-254f,266f,254f),p)
        c.restore()
        c.drawBitmap(art.getValue("flash"),null,RectF(851f,228f,955f,300f),p)
        p.color = DARK
        c.drawRect(654f,414f,1152f,418f,p)
        p.color = BRASS
        c.drawRect(1019f,455f,1023f,561f,p)
        val count = values.getValue("reserve")
        repeat(6) { i ->
            val x = 698f+i*82
            p.color = BRASS
            c.drawRect(x-32f,597f,x+32f,704f,p)
            p.color = DARK
            c.drawRect(x-28f,601f,x+28f,700f,p)
            val round = Path()
            round.moveTo(x,608f)
            round.lineTo(x+16f,636f)
            round.lineTo(x+16f,669f)
            round.lineTo(x+22f,690f)
            round.lineTo(x-22f,690f)
            round.lineTo(x-16f,669f)
            round.lineTo(x-16f,636f)
            round.close()
            if (i<count) p.shader = LinearGradient(x-10f,0f,x+17f,0f,LIGHT,0xffe99016.toInt(),Shader.TileMode.CLAMP)
            else p.color = BLACK
            c.drawPath(round,p)
            p.shader = null
            p.color = DARK
            c.drawRect(x-16f,641f,x+16f,646f,p)
        }
    }
}
