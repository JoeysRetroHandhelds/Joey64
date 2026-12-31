package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import org.json.JSONObject
import kotlin.math.sqrt

/** Front view of the tower. The dial changes hourly, the outer ring every two minutes. */
internal object TowerClock {
    private val pattern=intArrayOf(2,0,1,1,0,1,1,0,1,1,0,2)

    // Japanese cartridges use place images without a text table.
    fun place(spec:JSONObject,values:Map<String,Int>):String? =
        if (values["day"]==0 && spec.has("captions")) PageCaptions.value(spec,0,values) else null

    // Before the first dawn, the save already contains time and magic even when neither is shown.
    fun magicLimit(v:Map<String,Int>):Int = when (v.getValue("hasMagic")) {
        0 -> 0
        1 -> when (v.getValue("doubleMagic")) { 0 -> 48; 1 -> 96; else -> -1 }
        else -> -1
    }

    fun validOpening(v:Map<String,Int>):Boolean {
        val cap=v.getValue("capacity")
        val limit=magicLimit(v)
        return cap in 48..320 && cap%16==0 && v.getValue("health") in 0..cap &&
            v.getValue("rupees") in 0..999 && (limit==0 || v.getValue("magic") in 0..limit)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>,place:String?,
             text:(String,Float,Float,Float,Int)->Unit) {
        val opening=values.getValue("day")==0
        val time=if (opening) 0 else values.getValue("time")
        face(c,art,time,!opening && values.getValue("night")!=0,false,opening)
        val pen=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (opening) {
            fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
                c.drawBitmap(art.getValue(key),null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),pen)
            }
            val name="place"+values["scene"]
            val plate=art[name]
            if (plate!=null) {
                val width=plate.width*64f/plate.height
                c.drawCenteredImage(plate,null,620f,233f,width,64f,pen)
            } else if (place!=null) text(place,620f,297f,if (place.length>6) 36f else 62f,-5)
            val count=values.getValue("capacity")/16
            val size=38f
            repeat(count) { i ->
                val units=(values.getValue("health")-16*i).coerceIn(0,16)
                val x=620f+(i%10-4.5f)*size
                val y=401f+(i/10-.5f)*size
                c.drawCenteredImage(art.getValue("heart"+((units+3)/4)),null,x,y-size/2,size,size,pen)
            }
            val limit=magicLimit(values)
            if (limit>0) {
                val width=limit*3f
                tile("magicBody",620f,478f,width,40f)
                repeat(2) {
                    c.save()
                    if (it==1) c.scale(-1f,1f,620f,478f)
                    tile("magicEdge",610f-width/2,478f,20f,40f)
                    c.restore()
                }
                val fill=values.getValue("magic")*3f
                if (fill>0) tile("magicFill",620f+(fill-width)/2,478f,fill,20f)
            }
            val amount=values.getValue("rupees").toString().padStart(2,'0')
            val group=PageInk()
            val icon=art.getValue("rupee")
            group.centered(icon,0f,68f)
            amount.forEachIndexed { i,ch -> group.centered(art.getValue(ch.toString()),65f+i*52f,80f) }
            val left=group.shift(620f)
            c.drawCenteredImage(icon,null,left,516f,68f,68f,pen)
            amount.forEachIndexed { i,ch ->
                text(ch.toString(),left+65f+i*52f,550f,80f,0)
            }
        } else readings(c,art,values,time,text)
        pen.color=0xaa0a050f.toInt()
        val edges=c.clipBounds
        c.drawRect(edges.left.toFloat(),863f,edges.right.toFloat(),1080f,pen)
        for (x in Math.floorDiv(edges.left,78)*78 until edges.right step 78)
            c.drawBitmap(art.getValue("ring1"),null,RectF(x.toFloat(),855f,x+78f,874f),pen)
    }

    /** An appointment on the clock: the day, the mask of who it is about, the hour, the house and the room. The words are
     * the four captions from [first] on. */
    fun notice(c:Canvas,art:Map<String,Bitmap>,spec:JSONObject,values:Map<String,Int>,first:Int) {
        val lines=(0..3).map { requireNotNull(PageCaptions.value(spec,first+it,values)) }
        board(c,art)
        line(c,art,lines[0],620f,124f,102f,900f,0xfffcedc2.toInt())
        val pen=Paint(Paint.FILTER_BITMAP_FLAG)
        val mask=art.getValue("item55")
        c.drawCenteredImage(mask,null,286f,456f-195f,390f,390f,pen)
        line(c,art,lines[1],808f,456f,198f,643f,0xffffdf62.toInt())
        line(c,art,lines[2],620f,786f,98f,1066f,0xfffffcf2.toInt())
        line(c,art,lines[3],620f,945f,94f,830f,0xff7df5ff.toInt())
    }

    /** The font has every letter in a cell of its own: set them by what is drawn in it, two dots apart. */
    private fun line(c:Canvas,art:Map<String,Bitmap>,words:String,x:Float,y:Float,h:Float,limit:Float,color:Int) {
        val boxes=words.map { ch -> if (ch==' ') null else inkOf(art.getValue(ch.toString())) }
        val columns=boxes.sumOf { (it?.width() ?: 5)+2 }-2
        val high=boxes.filterNotNull().let { all -> all.maxOf { it.bottom }-all.minOf { it.top } }
        val top=boxes.filterNotNull().minOf { it.top }
        val dot=minOf(h/high,limit/columns)
        // Where the first and the last letter fade out counts for as much as is seen of it.
        fun seen(ch:Char,column:Int):Float {
            val image=art.getValue(ch.toString())
            if (column !in 0 until image.width) return 0f
            return (0 until image.height).maxOf { image.getPixel(column,it) ushr 24 }/255f
        }
        val first=requireNotNull(boxes.first())
        val last=requireNotNull(boxes.last())
        val lead=seen(words.first(),first.left)+seen(words.first(),first.left-1)-1
        val tail=seen(words.last(),last.right-1)+seen(words.last(),last.right)-1
        val pen=Paint(Paint.FILTER_BITMAP_FLAG)
        for (shadow in listOf(true,false)) {
            pen.colorFilter=PorterDuffColorFilter(if (shadow) 0xff0b0516.toInt() else color,PorterDuff.Mode.SRC_IN)
            val down=if (shadow) 5f else 0f
            var at=x-(columns-lead+tail)*dot/2
            words.forEachIndexed { i,ch ->
                boxes[i]?.let { box ->
                    val up=y-high*dot/2+(box.top-top)*dot+down
                    // With the faint dots around it, so nothing is cut where it fades out.
                    val image=art.getValue(ch.toString())
                    val l=minOf(1,box.left)
                    val t=minOf(1,box.top)
                    val r=minOf(1,image.width-box.right)
                    val b=minOf(1,image.height-box.bottom)
                    c.drawBitmap(image,Rect(box.left-l,box.top-t,box.right+r,box.bottom+b),
                        RectF(at-l*dot,up-t*dot,at+(box.width()+r)*dot,up+(box.height()+b)*dot),pen)
                }
                at+=((boxes[i]?.width() ?: 5)+2)*dot
            }
        }
    }

    private fun inkOf(image:Bitmap):Rect {
        val box=Rect()
        for (y in 0 until image.height) for (x in 0 until image.width)
            if (image.getPixel(x,y) ushr 24 > 96) box.union(x,y,x+1,y+1)
        return box
    }

    /** The painted dial alone, dimmed on the tower's stone: something to write on. */
    private fun board(c:Canvas,art:Map<String,Bitmap>) {
        val pen=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val edges=c.clipBounds
        for (y in 0 until 1080 step 224) for (x in -164+Math.floorDiv(edges.left+164,224)*224 until edges.right step 224)
            c.drawBitmap(art.getValue("brick"),null,RectF(x.toFloat(),y.toFloat(),x+224f,y+224f),pen)
        c.drawColor(0xa1000000.toInt())
        c.save()
        repeat(2) {
            c.drawBitmap(art.getValue("lower"),null,RectF(50f,0f,620f,540f),pen)
            c.drawBitmap(art.getValue("upper"),null,RectF(50f,540f,620f,1080f),pen)
            c.scale(-1f,1f,620f,0f)
        }
        pen.color=0x94000000.toInt()
        c.drawRect(50f,0f,1190f,1080f,pen)
        c.restore()
    }

    private fun readings(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>,time:Int,
                         text:(String,Float,Float,Float,Int)->Unit) {
        val minutes=time*1440/65536
        // Centre both labels in the space outside the 80-wide masks.
        val side=(620f-377f-40f)/2
        text("DAY",side,364f,52f,-6)
        text(values.getValue("day").toString(),side,460f,114f,0)
        val digits=intArrayOf(minutes/600,minutes/60%10,minutes%60/10,minutes%10)
        val offsets=floatArrayOf(-56f,-24f,24f,56f)
        val group=PageInk()
        digits.forEachIndexed { i,d ->
            group.centered(art.getValue(d.toString()),offsets[i],44f)
        }
        val clock=group.shift(1240f-side)
        digits.forEachIndexed { i,d -> text(d.toString(),clock+offsets[i],428f,44f,0) }
        val pen=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        pen.color=-1
        c.drawCircle(clock,415f,3.5f,pen)
        c.drawCircle(clock,431f,3.5f,pen)
    }

    fun face(c:Canvas,art:Map<String,Bitmap>,time:Int,night:Boolean,title:Boolean,opening:Boolean=false) {
        val pen=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun tile(key:String,left:Float,top:Float,right:Float,bottom:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(left,top,right,bottom),pen)
        }
        c.save()
        val edges=c.clipBounds
        for (y in 0 until 1080 step 160) for (x in Math.floorDiv(edges.left,160)*160 until edges.right step 160)
            tile("brick",x.toFloat(),y.toFloat(),x+160f,y+160f)
        c.drawColor(0xb3080721.toInt())
        c.translate(620f,if(title) 540f else 425f)
        val scale=(if (title) 500f else 320f)/2400f
        c.scale(scale,scale)
        pen.color=0xff1e1318.toInt()
        c.drawCircle(0f,0f,1900f,pen)
        pen.color=-1
        // The outer and inner rims are twelve-sided, with mirrored pairs of textures.
        c.save()
        val transform=Matrix()
        val source=floatArrayOf(0f,0f,32f,0f,32f,16f,0f,16f)
        val cos30=sqrt(.75f)
        val target=floatArrayOf(0f,-2400f,1200f,-2400*cos30,945f,-1890*cos30,0f,-1890f)
        transform.setPolyToPoly(source,0,target,0,4)
        for (i in pattern.indices) {
            c.save()
            if (i==3 || i==5 || i==7 || i>=9) {
                c.rotate(30f)
                c.scale(-1f,1f)
            }
            c.drawBitmap(art.getValue("ring"+pattern[i]),transform,pen)
            c.restore()
            c.rotate(30f)
        }
        c.restore()
        if (opening) {
            c.restore()
            return
        }
        c.save()
        c.rotate((time*24/65536%12)*30f)
        c.clipPath(Path().apply { addCircle(0f,0f,1800f,Path.Direction.CW) })
        repeat(2) {
            tile("lower",-1800f,-1800f,0f,0f)
            tile("upper",-1800f,0f,0f,1800f)
            c.scale(-1f,1f)
        }
        c.translate(0f,1112f)
        c.clipPath(Path().apply { addCircle(0f,0f,456f,Path.Direction.CW) })
        if (night) c.rotate(135f)
        repeat(2) {
            if (night) tile("moon",0f,-456f,456f,456f)
            else {
                tile("sun",0f,-456f,456f,0f)
                c.scale(1f,-1f)
                tile("sun",0f,-456f,456f,0f)
                c.scale(1f,-1f)
            }
            c.scale(-1f,1f)
        }
        c.restore()
        val hand=Path().apply {
            moveTo(0f,-2200f)
            lineTo(200f,-1800f)
            lineTo(0f,-1600f)
            lineTo(-200f,-1800f)
            close()
        }
        c.save()
        c.clipPath(hand)
        tile("hand",-200f,-2200f,200f,-1600f)
        c.restore()
        pen.style=Paint.Style.STROKE
        pen.color=0xff492321.toInt()
        pen.strokeWidth=24f
        c.drawPath(hand,pen)
        c.restore()
    }
}
