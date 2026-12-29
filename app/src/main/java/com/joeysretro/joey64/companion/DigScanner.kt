package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object DigScanner {
    // Cloud strips 1–7 and 9–15 share an edge. The smaller clouds use
    // separate tiles, as in the scrolling layer over the sea.
    private val clouds = intArrayOf(
        24, 1, 2, 3, 4, 5, 6, 7,
        -1, 9, 10, 11, 12, 13, 14, 15,
        -1, -1, -1, -1, -1, 21, 22, 23
    )

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        val edge = c.clipBounds
        val span = maxOf(960f, (edge.right-edge.left)*.5f)
        if ("ocean" in art) {
            // Japanese intro strips are stored as rows of eight 32-pixel tiles.
            val left = 620f-span
            val right = 620f+span
            c.drawBitmap(art.getValue("sky"),null,RectF(left,0f,right,762f),ink)
            fun strip(key: String, top: Float, bottom: Float, order: IntArray? = null) {
                val sheet = art.getValue(key)
                val w = span/4
                val h = (bottom-top)/3
                for (i in 0 until 24) {
                    val tile = order?.get(i) ?: i
                    if (tile < 0) continue
                    val x = left+i%8*w
                    val y = top+i/8*h
                    c.drawBitmap(sheet,Rect(0,tile*32,32,tile*32+32),RectF(x,y,x+w,y+h),ink)
                }
            }
            strip("clouds",0f,645f,clouds)
            strip("ocean",762f,1080f)
            c.drawBitmap(mark,null,RectF(66f,140f,1174f,832.5f),ink)
            return
        }
        ink.color = 0xff000000.toInt()
        c.drawRect(620-span,0f,620+span,1080f,ink)
        c.drawBitmap(art.getValue("west"),Rect(0,0,160,160),RectF(620-span,0f,621f,span),ink)
        c.drawBitmap(art.getValue("east"),Rect(32,0,192,160),RectF(620f,0f,620+span,span),ink)
        c.drawBitmap(mark,null,RectF(62f,341f,1178f,692f),ink)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val edge = c.clipBounds
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun plate(x: Float,y: Float,w: Float,h: Float,r: Float,color: Long) {
            ink.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,r,r,ink)
        }
        fun lens(x: Float,y: Float,r: Float,color: Long) {
            ink.color = color.toInt()
            c.drawCircle(x,y,r,ink)
        }
        fun case(x: Float,y: Float,w: Float,h: Float) {
            plate(x,y,w,h,44f,0xff111535)
            plate(x+5,y+5,w-10,h-10,40f,0xffbecbea)
            plate(x+9,y+14,w-18,h-19,36f,0xff516298)
            plate(x+17,y+22,w-34,h-42,30f,0xff111335)
        }
        val x = edge.left.toFloat()
        val width = edge.right-x
        plate(x,0f,width,1080f,0f,0xff102771)
        for (y in 0..1080 step 180) {
            plate(x,y.toFloat(),width,7f,0f,0xff0a154a)
            plate(x,y+7f,width,4f,0f,0xff324fa6)
            for (side in intArrayOf(-1,1)) {
                for (i in 0..4) plate(620f+side*704-48,y+37f+i*23,96f,13f,6f,0xff091439)
            }
        }
        case(26f,24f,246f,1032f)
        case(295f,24f,920f,822f)
        case(295f,862f,920f,194f)
        for (y in 95..775 step 68) plate(333f,y.toFloat(),844f,2f,0f,0xff25315a)
        for (i in -6..6) plate(754f+i*68,76f,2f,718f,0f,0xff25315a)
        for (u in intArrayOf(342,1168)) for (v in intArrayOf(74,796)) {
            lens(u.toFloat(),v.toFloat(),15f,0xff6576af)
            lens(u.toFloat(),v.toFloat(),9f,0xff101531)
        }
        // Only fit the revealed part of the opening ruin in the scanner window.
        val visible = (0 until 24*19).filter { i ->
            values.getValue("fog"+i/8) and (128 ushr (i%8)) == 0
        }
        val px = (values.getValue("px")+6656)/512
        val pz = (values.getValue("pz")+12800)/512
        require(pz*24+px in visible)
        val west = visible.minOf { it%24 }
        val east = visible.maxOf { it%24 }
        val south = visible.minOf { it/24 }
        val north = visible.maxOf { it/24 }
        val unit = minOf(698f/maxOf(7,north-south+1),774f/(east-west+1))
        fun cx(col: Int) = 755f+(col-(west+east)*.5f)*unit
        fun cy(row: Int) = 435f+((south+north)*.5f-row)*unit
        val half = (unit+1)/2
        for (i in visible) {
            val kind = (values.getValue("cells"+i/4) ushr (24-8*(i%4))) and 255
            val u = cx(i%24)
            val v = cy(i/24)
            c.drawBitmap(art.getValue("tile$kind"),null,RectF(u-half,v-half,u+half,v+half),ink)
        }
        lens(cx(px),cy(pz),unit*.34f,0xffffe892)
        lens(cx(px),cy(pz),unit*.26f,0xffff493a)

        // Ten independent energy cells, eight points per cell.
        for (i in 0..9) {
            val bottom = 884f-74*i
            plate(97f,bottom-66,104f,66f,4f,0xff3e4373)
            val fill = (values.getValue("hp")-8*i).coerceIn(0,8)
            if (fill>0) c.drawBitmap(art.getValue("meter"),null,RectF(97f,bottom-8.25f*fill,201f,bottom),ink)
        }
        for (u in intArrayOf(75,223)) plate(u.toFloat(),150f,5f,744f,2f,0xff878fc7)
        lens(149f,963f,55f,0xff48598e)
        lens(149f,963f,46f,0xff090c28)
        lens(149f,963f,33f,0xffdf292d)
        lens(140f,953f,12f,0xffffbeb1)
        plate(674f,908f,488f,102f,14f,0xff080b20)
    }
}
