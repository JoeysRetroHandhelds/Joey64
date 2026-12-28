package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object Summit {
    // Expand the first packed display list once, in a frontal pose.
    // Each vertex batch resets the base of the five-bit triangle indices.
    fun mesh(source:ByteBuffer):Bitmap {
        val data=source.duplicate().order(ByteOrder.BIG_ENDIAN)
        require(data.limit()==23224 && data.getInt(4)==1030)
        val start=data.getInt(28)
        require(start==0x640 && data.getInt(32)==start+1030*16)
        fun coord(i:Int)=data.getShort(i).toInt()
        fun u8()=data.get().toInt() and 255
        data.position(start+1030*16)
        var base=start
        var end=start
        val faces=ArrayList<IntArray>()
        while(true) {
            when(val op=u8()) {
                1 -> {
                    base=end
                    val count=u8()
                    require(count in 1..32)
                    end+=16*count
                    require(end<=start+1030*16)
                }
                3 -> data.position(data.position()+5) // UV change
                6 -> data.position(data.position()+7) // material
                4,5 -> repeat(op-3) {
                    val packed=data.short.toInt()
                    val face=IntArray(3) { base+16*((packed shr (it*5)) and 31) }
                    require(face.all { it<end })
                    faces.add(face)
                }
                255 -> break
                else -> error("Invalid mesh command")
            }
        }
        require(end==start+1030*16 && faces.size==875)
        val out=Bitmap.createBitmap(1360,480,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(out)
        val ink=Paint()
        val path=Path()
        faces.sortByDescending { f -> f.sumOf { coord(it+4) } }
        for(face in faces) {
            path.rewind()
            var light=0f
            for((index,v) in face.withIndex()) {
                val scale=.097f/(1+coord(v+4)/16800f)
                val x=680+scale*coord(v)
                val y=292-scale*coord(v+2)
                if(index==0) path.moveTo(x,y) else path.lineTo(x,y)
                light+=-.38f*data.get(v+12)+.86f*data.get(v+13)-.76f*data.get(v+14)
            }
            path.close()
            val k=(light/381).coerceIn(0f,1f)
            ink.color=Color.rgb(69+(186*k).toInt(),44+(175*k).toInt(),5+(82*k*k).toInt())
            canvas.drawPath(path,ink)
        }
        return out
    }

    private fun centered(y:Float,w:Float,h:Float)=RectF(620-w/2,y-h/2,620+w/2,y+h/2)

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        val width=c.clipBounds.width().toFloat()
        val sky=art.getValue("@title/range")
        val wide=maxOf(width,1080f*512/152)
        c.drawBitmap(sky,null,centered(540f,wide,wide*152/512),ink)
        c.drawColor(0x48020b1b)
        fun layer(image:Bitmap,y:Float,w:Float) {
            val area=centered(y,w,w*image.height/image.width)
            ink.colorFilter=PorterDuffColorFilter(0xd0100801.toInt(),PorterDuff.Mode.SRC_IN)
            area.offset(4f,9f)
            c.drawBitmap(image,null,area,ink)
            area.offset(-4f,-9f)
            ink.colorFilter=null
            c.drawBitmap(image,null,area,ink)
        }
        val w=minOf(width-94,1590f)
        layer(mark,456f,w)
        layer(art.getValue("@title/legend"),456+w*.24f,w*.73f)
    }

    @Suppress("UNUSED_PARAMETER")
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val map=art.getValue("world")
        val width=c.clipBounds.width().toFloat()
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        val wide=maxOf(width+8,1600f)
        c.drawBitmap(art.getValue("haze"),null,centered(540f,wide,wide*213/287),ink)
        c.drawColor(0x9c05121c.toInt())
        val z=minOf((width-42)/287,1030f/213)
        c.save()
        c.translate(620-z*143.5f,540-z*106.5f)
        c.scale(z,z)
        c.drawBitmap(map,null,RectF(0f,0f,287f,213f),ink)
        // Fill the controller hints with neighboring stone from the same plate.
        for(x in intArrayOf(51,232)) {
            c.drawBitmap(map,Rect(85,191,95,202),RectF(x.toFloat(),191f,x+10f,202f),ink)
        }
        c.drawBitmap(art.getValue("portrait"),null,RectF(73f,138f,97f,168f),ink)
        c.restore()
    }
}
