package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import org.json.JSONArray

internal object CupPitch {
    // The runs both the splash and the match pictures are packed in.
    // Later games follow 255 with a count, for a longer run of zeros.
    fun runs(rom: ByteBuffer, start: Int, length: Int, size: Int, longZeros: Boolean=false): ByteArray {
        require(size in 1..180_000 && length in 1..size && start in 0..rom.limit()-length)
        val src=rom.duplicate().apply { position(start); limit(start+length) }
        fun next()=src.get().toInt() and 255
        val sheet=ByteArray(size)
        var pos=0
        while (pos<size) {
            val op=next()
            when (op) {
                in 0..127 -> {
                    val distance=(op and 3)*256+next()
                    val count=(op ushr 2)+2
                    require(distance in 1..pos && count<=size-pos)
                    repeat(count) {
                        sheet[pos]=sheet[pos-distance]
                        pos++
                    }
                }
                in 129..159 -> {
                    val count=op-128
                    require(count<=size-pos)
                    src.get(sheet,pos,count)
                    pos+=count
                }
                in 192..223 -> {
                    val count=op-190
                    require(count<=size-pos)
                    sheet.fill(src.get(),pos,pos+count)
                    pos+=count
                }
                in 224..255 -> {
                    val count=if (longZeros && op==255) next()+2 else op-222
                    require(count<=size-pos)
                    pos+=count
                }
                else -> error("Unexpected ISS picture packet")
            }
        }
        require(!src.hasRemaining())
        return sheet
    }

    // The ISS splash uses 64 x 32 strips, stored bottom up in each column.
    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size==320*240*2)
        val sheet=runs(rom,start,length,size)
        val image=ByteArray(size)
        // Only the first seven strips are used, above the legal footer.
        for (column in 0..4) for (y in 0 until 224) {
            val offset=128*(column*224+(y xor 31))
            sheet.copyInto(image,y*640+column*128,offset,offset+128)
        }
        return ByteBuffer.wrap(image)
    }

    // A whole screen in columns of 64 pixels: seven strips of 32 rows each, then one of 16 for
    // every column, each strip stored bottom up.
    fun screen(sheet: ByteArray, from: Int): ByteBuffer {
        require(from in 0..sheet.size-320*240*2)
        val image=ByteArray(320*240*2)
        for (column in 0..4) for (y in 0 until 240) {
            val line=if (y<224) column*224+(y xor 31) else 5*224+column*16+(y-224 xor 15)
            val offset=from+128*line
            sheet.copyInto(image,y*640+column*128,offset,offset+128)
        }
        return ByteBuffer.wrap(image)
    }

    fun title(c: Canvas, mark: Bitmap) {
        val half=maxOf(650f,621f-c.clipBounds.left,c.clipBounds.right-619f)
        c.drawBitmap(mark,null,RectF(620f-half,-1f,620f+half,1081f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // The scoreboard has the team of the left goal first. Its two flags lie in memory with their
    // palettes, whose second pair of colours says which team's each is; null when they are not
    // the two teams' own. Players 0 to 10 are team A's whichever way it plays.
    fun swapped(words: JSONArray, values: Map<String,Int>): Boolean? {
        val a=words.getInt(values.getValue("teamA"))
        val b=words.getInt(values.getValue("teamB"))
        val left=values.getValue("left")
        val right=values.getValue("right")
        val straight=left==a && right==b
        val turned=left==b && right==a
        if (!straight && !turned) return null
        return if (straight && turned) Float.fromBits(values.getValue("x0"))<0 else turned
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, words: JSONArray?=null) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun rect(l: Float,t: Float,r: Float,b: Float,color: Int) {
            p.color=color
            c.drawRect(l,t,r,b,p)
        }
        fun panel(l: Float,r: Float,t: Float,b: Float,cut: Float,color: Int) {
            val path=Path().apply {
                moveTo(l+cut,t)
                lineTo(r,t)
                lineTo(r-cut,b)
                lineTo(l,b)
                close()
            }
            p.color=color
            c.drawPath(path,p)
        }
        p.shader=LinearGradient(0f,0f,0f,253f,0xff050e37.toInt(),0xff2266aa.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-342f,0f,1582f,255f,p)
        p.shader=null
        for (i in -6..9) {
            val x=i*188f
            panel(x,x+108f,0f,240f,100f,0x280457ff)
        }
        rect(-342f,223f,1582f,1080f,0xff15522b.toInt())
        for (i in -4..13) {
            val x=77f+i*108.6f
            rect(x,223f,x+108.6f,1080f,if(i%2==0) 0xff21783b.toInt() else 0xff206b31.toInt())
        }
        p.shader=RadialGradient(620f,632f,790f,intArrayOf(0x2200b036,0x11000b20,0xaa00031b.toInt()),floatArrayOf(0f,.65f,1f),Shader.TileMode.CLAMP)
        c.drawRect(-342f,223f,1582f,1080f,p)
        p.shader=null
        val chalk=0xffd3f1cf.toInt()
        fun box(l: Float,t: Float,r: Float,b: Float) {
            rect(l-2,t-2,r+2,t+2,chalk)
            rect(l-2,b-2,r+2,b+2,chalk)
            rect(l-2,t,l+2,b,chalk)
            rect(r-2,t,r+2,b,chalk)
        }
        box(77f,258f,1163f,1006f)
        rect(618f,258f,622f,1006f,chalk)
        p.style=Paint.Style.STROKE
        p.strokeWidth=4f
        c.drawCircle(620f,632f,101f,p)
        p.style=Paint.Style.FILL
        for (side in listOf(1f,-1f)) {
            c.save()
            c.translate(620f,632f)
            c.scale(side,1f)
            box(369f,-221f,543f,221f)
            box(485f,-101f,543f,101f)
            box(543f,-41f,568f,41f)
            c.restore()
        }
        rect(-342f,216f,1582f,223f,0xffefad29.toInt())
        panel(85f,1155f,18f,205f,72f,0xff040b29.toInt())
        panel(94f,1146f,24f,199f,68f,0xff708fca.toInt())
        panel(100f,1140f,29f,194f,64f,0xff102563.toInt())
        panel(376f,864f,29f,194f,64f,0xff060c24.toInt())
        fun sprite(key: String,x: Float,h: Float) {
            val im=art.getValue("@padded/"+key)
            val w=h*im.width/im.height
            val cy=if (key=="-") 107f else 112f
            c.drawBitmap(im,null,RectF(x-w/2,cy-h/2,x+w/2,cy+h/2),p)
        }
        val turned=words!=null && swapped(words,values)==true
        fun flag(side: String,team: String) = if (words==null) side else "flag"+values.getValue(team)
        sprite(flag("home",if(turned) "teamB" else "teamA"),270f,143f)
        sprite(flag("away",if(turned) "teamA" else "teamB"),970f,143f)
        sprite(values.getValue(if(turned) "b" else "a").toString(),505f,122f)
        sprite("-",626f,104f)
        sprite(values.getValue(if(turned) "a" else "b").toString(),747f,122f)
    }
}
