package com.joeysretro.joey64.companion

import android.graphics.*

internal object DetectiveClub {
    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun part(x: Int, y: Int, w: Int, h: Int, left: Int, top: Int, width: Int, height: Int) {
            c.drawBitmap(image,Rect(x,y,x+w,y+h),
                RectF(left.toFloat(),top.toFloat(),(left+width).toFloat(),(top+height).toFloat()),p)
        }
        // Brickwork, steel posts and the lit windows of the detectives' office.
        for (i in -2..5) {
            part(64,154,32,64,i*310,0,310,540)
            part(64,154,32,64,i*310,540,310,540)
            part(64,218,64,16,i*310,0,310,60)
            part(64,218,64,16,i*310,1020,310,60)
        }
        for (x in listOf(12,1144)) for (y in 0..5) part(128,218,32,32,x,y*180,84,180)
        for (x in listOf(132,930)) for (y in listOf(96,710)) part(0,154,32,64,x,y,178,276)
        part(0,0,242,154,70,155,1100,770)
    }

    // The two kana rows use the same ordering in the game's name font.
    private const val letters = "あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほまみむめもやゆよらりるれろわをんぁぃぅぇぉっゃゅょがぎぐげござじずぜぞだぢづでどばびぶべぼぱぴぷぺぽ"

    fun glyph(code: Int): Int {
        val group = code ushr 8
        val low = code and 255
        if (group == 0xa3 && low in 0xb0..0xb9) return low-0xb0
        if (group == 0xa3 && low in 0xc1..0xda) return 172+low-0xc1
        if (group == 0xa3 && low in 0xe1..0xfa) return 198+low-0xe1
        if (code == 0xa5f4) return 146
        if (group !in 0xa4..0xa5) return -1
        val index = letters.indexOf(('ぁ'.code+low-0xa1).toChar())
        if (index < 0) return -1
        val base = if (group == 0xa4) 10 else 91
        return base + index + if (index >= 55) 1 else 0
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val keys = listOf("life","stars","power","search","speed")
        val icons = listOf(0,3,2,1,4)
        val colors = intArrayOf(0xffed6b65.toInt(),0xff65b4ff.toInt(),0xffffcd55.toInt(),0xff65d894.toInt())
        c.drawColor(0xff121a36.toInt())
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        for (i in 0..3) {
            val x = 25f + (i%2)*607
            val y = 27f + (i/2)*525
            p.color = colors[i]
            c.drawRoundRect(x,y,x+583,y+501,25f,25f,p)
            p.color = 0xff212c53.toInt()
            c.drawRoundRect(x+6,y+6,x+577,y+495,20f,20f,p)
            p.textSize = 64f
            p.color = colors[i]
            c.drawText("${i+1}P",x+71,y+90,p)
            val name = (0..5).map { values.getValue("name${i}_$it") }.takeWhile { it != 0 }.map(::glyph)
            if (name.isNotEmpty() && name.all { it in 0..223 }) {
                for ((j,id) in name.withIndex()) {
                    val left = x+354f+(j-name.size/2f)*68
                    c.drawBitmap(art.getValue("chars${id/64}"),Rect(0,id%64*16,16,id%64*16+16),RectF(left,y+30,left+68,y+98),p)
                }
            }
            p.color = 0xff101934.toInt()
            c.drawRoundRect(x+22,y+128,x+561,y+271,17f,17f,p)
            for ((j,key) in keys.withIndex()) {
                val top = icons[j]*16
                val left = x + if (j<2) 46f+263*j else 62f+178*(j-2)
                val base = y + if (j<2) 154 else 298
                c.drawBitmap(art.getValue("stats"),Rect(0,top,16,top+16),RectF(left,base,left+96,base+96),p)
                val number = values.getValue("$key$i").toString()
                p.textSize = if (number.length > 3) 49f else 68f
                p.color = Color.WHITE
                if (j<2) c.drawText(number,left+168,base+71,p)
                else c.drawText(number,left+48,base+163,p)
            }
        }
    }
}
