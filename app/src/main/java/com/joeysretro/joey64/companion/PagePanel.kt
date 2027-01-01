package com.joeysretro.joey64.companion

import android.content.Context
import android.graphics.*
import android.widget.FrameLayout
import org.json.JSONObject
import java.nio.ByteBuffer

internal interface MapLayer {
    fun draw(c:Canvas,row:org.json.JSONArray,values:Map<String,Int>)
}

// Big-endian (vertical, horizontal, pen down) records in world units.
internal class LineMap(source:ByteBuffer, layout:org.json.JSONArray):MapLayer {
    private val path=Path()
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=Color.parseColor(layout.getString(2))
        style=Paint.Style.STROKE
        strokeWidth=layout.getDouble(3).toFloat()
    }
    init {
        val start=layout.getInt(0)
        val count=layout.getInt(1)
        require(count in 2..4096 && start in 0..(source.limit()-12*count))
        val bytes=source.duplicate().order(java.nio.ByteOrder.BIG_ENDIAN)
        repeat(count) { i ->
            val pos=start+i*12
            val z=bytes.getFloat(pos)
            val x=bytes.getFloat(pos+4)
            require(z.isFinite() && x.isFinite())
            when(bytes.getFloat(pos+8)) {
                0f -> path.moveTo(x,z)
                1f -> path.lineTo(x,z)
                else -> error("Invalid map line")
            }
        }
    }
    override fun draw(c:Canvas,row:org.json.JSONArray,values:Map<String,Int>) {
        val save=c.save()
        try {
            c.translate(row.getDouble(1).toFloat(),row.getDouble(2).toFloat())
            val scale=row.getDouble(3).toFloat()
            c.scale(scale,scale)
            c.drawPath(path,pen)
        } finally { c.restoreToCount(save) }
    }
}

// The geometry is read once and verified against the exact level bank.
// A frame carries only the player's pose and packed discovery flags.
internal class Survey(source:ByteBuffer,layout:org.json.JSONArray):MapLayer {
    private val framed:Boolean
    private val va=layout.getInt(0)
    private val vc=layout.getInt(1)
    private val count=layout.getInt(3)
    private val points:FloatArray
    private val walls:BooleanArray
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val marker=Path().apply {
        moveTo(39f,0f)
        lineTo(-27f,24f)
        lineTo(-16f,0f)
        lineTo(-27f,-24f)
        close()
    }
    init {
        require(vc in 1..4096 && count in 1..4096)
        // Optional pair of 64-square textures with one shared palette.
        val tail=source.limit()-vc*8-count*16
        require(tail==0 || tail==2*4096+512)
        framed=tail!=0
        points=FloatArray(4*count)
        walls=BooleanArray(count)
        for(i in 0 until count) {
            for(j in 0..1) {
                val address=source.getInt(vc*8+i*8+4*j) and 0xffffff
                val delta=address-va
                require(delta in 0 until vc*12 && delta%12==0)
                val pos=delta/12*8
                points[4*i+2*j]=source.getInt(pos)/65536f
                points[4*i+2*j+1]=source.getInt(pos+4)/65536f
            }
            walls[i]=source.getInt((vc+count+i)*8+4)==0
        }
    }
    override fun draw(c:Canvas,row:org.json.JSONArray,values:Map<String,Int>) {
        c.save()
        if(framed) {
            val bounds=c.clipBounds
            c.clipRect(bounds.left,64,bounds.right,1016)
        }
        c.translate(row.getInt(1).toFloat(),row.getInt(2).toFloat())
        val scale=row.getDouble(3).toFloat()
        val x=values.getValue("px")/65536f
        val y=values.getValue("py")/65536f
        for(first in 0 until count step 30) {
            var mask=values.getValue("seen"+first/30)
            while(mask!=0) {
                val i=first+Integer.numberOfTrailingZeros(mask)
                mask=mask and (mask-1)
                paint.color=if(walls[i]) 0xff402619.toInt() else 0xffa24a21.toInt()
                paint.strokeWidth=if(walls[i]) 9f else 5f
                val p=4*i
                c.drawLine((points[p]-x)*scale,(y-points[p+1])*scale,
                    (points[p+2]-x)*scale,(y-points[p+3])*scale,paint)
            }
        }
        // Keep the arrow's visible span on the map center at every heading.
        // Project the tip and both rear corners before rotating the outline.
        val degrees=-180f*values.getValue("angle")/2147483648f
        val radians=Math.toRadians(degrees.toDouble())
        val forward=kotlin.math.cos(radians).toFloat()
        val side=24f*kotlin.math.abs(kotlin.math.sin(radians)).toFloat()
        val tip=39f*forward
        val rear=-27f*forward
        c.translate(-(minOf(tip,rear-side)+maxOf(tip,rear+side))/2,0f)
        c.rotate(degrees)
        paint.style=Paint.Style.FILL
        paint.color=0xfffff6d6.toInt()
        c.drawPath(marker,paint)
        paint.style=Paint.Style.STROKE
        paint.strokeJoin=Paint.Join.ROUND
        paint.strokeWidth=5f
        paint.color=0xff3a1c11.toInt()
        c.drawPath(marker,paint)
        c.restore()
    }
}

// The route is immutable for this verified bank. Only car indices change each sample.
internal class Course(source:ByteBuffer, layout:org.json.JSONArray, widget:org.json.JSONArray):MapLayer {
    private val line=Path()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val points:Array<PointF>
    private val originX:Float
    private val originY:Float
    private val loop=layout.optJSONObject(5)?.getJSONArray("cubicLoop")
    private val vertical=if(loop==null) 1f else -1f
    private val scale:Float
    init {
        val start=layout.getString(0).toInt(16)
        val count=layout.getInt(1)
        val stride=layout.getInt(2)
        require(count in 2..4096 && stride in 8..256)
        points=Array(count) { i ->
            val a=start+i*stride
            PointF(source.getFloat(a+layout.getInt(3)),source.getFloat(a+layout.getInt(4)))
                .also { require(it.x.isFinite() && it.y.isFinite()) }
        }
        val left=points.minOf { it.x }
        val top=points.minOf { it.y }
        val width=points.maxOf { it.x }-left
        val height=points.maxOf { it.y }-top
        scale=minOf(widget.getInt(4)/width,widget.getInt(3)/height)
        require(scale.isFinite() && scale>0)
        originX=widget.getInt(1)-(left+width*.5f)*scale
        originY=widget.getInt(2)-(top+height*.5f)*scale*vertical
        points.forEachIndexed { i,p ->
            p.x=widget.getInt(1)+(p.x-left-width*.5f)*scale
            p.y=widget.getInt(2)+(p.y-top-height*.5f)*scale*vertical
            if(i==0) line.moveTo(p.x,p.y) else if(loop==null) line.lineTo(p.x,p.y)
        }
        // Closed, positive-Y-up splines store incoming and outgoing handles per node.
        loop?.let { offsets ->
            fun handle(i:Int,side:Int):PointF {
                val delta=offsets.getInt(side)
                fun read(axis:Int):Float {
                    val k=layout.getInt(axis)+delta
                    require(k in 0..stride-4)
                    return source.getFloat(start+i*stride+k).also { require(it.isFinite()) }
                }
                return PointF(originX+read(3)*scale,originY+read(4)*scale*vertical)
            }
            for(i in points.indices) {
                val next=(i+1)%count
                val a=handle(i,1)
                val b=handle(next,0)
                line.cubicTo(a.x,a.y,b.x,b.y,points[next].x,points[next].y)
            }
            line.close()
        }
    }
    override fun draw(c:Canvas,row:org.json.JSONArray,values:Map<String,Int>) {
        paint.style=Paint.Style.STROKE
        paint.strokeJoin=Paint.Join.ROUND
        paint.strokeCap=Paint.Cap.ROUND
        paint.strokeWidth=42f
        paint.color=0xff294669.toInt()
        c.drawPath(line,paint)
        paint.strokeWidth=23f
        paint.color=0xffd8eeff.toInt()
        c.drawPath(line,paint)
        paint.style=Paint.Style.FILL
        for(i in row.getInt(6)-1 downTo 0) {
            val p=if (row.length()>7) {
                val x=Float.fromBits(values.getValue(row.getString(5)+i))
                val y=Float.fromBits(values.getValue(row.getString(7)+i))
                PointF(originX+x*scale,originY+y*scale*vertical)
            } else points[values.getValue(row.getString(5)+i)]
            val r=if(i==0) 25f else 12f
            paint.color=0xff101a31.toInt()
            c.drawCircle(p.x,p.y,r,paint)
            paint.color=if(i==0) 0xffffd128.toInt() else 0xfffd4149.toInt()
            c.drawCircle(p.x,p.y,r-4,paint)
        }
    }
}

/** Draws a page from its profile and the last values. A page that can't be drawn whole isn't drawn: [reject]. */
internal class PagePanel(context: Context, private var spec: JSONObject, private val reject:()->Unit) : FrameLayout(context) {
    private val filter = PageFilter(this, ::paintPage)
    init { setWillNotDraw(false) }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        filter.attach()
    }
    override fun onDetachedFromWindow() {
        filter.detach()
        super.onDetachedFromWindow()
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        filter.changed()
    }
    fun bind(decoded:JSONObject) {
        spec=decoded
    }
    private val ink = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(0x95000000.toInt(), PorterDuff.Mode.SRC_IN)
    }
    private var data: Map<String, Int>? = null
    internal var belowGame = false
    private var dimmed=false
    private var dark = false
    private var title = true
    private var logo: Bitmap? = null
    private var titleArt=emptyMap<String,Bitmap>()
    private var background:Bitmap?=null
    private var art = emptyMap<String,Bitmap>()
    private var course: MapLayer? = null
    private var minimap: Bitmap? = null
    private var lastPlane: IntArray? = null
    private val mapInk=Paint().apply { isFilterBitmap=false }
    private val viewport=Paint().apply { style=Paint.Style.STROKE; color=Color.WHITE }
    // A replacement window can open during a load. Carry only the scene, never the View or its Context.
    class Scene(val spec: JSONObject, val row: Map<String,Int>, val pictures: Map<String,Bitmap>,
                val route: MapLayer?, val plane: IntArray?, val dimmed: Boolean)
    fun scene() = data?.let { Scene(spec, it, art, course, lastPlane, dimmed) }

    fun forget(black: Boolean = false) {
        dark = black
        background = null
        data = null
        course = null
        minimap = null
        lastPlane = null
        art = emptyMap()
        dimmed = false
        title = true
        filter.changed()
    }
    fun present(values: Map<String, Int>?, pictures: Map<String,Bitmap>, route: MapLayer?, plane:IntArray?=null) {
        // A vanished match must not leave the previous roster on the menu.
        // A real pause still holds the page with the normal dim overlay.
        if (values == null && data?.get("@versus") == 1) {
            present(mapOf(PageRows.TITLE to 1), pictures, route)
            return
        }
        val keep = PageHold.retain(values)
        val nextBackground = if (keep && data != null) background else pictures["bg"] ?: background
        val backgroundChanged=background !== nextBackground
        background=nextBackground
        val nextLogo = pictures["logo"] ?: logo
        // The castle behind the title can come after it.
        val logoChanged = nextLogo !== logo || pictures[LevelPictures.CASTLE].let { it != null && it !== titleArt["castle"] }
        if (logoChanged) titleArt=pictures + pictures.filterKeys { it.startsWith("@title/") }
            .mapKeys { it.key.removePrefix("@title/") }
        logo = nextLogo
        if (keep) {
            // A short interruption (e.g. rotating the camera) is not a pause.
            val dim = PageHold.dim(values)
            if (dimmed != dim || backgroundChanged || logoChanged) {
                dimmed = dim
                filter.changed()
            }
            return
        }
        val nextTitle = values?.get(PageRows.TITLE) == 1
        var changed=dimmed || backgroundChanged || logoChanged || title != nextTitle
        title = nextTitle
        dimmed=false
        val live = values?.takeUnless { it[PageRows.TITLE] == 1 }
        if (plane==null || live==null) {
            lastPlane=null
            minimap=null
        } else {
            val first=plane.size-1281
            val last=lastPlane
            val prefix=spec.optString("indexedPalettePrefix")
            val palette=if (prefix.isEmpty()) null else {
                require(spec.optBoolean("indexedCI4"))
                IntArray(8) { live.getValue(prefix+it) }
            }
            if (palette!=null && palette.indices.any { data?.get(prefix+it)!=palette[it] }) changed=true
            val dimensions=if (spec.optBoolean("indexedSize")) live.getValue("dimensions") else 0
            changed=changed || last==null || last.size!=plane.size || (dimensions!=0 && data?.get("dimensions")!=dimensions) ||
                (first until plane.lastIndex).any { plane[it]!=last[it] }
            if (changed) {
                val rows=spec.optInt("indexedRows16",0)
                val width=if (dimensions!=0) dimensions ushr 16 else 64
                val height=if (dimensions!=0) dimensions and 65535 else if (rows in 1..64) rows else 64
                require(width in 1..64 && height in 1..64)
                val packed=spec.optBoolean("indexedCI4")
                require(!packed || rows!=0)
                val colors=IntArray(width*height) { i ->
                    val index=if(packed) (plane[first+i/8] ushr (28-4*(i%8))) and 15
                        else (plane[first+i/4] ushr (24-8*(i%4))) and 255
                    if (rows==0) (plane[first+1024+index] ushr 8) or 0xff000000.toInt()
                    else {
                        val pair=palette?.get(index/2) ?: plane[first+1024+index/2]
                        val rgba=if (index%2==0) pair ushr 16 else pair and 65535
                        fun channel(shift:Int):Int {
                            val v=(rgba ushr shift) and 31
                            return (v shl 3) or (v ushr 2)
                        }
                        Color.argb((rgba and 1)*255,channel(11),channel(6),channel(1))
                    }
                }
                val bitmap=minimap?.takeIf { it.width==width && it.height==height } ?: Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                bitmap.setPixels(colors,0,width,0,0,width,height)
                minimap=bitmap
                lastPlane=plane
            }
        }
        course=route
        if (!changed && art === pictures && PageRows.sameDisplay(spec,data,live)) return
        data = live
        art = pictures
        filter.changed()
    }
    override fun onDraw(c: Canvas) {
        if (!filter.showing) paintPage(c)
    }

    private fun paintPage(c: Canvas) {
        val checkpoint=c.save()
        fun refuse(e:Throwable) {
            com.joeysretro.joey64.JLog.e("Joey64Page","not drawn: $e")
            // A broken dependency, including an absent glyph, rejects the entire frame.
            c.restoreToCount(checkpoint)
            c.drawColor(Color.BLACK)
            data=null
            reject()
        }
        try {
            drawPage(c)
            if (dimmed && (data!=null || belowGame)) c.drawColor(0x80000000.toInt())
        } catch (e:Exception) {
            refuse(e)
            return
        } catch (e:OutOfMemoryError) {
            refuse(e)
            return
        }
        c.restoreToCount(checkpoint)
    }
    private fun drawPage(c: Canvas) {
        c.drawColor(Color.BLACK)
        if (dark) return
        val s=minOf(width/1240f,height/1080f)
        // The custom cups reuse the same course number. The loaded course
        // header selects both the preview and its matching name.
        val moment = if (title) null else data?.let { PageRows.moment(spec,it) }
        val preview = if (title) null else moment?.let { art[it.optString("bg")] } ?: data?.get("raceCard")?.let { art["track$it"] }
        (preview ?: background)?.let {
            val fill=maxOf(width.toFloat()/it.width,height.toFloat()/it.height)
            val x=(width-it.width*fill)/2
            val y=if (spec.optBoolean("alignTop")) 0f else (height-it.height*fill)/2
            c.drawBitmap(it,null,RectF(x,y,width-x,y+it.height*fill),ink)
        }
        (moment ?: spec).optJSONArray("wash")?.let { wash ->
            val rgb=Color.parseColor(wash.getString(0)) and 0xffffff
            c.drawColor(rgb or ((255*wash.getDouble(1)).toInt() shl 24))
        } ?: c.drawColor(0xad191309.toInt())
        if (title) {
            val image = logo ?: return
            c.translate((width-1240*s)/2,(height-1080*s)/2)
            c.scale(s,s)
            PageBanks.drawTitle(c,spec.getJSONObject("logo"),titleArt,image)
            return
        }
        val values=data ?: return
        c.save()
        c.translate((width-1240*s)/2,(height-1080*s)/2)
        c.scale(s,s)
        art["@level"]?.let { LevelPictures.draw(c, it, spec.has("courseTable") || spec.has("levelAreas"), ink) }
        if (values[PageRows.MOMENT] != null && spec.has("tattles")) {
            TattleCard.draw(c, art, spec, values)
            c.restore()
            return
        }
        if (BattleBook.active(spec, values)) {
            BattleBook.draw(c, art, spec, values)
            c.restore()
            return
        }
        if (values["@instrument"]==1 && InstrumentPage.draw(c,art,values,spec.optString("instrument")=="town")) {
            c.restore()
            return
        }
        var measuring: PageInk? = null
        fun picture(key: String,x: Float,y: Float,h: Float, glyph: Boolean) {
            val im=art.getValue(key)
            val w=h*im.width/im.height
            val left=if (glyph) x-w/2 else PageInk.start(im,x,w)
            measuring?.let { it.add(im,left,w); return }
            val box=RectF(left,y-h/2,left+w,y+h/2)
            // Keep advances based on the source ink, including when an atlas
            // has no transparent gutter for bilinear filtering.
            val padded=if (key.length==1) art["@padded/"+key] else null
            if (padded!=null) box.inset(-h/im.height,-h/im.height)
            box.offset(2f,5f)
            c.drawBitmap(padded ?: im,null,box,shade)
            box.offset(-2f,-5f)
            c.drawBitmap(padded ?: im,null,box,ink)
        }
        fun draw(key:String,x:Float,y:Float,h:Float) = picture(key,x,y,h,false)
        fun drawText(content:String,x:Float,y:Float,h:Float,gap:Int,leftAligned:Boolean,group:PageInk?=null,
                     maxWidth:Float=Float.POSITIVE_INFINITY,inked:Boolean=false) {
            // Letters in tiles of one width: each takes the room of its own ink.
            val inks=if(inked) content.map { ch -> if(ch==' ') null else PageInk.extent(art.getValue(ch.toString())) } else null
            val widths=content.map { ch -> if(ch==' ') h*.55f else if(ch=='.' && art.getValue(".").height<(art["0"]?.height ?: 0)/2) h*.31f else art.getValue(ch.toString()).let { h*it.width/it.height } }
            fun run(start:Float, bounds:PageInk?, scale:Float=1f) {
                var left=start
                content.forEachIndexed { j,ch ->
                    val edges=inks?.get(j)
                    val xx=left+widths[j]*scale*(.5f-(edges?.start ?: 0f))
                    if (ch!=' ') {
                        val key=ch.toString()
                        val im=art.getValue(key)
                        val raised=ch.code==39 && art["@raisedApostrophe"]!==art["'"] && im.height<art.getValue("0").height
                        val dot=ch=='.' && im.height<(art["0"]?.height ?: 0)/2
                        val size=scale*when { raised -> h*.33f; dot -> h*.31f; else -> h }
                        if (bounds!=null) {
                            val width=size*im.width/im.height
                            bounds.add(im,xx-width/2,width)
                        } else picture(key,xx,when { raised -> y-h*scale*.32f; dot -> y+h*scale*.32f; else -> y },size,true)
                    }
                    left+=(widths[j]*(edges?.let { it.end-it.start } ?: 1f)+gap)*scale
                }
            }
            if (leftAligned) {
                run(x,group)
                return
            }
            val bounds=PageInk().apply { run(0f,this) }
            val scale=bounds.fit(maxWidth)
            run(x+bounds.shift(0f)*scale,group,scale)
        }
        fun text(content:String,x:Float,y:Float,h:Float,gap:Int) = drawText(content,x,y,h,gap,false)
        fun counter(icon:String,field:String,x:Float,y:Float,h:Float,room:Int=1040) {
            val num=values.getValue(field).toString()
            val unit=minOf(h,room/(1.9f+.72f*num.length))
            val digits=unit*(1.9f+.36f*num.length)
            val bounds=PageInk()
            bounds.centered(art.getValue(icon),.5f*unit,unit)
            bounds.centered(art.getValue("times"),1.45f*unit,.55f*unit)
            drawText(num,digits,y,.72f*unit,-3,false,bounds)
            val left=bounds.shift(x)
            draw(icon,left+.5f*unit,y,unit)
            draw("times",left+1.45f*unit,y,.55f*unit)
            text(num,left+digits,y,.72f*unit,-3)
        }
        val words=spec.optJSONObject("strings")
        fun line(value:String,left:Float,y:Float,size:Float,limit:Float,color:Int=0xff221d17.toInt(),pixels:Boolean=false) {
            val widths=value.map { ch ->
                if(ch==' ') .5f else art.getValue(ch.toString()).let { it.width.toFloat()/it.height }
            }
            val font=minOf(size,limit/(widths.sum()+.057f*widths.size))
            var cursor=left
            ink.colorFilter=PorterDuffColorFilter(color,PorterDuff.Mode.SRC_IN)
            ink.isFilterBitmap=!pixels
            value.forEachIndexed { index,ch ->
                val right=cursor+widths[index]*font
                if(ch!=' ') {
                    val glyph=art.getValue(ch.toString())
                    val bounds=measuring
                    if (bounds!=null) bounds.add(glyph,cursor,right-cursor)
                    // Small letters drawn large keep their pixels, with their faint edges filled in.
                    else repeat(if (pixels) 2 else 1) { c.drawBitmap(glyph,null,RectF(cursor,y-font/2,right,y+font/2),ink) }
                }
                cursor=right+font*.057f
            }
            ink.colorFilter=null
            ink.isFilterBitmap=true
        }
        val races=RaceRows(c,values,::draw,::text)
        val courseTable = spec.optJSONObject("courseTable")
        val levelMaps = LevelPictures.maps(spec)
        val level = values["level"]?.toString()
        val mapped = courseTable != null && level != null && values["area"] == 1 && courseTable.getJSONObject("maps").has(level)
        val regions=spec.optJSONArray("overworld")
        val region=regions?.let { maps ->
            (0 until maps.length()).firstOrNull { index ->
                val entry=maps.getJSONArray(index)
                val area=entry.getInt(0)
                values["scene"]==81+area && values["map"]==area &&
                    (entry.length()==5 || values[entry.getString(5)]==entry.getInt(6))
            }
        }
        val expanded=if (regions!=null && region==null && moment==null && PageRows.hasPlace(spec,values)) spec.getJSONObject("unmapped") else null
        if (values["@versus"] == 1) {
            when (spec.getString("versus")) {
                "challenge" -> PerfectFile.draw(c, art, values, spec)
                "scores" -> MatchScores.draw(c, art, values, requireNotNull(words))
                "radar" -> VersusRadar.draw(c, art, values)
                "race" -> {
                    RoadDashboard.draw(c, art, values)
                    val sign = spec.getJSONArray("page").getJSONArray(1 + values.getValue("course"))
                    text(sign.getString(4), 620f, 146f, sign.getInt(3).toFloat(), 3)
                    for (i in 0..1) {
                        val x = 267f + i*706f
                        text(values.getValue("place$i").toString(), x, 811f, 132f, 6)
                        text("P" + (i+1), x, 994f, 65f, 4)
                    }
                }
            }
            c.restore()
            return
        }
        val widgets=PageRows.select(spec,values)
        fun centeredGroup(center: Float, render: (Float) -> Unit) {
            val bounds = PageInk()
            measuring = bounds
            render(0f)
            measuring = null
            render(bounds.shift(center))
        }
        val grouped=if (spec.optJSONArray("page")?.optJSONArray(0)?.optString(0)=="standings") {
            races.drawGroups(widgets,::centeredGroup)
        } else emptySet()
        for (i in 0 until widgets.length()) {
            val main = widgets.getJSONArray(i)
            if (main in grouped) continue
            val row = if (courseTable != null && !mapped && main.getString(0) in listOf("counter", "redCoins"))
                courseTable.getJSONObject(if (values["coinsShown"] == 0) "largePair" else "large")
                    .getJSONArray(if (main.getString(0) == "counter") main.getString(5) else "redCoins") else expanded?.optJSONArray(i.toString()) ?: main
            if (expanded!=null && i==4 && "card"+values["scene"] in art) continue
            val x=row.getDouble(1).toFloat()
            val y=row.getDouble(2).toFloat()
            val h=row.getInt(3).toFloat()
            when (row.getString(0)) {
                "panel" -> {
                    val half = row.getInt(4)/2f
                    val radius = row.getInt(5).toFloat()
                    ink.color = 0x99000000.toInt()
                    c.drawRoundRect(x-half,y-h/2,x+half,y+h/2,radius,radius,ink)
                    ink.alpha = 255
                }
                "courseTitle" -> {
                    val title = spec.getJSONObject("courseNames").optString(requireNotNull(level))
                    if (title.isNotEmpty()) {
                        val size = minOf(h, row.getInt(4) / title.length.toFloat())
                        text(title, x, y, size, -(size*.065f).toInt())
                    }
                }
                "starName" -> CourseStars.name(row,spec,values,art,::draw)
                "area" -> OwnAreas.draw(c, spec, values, art, ink, ::draw) { icon, field, cx, cy, size -> counter(icon, field, cx, cy, size) }
                "redCoins" -> CourseStars.coins(row,values,::draw)
                "commandDeck" -> CommandDeck.draw(c,art,values,spec,requireNotNull(minimap))
                "rescueScope" -> RescueScope.draw(c,art,values)
                "indexedMap" -> {
                    val tile=requireNotNull(minimap)
                    if (spec.has("indexedRows16")) {
                        val half=h*32f/tile.height
                        val turn=row.optString(4)
                        if(turn.isNotEmpty()) {
                            c.save()
                            c.rotate(-values.getValue(turn)*(360f/65536f),x,y)
                        }
                        c.drawBitmap(tile,null,RectF(x-half,y-h/2,x+half,y+h/2),mapInk)
                        if(turn.isNotEmpty()) c.restore()
                        continue
                    }
                    val unit=h/maxOf(tile.width,tile.height)
                    val halfWidth=tile.width*unit/2
                    val halfHeight=tile.height*unit/2
                    val box=RectF(x-halfWidth,y-halfHeight,x+halfWidth,y+halfHeight)
                    c.drawBitmap(tile,null,box,mapInk)
                    val step=unit/(values["radarScale"] ?: 1)
                    val left=box.left+values.getValue("cameraX")*step
                    val top=box.top+values.getValue("cameraY")*step
                    viewport.strokeWidth=maxOf(2f,unit*.24f)
                    c.drawRect(maxOf(left,box.left),maxOf(top,box.top),
                        minOf(box.right,left+row.getInt(4)*step),
                        minOf(box.bottom,top+row.getInt(5)*step),viewport)
                }
                "carriedItems" -> if (row.optString(4)=="castleVault") CastleVault.draw(c,art,values) else {
                    val n=values.getValue("carried")
                    val cols=kotlin.math.ceil(kotlin.math.sqrt(n.toDouble())).toInt()
                    val rows=(n+cols-1)/cols
                    val step=minOf(h,1160f/cols,1010f/rows)
                    for (i in 0 until n) {
                        val id=(values.getValue("slots"+i/4) ushr (24-8*(i%4))) and 255
                        val span=minOf(cols,n-i/cols*cols)
                        val cx=x+(i%cols-(span-1)*.5f)*step
                        val cy=y+(i/cols-(rows-1)*.5f)*step
                        draw("frame",cx,cy,step*.96f)
                        draw("i"+id,cx,cy,step*.64f)
                    }
                }
                "exploredGrid" -> {
                    val cols=row.getInt(4)
                    val rows=row.getInt(5)
                    val step=row.getInt(8)
                    val tiles=row.getJSONObject(9)
                    val px=(values.getValue("px")-row.getInt(6))/step
                    val pz=(values.getValue("pz")-row.getInt(7))/step
                    // The game clears a high-bit-first mask as each cell is explored.
                    val visible=(0 until cols*rows).filter { i ->
                        values.getValue("fog"+i/8) and (128 ushr (i%8)) == 0
                    }
                    require(pz*cols+px in visible)
                    val left=visible.minOf { it%cols }
                    val right=visible.maxOf { it%cols }
                    val top=visible.minOf { it/cols }
                    val bottom=visible.maxOf { it/cols }
                    val unit=minOf(h/maxOf(7,bottom-top+1),1160f/(right-left+1))
                    fun cx(col:Int)=x+(col-(left+right)*.5f)*unit
                    fun cy(r:Int)=y+((top+bottom)*.5f-r)*unit
                    for (i in visible) {
                        val kind=(values.getValue("cells"+i/4) ushr (24-8*(i%4))) and 255
                        val tile=art.getValue(tiles.getString(kind.toString()))
                        val u=cx(i%cols)
                        val v=cy(i/cols)
                        val half=(unit+1)/2
                        c.drawBitmap(tile,null,RectF(u-half,v-half,u+half,v+half),ink)
                    }
                    val old=ink.color
                    ink.color=0xffffe892.toInt()
                    c.drawCircle(cx(px),cy(pz),unit*.32f,ink)
                    ink.color=0xffff493a.toInt()
                    c.drawCircle(cx(px),cy(pz),unit*.25f,ink)
                    ink.color=old
                }
                "billiards" -> {
                    val extent=row.getDouble(4).toFloat()
                    val colors=row.getJSONArray(5)
                    require(extent>0 && h in 1f..580f)
                    fun rect(cx:Float,cy:Float,rx:Float,ry:Float)=RectF(cx-rx,cy-ry,cx+rx,cy+ry)
                    fun disk(cx:Float,cy:Float,r:Float,color:Int) {
                        ink.color=color
                        c.drawCircle(cx,cy,r,ink)
                    }
                    c.drawBitmap(art.getValue("rail"),null,rect(x,y,h+34,h/2+34),ink)
                    ink.color=0xff134034.toInt()
                    c.drawRect(rect(x,y,h+12,h/2+12),ink)
                    ink.color=0xff09714e.toInt()
                    c.drawRect(rect(x,y,h,h/2),ink)
                    for(i in -1..1) for(j in listOf(-1,1))
                        disk(x+i*h,y+j*h/2,27f,0xff080f15.toInt())
                    val centers=Array(16) { i ->
                        if(values.getValue("state$i")==0) return@Array null
                        // The high word of each double preserves more than enough precision at table scale.
                        fun coord(prefix:String)=Double.fromBits(values.getValue(prefix+i).toLong() shl 32).toFloat()
                        val side=coord("side")
                        val length=coord("long")
                        require(kotlin.math.abs(side)<=extent*.6f && kotlin.math.abs(length)<=extent*1.1f)
                        android.graphics.PointF(length,side)
                    }
                    for(i in 15 downTo 0) {
                        val center=centers[i] ?: continue
                        var nearest=6f
                        for(other in centers) {
                            if(other==null || other===center) continue
                            nearest=minOf(nearest,kotlin.math.hypot(center.x-other.x,center.y-other.y))
                        }
                        val color=Color.parseColor(colors.getString(if(i<=8) i else i-8))
                        fun ball(u:Float,v:Float,r:Float) {
                            disk(u,v+2,r+1,0xff09131e.toInt())
                            disk(u,v,r,if(i>8) 0xfffffdf4.toInt() else color)
                            if(i>8) {
                                ink.color=color
                                c.drawRect(rect(u,v,.86f*r,.5f*r),ink)
                            }
                            if(i==0) disk(u,v,r*.18f,0xffb5382b.toInt())
                            else if(r>=24f) {
                                disk(u,v,r*.61f,Color.WHITE)
                                val number=art.getValue(i.toString())
                                val left=PageInk().apply { addDarkNumber(number,r*.84f) }.shift(u)
                                c.drawBitmap(number,null,RectF(left,v-r*.42f,left+r*.84f,v+r*.42f),ink)
                            }
                        }
                        if(i!=0) ball(x+(if(i<=8) i-4.5f else i-12f)*139,y+(if(i<=8) -420 else 420),56f)
                        ball(x+center.x*h/extent,y+center.y*h/extent,maxOf(1f,nearest/2)*h/extent)
                    }
                    ink.color=Color.WHITE
                }
                "scorecard" -> {
                    val hole=values.getValue("hole")
                    val delta=(0 until hole).sumOf { values.getValue("score$it")-values.getValue("par$it") }
                    text(row.getString(4),422f,100f,61f,-4)
                    draw("player",929f,96f,141f)
                    text(if(delta>0) "+$delta" else delta.toString(),1110f,100f,84f,-6)
                    for(half in 0..1) {
                        val top=251f+half*355
                        text("NO",112f,top,44f,-4)
                        text("PAR",112f,top+103,44f,-4)
                        text("HITS",112f,top+206,44f,-4)
                        for(col in 0..8) {
                            val index=half*9+col
                            val center=263f+111*col
                            if(index==hole) {
                                ink.color=0xffffdc52.toInt()
                                c.drawRoundRect(center-52,top-49,center+52,top+257,12f,12f,ink)
                            }
                            ink.color=when {
                                index==hole -> 0xff146252.toInt()
                                col%2==1 -> 0xff194644.toInt()
                                else -> 0xff123e3b.toInt()
                            }
                            val inset=if(index==hole) 5 else 0
                            c.drawRoundRect(center-52+inset,top-49+inset,center+52-inset,top+257-inset,12f,12f,ink)
                            ink.color=Color.WHITE
                            text((index+1).toString(),center,top,61f,-3)
                            text(values.getValue("par$index").toString(),center,top+103,70f,0)
                            if(index<hole) text(values.getValue("score$index").toString(),center,top+206,72f,-2)
                        }
                    }
                    text("HOLE",186f,965f,56f,-5)
                    text((hole+1).toString(),367f,965f,92f,-4)
                    text("STROKES",774f,965f,56f,-5)
                    text(values.getValue("strokes").toString(),1052f,965f,92f,-4)
                }
                "sheet" -> {
                    val w=row.getInt(5).toFloat()
                    if(row.length()>6) ink.colorFilter=PorterDuffColorFilter(Color.parseColor(row.getString(6)),PorterDuff.Mode.MULTIPLY)
                    c.drawBitmap(art.getValue(row.getString(4)),null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),ink)
                    ink.colorFilter=null
                }
                // A line in its own colour: a word, one picked by a value, or a count of 60ths as a clock.
                "inkLine" -> {
                    val key=row.getString(4)
                    val value=if (key=="clock") {
                        val sec=values.getValue(row.getString(7))/60
                        (sec/60).toString().padStart(2,'0')+":"+(sec%60).toString().padStart(2,'0')
                    } else words!!.getString(if (row.length()>7) key+values.getValue(row.getString(7)) else key)
                    centeredGroup(x) { offset -> line(value,offset,y,h,row.getInt(5).toFloat(),Color.parseColor(row.getString(6)),true) }
                }
                "line", "centerLine", "linePair", "iconLine" -> {
                    val key=row.getString(4)
                    val value=when {
                        key=="clock" -> {
                            val ticksPerSecond = row.optInt(7, 60)
                            require(ticksPerSecond == 50 || ticksPerSecond == 60)
                            val sec = values.getValue(row.getString(6)) / ticksPerSecond
                            (sec/60).toString().padStart(2,'0')+":"+(sec%60).toString().padStart(2,'0')
                        }
                        key.startsWith("{") -> values.getValue(key.drop(1).dropLast(1)).toString()
                        row.getString(0)=="linePair" -> words!!.getString(key)
                        row.length()>6 -> words!!.getString(key+values.getValue(row.getString(6)))
                        else -> words!!.getString(key)
                    }
                    val limit=row.getInt(5).toFloat()
                    when(row.getString(0)) {
                        "line" -> line(value,x,y,h,limit)
                        "linePair" -> centeredGroup(x) { offset ->
                            line(value,offset,y,h,limit)
                            val next=row.getString(6)
                            val label=if(next.startsWith("{")) values.getValue(next.drop(1).dropLast(1)).toString()
                                else words!!.getString(next)
                            line(label,offset+row.getInt(7),y,row.getInt(8).toFloat(),row.getInt(9).toFloat())
                        }
                        "iconLine" -> centeredGroup(x) { offset ->
                            val icon=art.getValue(row.getString(6))
                            val width=row.getInt(7).toFloat()
                            val height=row.getInt(8).toFloat()
                            val bounds=measuring
                            if (bounds!=null) bounds.add(icon,offset,width)
                            else c.drawBitmap(icon,null,RectF(offset,y-height/2,offset+width,y+height/2),ink)
                            line(value,offset+width+row.getInt(9),y,h,limit)
                        }
                        else -> centeredGroup(x) { offset -> line(value,offset,y,h,limit) }
                    }
                }
                "entries" -> {
                    val level=values.getValue(row.getString(8))
                    var cy=y
                    for (idx in 0 until row.getInt(4)) {
                        if(level<values.getValue(row.getString(7)+idx)) continue
                        val status=values.getValue(row.getString(6)+idx)
                        val tint=when(status) {
                            1 -> 0xff18583b.toInt()
                            2 -> 0xffa6241c.toInt()
                            else -> 0xff5f503c.toInt()
                        }
                        ink.color=0x463e3119
                        c.drawRect(x,cy-h*1.19f,x+1010,cy-h*1.19f+2,ink)
                        ink.color=Color.WHITE
                        line(words!!.getString(row.getString(5)+idx),x,cy,h,735f)
                        line(words.getString("state"+status),x+779,cy,h*.79f,235f,tint)
                        cy+=row.getInt(9)
                    }
                }
                "arrow" -> {
                    ink.color=0xffffd463.toInt()
                    c.drawRect(x-h*.76f,y-h*.13f,x,y+h*.13f,ink)
                    val head=Path()
                    head.moveTo(x-h*.08f,y-h*.48f)
                    head.lineTo(x+h*.67f,y)
                    head.lineTo(x-h*.08f,y+h*.48f)
                    head.close()
                    c.drawPath(head,ink)
                    ink.color=Color.WHITE
                }
                "targetScope" -> TargetScope.draw(c,art,values)
                "spiral" -> SpiralMountain.draw(c,art,values)
                "formation" -> FlightFormation.draw(c,art,values)
                "storybook" -> Storybook.draw(c)
                "teamSheet" -> TeamSheet.draw(c,art,values,spec,::draw,::text)
                "stadiumParty" -> StadiumParty.draw(c,art,values,spec)
                "arena" -> BattleField.draw(c,art,values,spec,::draw,::text,::centeredGroup)
                "dashboard" -> RoadDashboard.draw(c,art,values)
                "tennisBoard" -> TennisBoard.draw(c,art,values)
                "podRace" -> PodRace.draw(c,art,values)
                "skyCircuit" -> SkyCircuit.draw(c,art,values)
                "towerClock" -> TowerClock.draw(c,art,values,TowerClock.place(spec,values),::text)
                "farmVoting" -> FarmCalendar.voting(c,art,spec,values)
                "towerNotice" -> TowerClock.notice(c,art,spec,values,row.getInt(4))
                "pubBoard" -> PubBoard.draw(c,art,values)
                "cloudFlight" -> CloudFlight.draw(c,art,values)
                "cloudShards" -> CloudFlight.shards(c,art,values)
                "kongTree" -> KongTree.draw(c,art,values)
                "balloonCourse" -> BalloonCourse.draw(c,art,values)
                "balloonPickups" -> BalloonCourse.pickups(c,art)
                "waveRace" -> WaveRace.draw(c,art,values)
                "rebelBriefing" -> RebelBriefing.draw(c,art,values,spec)
                "smashStage" -> SmashStage.draw(c,art,values)
                "smashPlatforms" -> SmashStage.targets(c,art,values,platforms = true)
                "smashRace" -> SmashStage.race(c,art,values)
                "smashTargets" -> SmashStage.targets(c,art,values)
                "partyIslands" -> PartyIslands.draw(c,art,values)
                "fruitBook" -> FruitBook.draw(c,art,values)
                "beetleDash" -> BeetleDash.draw(c,art,values)
                "perfectFile" -> PerfectFile.draw(c,art,values,spec)
                "dirtTrack" -> DirtTrack.draw(c,art,values)
                "townScroll" -> TownScroll.draw(c,art,values)
                "snapAlbum" -> SnapAlbum.draw(c,art,values)
                "teamCard" -> TeamCard.draw(c,art,spec,values)
                "templeWall" -> TemplePuzzle.wall(c,art.getValue("stone"))
                "templePuzzle" -> TemplePuzzle.draw(c,art,values)
                "worldCard" -> WorldCard.draw(c,art,values)
                "partyTable" -> PartyTable.draw(c,art,values)
                "clancer" -> Clancer.draw(c,art,values)
                "exoticWheel" -> ExoticWheel.draw(c,art,values)
                "bombBase" -> BombBase.draw(c,art,values)
                "dungeonAltar" -> DungeonAltar.draw(c,art,values,::draw,::text)
                "marineBar" -> MarineBar.draw(c,art,values)
                "snowTown" -> SnowTown.draw(c,art,values,::draw,::text)
                "flightDeck" -> FlightDeck.draw(c,art,values)
                "roadPack" -> RoadPack.draw(c,art,values)
                "gadgetWatch" -> GadgetWatch.draw(c,art,values)
                "nabooRack" -> NabooRack.draw(c,art,values)
                "digScanner" -> DigScanner.draw(c,art,values,spec)
                "farmCalendar" -> FarmCalendar.draw(c,art,values)
                "evidenceCase" -> EvidenceCase.draw(c,art,values)
                "greenBoard" -> GreenBoard.draw(c,art,values)
                "heroCheck" -> HeroCheck.draw(c,art,values)
                "forestHelper" -> ForestHelper.draw(c,art,values)
                "geminiChamber" -> GeminiChamber.draw(c,art,values)
                "hydroScope" -> HydroScope.draw(c,art,values)
                "indyBoard" -> IndyBoard.draw(c,art,values)
                "lumGrove" -> LumGrove.draw(c,art,values)
                "bayBridge" -> BayBridge.draw(c,art,values)
                "robotArena" -> RobotArena.draw(c,art,values)
                "partyPopUp" -> PartyPopUp.draw(c,art,values)
                "spiritAtlas" -> SpiritAtlas.draw(c,art,values,spec,::draw,::text)
                "duckClock" -> DuckClock.draw(c,art,values)
                "snowBoards" -> SnowBoards.draw(c,art,values)
                "sunsetHighway" -> SunsetHighway.draw(c,art,values)
                "tankScope" -> TankScope.draw(c,art,values)
                "gothicWindow" -> GothicWindow.draw(c,art,values)
                "rushNeon" -> RushNeon.draw(c,art,values)
                "gripTape" -> GripTape.draw(c,art,values)
                "siliconCircuit" -> SiliconCircuit.draw(c,art,values)
                "siteSurvey" -> SiteSurvey.draw(c,art,values)
                "hunterBow" -> HunterBow.draw(c,art,values)
                "skiLift" -> SkiLift.draw(c,art,values)
                "pitWall" -> PitWall.draw(c,art,values)
                "speedwaySign" -> SpeedwaySign.draw(c,art,values)
                "cornerCards" -> CornerCards.draw(c,art,values)
                "campaignChart" -> CampaignChart.draw(c,art,values)
                "gloveBall" -> GloveBall.draw(c,art,values)
                "blitzField" -> BlitzField.draw(c,art,values)
                "toyTrack" -> ToyTrack.draw(c,art,values)
                "deskRace" -> DeskRace.draw(c,art,values)
                "spyTV" -> SpyTV.draw(c,art,values)
                "channelName" -> SpyTV.heading(c,art,row.getJSONArray(4).getString(values.getValue("scene")))
                "vertRamp" -> VertRamp.draw(c)
                "canopyBridge" -> CanopyBridge.draw(c,art,values)
                "splitGate" -> SplitGate.draw(c,art,values)
                "visor" -> RacingVisor.draw(c,art,values)
                "tonicFizz" -> TonicFizz.draw(c,art,values)
                "ticketBooth" -> TicketBooth.draw(c,art,values)
                "neonRoute" -> NeonRoute.draw(c,art,values)
                "silkCourt" -> SilkCourt.draw(c,values)
                "ironGate" -> IronGate.draw(c,art,values)
                "overdriveTracker" -> OverdriveTracker.draw(c,art,values)
                "trophyWall" -> TrophyWall.draw(c,art,values)
                "parkGuide" -> ParkGuide.draw(c,art,values)
                "starOrbit" -> StarOrbit.draw(c,art,values)
                "supplyCrate" -> SupplyCrate.draw(c,art,values)
                "festivalStall" -> FestivalStall.draw(c,art,values)
                "shelterDoor" -> ShelterDoor.draw(c,art,values)
                "derbyCircuit" -> DerbyCircuit.draw(c,art,values)
                "aidynJournal" -> {
                    AidynJournal.draw(c,art,values,widgets)
                    break
                }
                "hiveOrder" -> {
                    HiveOrder.draw(c,art,values,widgets)
                    break
                }
                "gridGantry" -> {
                    GridGantry.draw(c,art,values,widgets)
                    break // the remaining rows provide the resident driver names
                }
                "alleyFight" -> AlleyFight.draw(c,art,values)
                "clayMold" -> ClayMold.draw(c,art,values)
                "tongueTrail" -> TongueTrail.draw(c,art,values)
                "novaBomb" -> NovaBomb.draw(c,art,values)
                "carrierLaunch" -> CarrierLaunch.draw(c,art,values)
                "alpineRun" -> AlpineRun.draw(c,art,values)
                "ringLights" -> RingLights.draw(c,art,values)
                "nitroRing" -> NitroRing.draw(c,art,values)
                "sinTarget" -> SinTarget.draw(c,art,values)
                "cryptLid" -> CryptLid.draw(c,art,values)
                "puzzleGrid" -> PuzzleGrid.draw(c,art,values)
                "capsuleGlass" -> CapsuleGlass.draw(c,art,values)
                "goldBlades" -> GoldBlades.draw(c,art,values)
                "moveBook" -> MoveBook.draw(c,art,spec,values)
                "championBelt" -> ChampionBelt.draw(c,art,values)
                "pitBoard" -> PitBoard.draw(c,art,values)
                "bullCircuit" -> BullCircuit.draw(c,art,values)
                "skylineWeb" -> SkylineWeb.draw(c,art,values)
                "fieldCase" -> FieldCase.draw(c,art,values)
                "starFlight" -> StarFlight.draw(c,art,values)
                "wonderWorks" -> WonderWorks.draw(c,art,values)
                "convoyRadio" -> ConvoyRadio.draw(c,art,values)
                "mazeTreats" -> MazeTreats.draw(c,art,values)
                "toyBox" -> ToyBox.draw(c,art,values)
                "channelDial" -> ChannelDial.draw(c,art,values)
                "aeroScope" -> AeroScope.draw(c,art,values)
                "bikeConsole" -> BikeConsole.draw(c,art,values)
                "runeArch" -> RuneArch.draw(c,art,values)
                "brickGrid" -> BrickGrid.draw(c,art,values)
                "harvestAtlas" -> HarvestAtlas.draw(c,art,values)
                "utilityBelt" -> UtilityBelt.draw(c,art,values)
                "bubblePress" -> BubblePress.draw(c,art,values)
                "waterWorks" -> WaterWorks.draw(c,art,values)
                "cityWreck" -> CityWreck.draw(c,art,values)
                "cubeArena" -> CubeArena.draw(c,art,values)
                "cubeDuel" -> CubeDuel.draw(c,art,values)
                "villageTalk" -> VillageTalk.draw(c,art,values)
                "pilotGauge" -> PilotGauge.draw(c,art,values)
                "piecePreview" -> PiecePreview.draw(c,art,values)
                "cabDial" -> CabDial.draw(c,art,values)
                "valleyTrail" -> ValleyTrail.draw(c,art,values)
                "sunPairs" -> SunPairs.draw(c,art,values)
            "crayonDuel" -> CrayonDuel.draw(c,art,values)
            "photoRoom" -> PhotoRoom.draw(c,art,values)
            "parcelRoute" -> ParcelRoute.draw(c,art,values)
            "bellPocket" -> BellPocket.draw(c,art,values)
            "crystalCompass" -> CrystalCompass.draw(c,art,values)
            "streetHearts" -> StreetHearts.draw(c,art,values)
            "boardGoods" -> BoardGoods.draw(c,art,values)
            "eggTurn" -> EggTurn.draw(c,art,values)
            "stageMeter" -> StageMeter.draw(c,art,values)
            "solidFlight" -> SolidFlight.draw(c,art,values)
            "pandaDay" -> PandaDay.draw(c,art,values)
            "legionLock" -> LegionLock.draw(c,art,values)
            "capsuleBank" -> CapsuleBank.draw(c,art,values)
            "spiritRound" -> SpiritRound.draw(c,art,values)
            "scenarioPair" -> ScenarioPair.draw(c,art,values)
            "cabinPulse" -> CabinPulse.draw(c,art,values)
            "famistaCount" -> FamistaCount.draw(c,art,values)
            "robotLab" -> RobotLab.draw(c,art,values)
            "kingInning" -> KingInning.draw(c,art,values)
            "soccerBadge" -> SoccerBadge.draw(c,art,values)
            "tackleCard" -> TackleCard.draw(c,art,values)
            "mahjongMode" -> MahjongMode.draw(c,art,values)
            "hallClock" -> HallClock.draw(c,art,values)
            "hamsterVoice" -> HamsterVoice.draw(c,art,values)
            "derbyDistance" -> DerbyDistance.draw(c,art,values)
            "bassFile" -> BassFile.draw(c,art,values)
            "resortFace" -> ResortFace.draw(c,art,values)
            "shogiPosition" -> ShogiPosition.draw(c,art,values)
            "trumpChapter" -> TrumpChapter.draw(c,art,values)
            "sumoRing" -> SumoRing.draw(c,art,values)
            "sumoEdit" -> SumoEdit.draw(c,art,values)
            "flowerHand" -> FlowerHand.draw(c,art,values)
            "oldCourse" -> OldCourse.draw(c,art,values)
            "beatClock" -> BeatClock.draw(c,art,values)
            "pitchClock" -> PitchClock.draw(c,art,values)
            "kingCount" -> KingCount.draw(c,art,values)
            "baselineScore" -> BaselineScore.draw(c,art,values)
                "partyStacks" -> PartyStacks.draw(c,art,values)
                "cityTerrain" -> CityTerrain.draw(c,art,values)
                "powerMonitor" -> PowerMonitor.draw(c,art,values)
                "deedLedger" -> DeedLedger.draw(c,art,values)
                "barrelStack" -> BarrelStack.draw(c,art,values)
                "fuseClock" -> FuseClock.draw(c,art,values)
                "cornerPad" -> CornerPad.draw(c,art,values)
                "brainCell" -> BrainCell.draw(c,art,values)
                "airRider" -> AirRider.draw(c,art,values)
                "duckConsole" -> DuckConsole.draw(c,art,values)
                "wreckTour" -> WreckTour.draw(c,art,values)
                "rallyCard" -> RallyCard.draw(c,art,values)
                "sidearm" -> Sidearm.draw(c,art,values)
                "adiaDock" -> AdiaDock.draw(c,art,values)
                "skyTrial" -> SkyTrial.draw(c,art,values)
                "boutClock" -> BoutClock.draw(c,art,values)
                "spiderDials" -> SpiderDials.draw(c,art,values)
                "rift" -> Rift.draw(c,art,values)
                "blades" -> Blades.draw(c,art,values)
                "metalRally" -> MetalRally.draw(c,art,values)
                "duelStone" -> DuelStone.draw(c,art,values)
                "ravine" -> Ravine.draw(c,art,values)
                "snowRun" -> SnowRun.draw(c,art,values)
                "alpineRace" -> AlpineRace.draw(c,art,values)
                "grandTour" -> GrandTour.draw(c,art,values)
                "offRoad" -> OffRoad.draw(c,art,values)
                "chicago" -> Chicago.draw(c,art,values)
                "catClub" -> CatClub.draw(c,art,values)
                "pocketBoard" -> PocketBoard.draw(c,art,values)
                "letterStage" -> LetterStage.draw(c,art,values)
                "ivoryBoard" -> IvoryBoard.draw(c,art,values)
                "grassCourt" -> GrassCourt.draw(c,art,values)
                "quiz" -> Quiz.draw(c,art,values)
                "diamondCount" -> DiamondCount.draw(c,art,values)
                "homePlate" -> HomePlate.draw(c,art,values)
                "nightGame" -> NightGame.draw(c,art,values)
                "lakeTime" -> LakeTime.draw(c,art,values)
                "pinDeck" -> PinDeck.draw(c,art,values)
                "desertTee" -> DesertTee.draw(c,art,values)
                "ninth" -> Ninth.draw(c,art,values)
                "velvetTable" -> VelvetTable.draw(c,art,values)
                "zoneCourt" -> ZoneCourt.draw(c,art,values)
                "stadiumClock" -> StadiumClock.draw(c,art,values)
                "lakeCast" -> LakeCast.draw(c,art,values,lastPlane)
                "dirtSprint" -> DirtSprint.draw(c,art,values)
                "strikeCount" -> StrikeCount.draw(c,art,values)
                "detectiveClub" -> DetectiveClub.draw(c,art,values)
                "jinseiGame" -> JinseiGame.draw(c,art,values)
                "stableGate" -> StableGate.draw(c,art,values)
                "mahjongSchool" -> MahjongSchool.draw(c,art,values)
                "mahjongMaster" -> MahjongMaster.draw(c,art,values)
                "hourouki" -> Hourouki.draw(c,art,values)
                "mahjongDo" -> MahjongDo.draw(c,art,values)
                "inningLights" -> InningLights.draw(c,art,values)
                "sprint" -> Sprint.draw(c,art,values)
                "collegeCourt" -> CollegeCourt.draw(c,art,values)
                "starBowl" -> StarBowl.draw(c,art,values)
                "stockOval" -> StockOval.draw(c,art,values)
                "stockTrack" -> StockTrack.draw(c,art,values)
                "hoops" -> Hoops.draw(c,art,values)
                "showtime" -> Showtime.draw(c,art,values)
                "hardwood99" -> Hardwood99.draw(c,art,values)
                "breachMap" -> BreachMap.draw(c,art,values)
                "genePods" -> GenePods.draw(c,art,values)
                "fieldOrders" -> FieldOrders.draw(c,art,values,spec)
                "ringGold" -> RingGold.draw(c,art,values,spec)
                "flightMap" -> FlightMap.draw(c,art,values)
                "extremeClock" -> ExtremeClock.draw(c,art,values)
                "torqueClock" -> TorqueClock.draw(c,art,values)
                "museumCabinet" -> MuseumCabinet.draw(c,art,values)
                "quizStage" -> QuizStage.draw(c,art,values)
                "strikeOps" -> StrikeOps.draw(c,art,values)
                "razorClock" -> RazorClock.draw(c,art,values)
                "rescueSphere" -> RescueSphere.draw(c,art,values)
                "diamondSpeed" -> DiamondSpeed.draw(c,art,values)
                "ringside" -> Ringside.draw(c,art,values)
                "steelClock" -> SteelClock.draw(c,art,values)
                "stoneGate" -> StoneGate.draw(c,art,values)
                "rallyGarage" -> RallyGarage.draw(c,art,values)
                "paperRoute" -> PaperRoute.draw(c,art,values)
                "goalNet" -> GoalNet.draw(c,art,values)
                "anthill" -> Anthill.draw(c,art,values)
                "orbitScore" -> OrbitScore.draw(c,art,values)
                "ironClock" -> IronClock.draw(c,art,values)
                "duelSteel" -> DuelSteel.draw(c,art,values)
                "towerRace" -> TowerRace.draw(c,art,values)
                "monsterField" -> MonsterField.draw(c,art,values)
                "parlorGauge" -> ParlorGauge.draw(c,art,values)
                "clubLedger" -> ClubLedger.draw(c,art,values)
                "kiwameTable" -> KiwameTable.draw(c,art,values)
                "parlorHand" -> ParlorHand.draw(c,art,values)
                "leagueDome" -> LeagueDome.draw(c,art,values)
                "toukonRing" -> ToukonRing.draw(c,art,values)
                "toukonSecond" -> ToukonRing.second(c,art,values)
                "marbleRace" -> MarbleRace.draw(c,art,values)
                "nightSea" -> NightSea.draw(c,art,values)
                "zoolField" -> ZoolField.draw(c,art,values)
                "pachinkoClock" -> PachinkoClock.draw(c,art,values)
                "northIsland" -> NorthIsland.draw(c,art,values)
                "riverVillage" -> RiverVillage.draw(c,art,values)
                "puzzlePair" -> PuzzlePair.draw(c,art,values)
                "wireRun" -> WireRun.draw(c,art,values)
                "shogiDesk" -> ShogiDesk.draw(c,art,values)
                "ninjaTiles" -> NinjaTiles.draw(c,art,values)
                "wormCrates" -> WormCrates.draw(c,art,values)
                "iceVisor" -> IceVisor.draw(c,art,values,spec)
                "dossier" -> Dossier.draw(c,art,values)
                "skateDeck" -> SkateDeck.draw(c,art,values)
                "gridiron" -> Gridiron.draw(c,art,values)
                "marshAltar" -> MarshAltar.draw(c,art,values)
                "nightWatch" -> NightWatch.draw(c,art,values)
                "palmSign" -> PalmSign.draw(c,art,values)
                "cupBoard" -> CupBoard.draw(c,art,values)
                "raceGrid" -> RaceGrid.draw(c,art,values)
                "poolRoom" -> PoolRoom.draw(c,art,values)
                "tourRing" -> TourRing.draw(c,art,values,spec.getJSONObject("allowed"))
                "rinkBoard" -> RinkBoard.draw(c,art,values)
                "beastGrid" -> BeastGrid.draw(c,art,values)
                "blastIsland" -> BlastIsland.draw(c,art,values)
                "wreckDash" -> WreckDash.draw(c,art,values)
                "furry" -> Furry.draw(c,art,values)
                "baseArmory" -> BaseArmory.draw(c,art,values)
                "circusOrbit" -> CircusOrbit.draw(c,art,values)
                "fairway" -> WaialaeBoard.draw(c,art,values)
                "hyper" -> Hyper.draw(c,art,values)
                "relicBook" -> RelicBook.draw(c,art,values)
                "pennant" -> Pennant.draw(c,art,values)
                "touchline" -> Touchline.draw(c,art,values)
                "hardwood" -> Hardwood.draw(c,art,values)
                "salvageGauge" -> SalvageGauge.draw(c,art,values)
                "blackDogs" -> BlackDogs.draw(c,art,values)
                "cupPitch" -> CupPitch.draw(c,art,values,spec.optJSONArray("flagWords"))
                "dirtOrder" -> {
                    DirtOrder.draw(c,art,values,spec.getJSONObject("riderNames"))
                    break
                }
                "coastRally" -> CoastRally.draw(c,art,values)
                "bowlRack" -> BowlRack.draw(c,art,values)
                "frostBar" -> FrostBar.draw(c,art,values)
                "streetBlocks" -> StreetBlocks.draw(c,art,values)
                "commandPost" -> CommandPost.draw(c,art,values)
                "attitudeClock" -> AttitudeClock.draw(c,art,values)
                "mudTrack" -> MudTrack.draw(c,art,values)
                "talisman" -> Talisman.draw(c,art,values)
                "hallMap" -> HallMap.draw(c,art,values)
                "rallyTime" -> RallyTime.draw(c,art,values)
                "countryRun" -> CountryRun.draw(c,art,values)
                "summit" -> Summit.draw(c,art,values)
                "pitchSpeed" -> PitchSpeed.draw(c,art,values)
                "mysteryVan" -> MysteryVan.draw(c,art,values)
                "secondRound" -> SecondRound.draw(c,art,values)
                "monacoPit" -> MonacoPit.draw(c,art,values)
                "runner" -> RunnerPage.draw(c,art,values)
                "speedway" -> Speedway.draw(c,art,values)
                "snowCircuit" -> SnowCircuit.draw(c,art,values)
                "iceTime" -> IceTime.draw(c,art,values)
                "airportArmor" -> AirportArmor.draw(c,art,values)
                "poleGrid" -> PoleGrid.draw(c,art,values)
                "coastTrail" -> CoastTrail.draw(c,art,values)
                "huntBook" -> HuntBook.draw(c,art,values)
                "courtClock" -> CourtClock.draw(c,art,values)
                "bubbleDrop" -> BubbleDrop.draw(c,art,values)
                "rainbowOps" -> RainbowOps.draw(c,art,values)
                "jetRace" -> JetRace.draw(c,art,values)
                "townsville" -> Townsville.draw(c,art,values)
                "marshHud" -> MarshHud.draw(c,art,values)
                "firstCourt" -> FirstCourt.draw(c,art,values)
                "courtRecords" -> CourtRecords.draw(c,art,values.getValue("recordId"))
                "laceCounter" -> {
                    LaceCounter.backdrop(c,art)
                    LaceCounter.digits(values)?.let { text("Lx"+it,x,y,h,0) }
                }
                "snoCircuit" -> SnoCircuit.draw(c,art,values)
                "maddenDrive" -> MaddenDrive.draw(c,art,values)
                "jamBoard" -> JamBoard.draw(c,art,values)
                "snowGames" -> SnowGames.draw(c,art,values)
                "driveTime" -> DriveTime.draw(c,art,values)
                "jamClock" -> JamClock.draw(c,art,values)
                "ravenDrive" -> RavenDrive.draw(c,art,values)
                "fifaTime" -> FifaTime.draw(c,art,values)
                "tourGuide" -> TourGuide.draw(c,art,values)
                "honeyBook" -> HoneyBook.draw(c,art,values)
                "nagano" -> Nagano.draw(c,art,values)
                "tapCounter" -> TapCounter.draw(c,art,values)
                "dogTags" -> DogTags.draw(c,art,values)
                "wrestle" -> Wrestle.draw(c,art,values)
                "breakaway" -> Breakaway.draw(c,art,values)
                "breakaway98" -> Breakaway.draw98(c,art,values)
                "templeFight" -> TempleFight.draw(c,art,values)
                "steelArena" -> SteelArena.draw(c,art,values)
                "iceCup" -> IceCup.draw(c,art,values)
                "clubBadge" -> {
                    val key = "badge" + values.getValue(row.getString(4))
                    val badge = art.getValue(key)
                    draw(key, x, y, minOf(h, 222f * badge.height / badge.width))
                }
                "icon" -> draw(row.getString(4),x,y,h)
                "fill" -> {
                    val n=row.optInt(6,-1).takeIf { it>=0 } ?: values.getValue(row.getString(6))
                    val slots=if (row.optInt(6,-1)>=0) n else
                        spec.getJSONObject("fields").getJSONArray(row.getString(6)).getInt(3)
                    val amount=values.getValue(row.getString(5))-row.optInt(8,0)
                    val icons=row.getJSONArray(4)
                    val extraTiers=(row.length()-9).coerceAtLeast(0)
                    repeat(n) { j ->
                        ink.alpha=if (j<amount) 255 else 80
                        val tier=((amount-1-j).coerceAtLeast(0)/n).coerceAtMost(extraTiers)
                        val strip=if (tier==0) icons else row.getJSONArray(8+tier)
                        draw(strip.getString(j%strip.length()),x+row.getInt(7)*(j-(slots-1)/2f),y,h)
                    }
                    ink.alpha=255
                }
                // A running count as the game prints it: its picture, then minutes and seconds in cells of one width.
                "countdown" -> {
                    val sec=values.getValue(row.getString(6))
                    val cells=(sec/60).toString().padStart(2,'0')+":"+(sec%60).toString().padStart(2,'0')
                    val cell=h/2
                    // The digits leave a sixth of their cell clear at the right.
                    val left=x-(h*17/16+cell*(cells.length-.17f))/2
                    draw(row.getString(4),left+h/2,y,h)
                    ink.colorFilter=PorterDuffColorFilter(Color.parseColor(row.getString(if (sec<10) 8 else 7)),PorterDuff.Mode.MULTIPLY)
                    cells.forEachIndexed { i, ch ->
                        draw(row.getString(5)+(if (ch==':') 10 else ch.digitToInt()),left+h*17/16+cell*(i+.5f),y,h)
                    }
                    ink.colorFilter=null
                }
                "caption" -> {
                    val name = PageCaptions.value(spec, row.getInt(4), values) ?: continue
                    val content = if (row.length() > 6 && !row.isNull(6)) row.getInt(6).toString() + " " + name else name
                    if (content.isBlank() || content.any { it != ' ' && !art.containsKey(it.toString()) }) continue
                    val gap = row.getInt(5)
                    val size = if (moment == null && spec.optString("levelBackdrop") == "world") {
                        // The rightmost honeycomb ends at x=329. Leave 20 units clear on each side.
                        val span = content.sumOf { ch ->
                            if (ch == ' ') .55 else art.getValue(ch.toString()).run { width.toDouble()/height }
                        }
                        minOf(h, ((542 - gap*(content.length-1))/span).toFloat())
                    } else h
                    // The game's own ink for this line, over its white letters.
                    row.optString(7).takeIf { it.isNotEmpty() }?.let { ink.colorFilter = PorterDuffColorFilter(Color.parseColor(it), PorterDuff.Mode.MULTIPLY) }
                    if (spec.has("inkGap")) drawText(content, x, y, size, spec.getInt("inkGap"), false, inked=true)
                    else text(content, x, y, size, gap)
                    ink.colorFilter = null
                }
                "listName" -> {
                    val table=spec.getJSONArray("captions").getJSONObject(row.getInt(4))
                    val key=values.getValue(row.getString(5)).toString()
                    val label=table.getJSONObject("decoded").optString(key,"")
                    if (label.isNotEmpty()) text(label,x,y,h,row.getInt(6))
                }
                "text", "liveWord" -> {
                    val showIf=row.optJSONObject(6)?.optString("showIf")
                    if(!showIf.isNullOrEmpty() && values.getValue(showIf)==0) continue
                    val content=if (row.getString(0) == "liveWord") {
                        PageRows.liveWord(values, row.getString(4)) ?: continue
                    } else Regex("\\{(\\w+)(:0[2-4])?\\}").replace(row.getString(4)) {
                        val key=it.groupValues[1]
                        val rule=spec.optJSONObject("compute")?.optJSONArray(key)
                        if (rule?.optString(0)=="label") rule.getJSONObject(2).getString(values.getValue(rule.getString(1)).toString()).also { require(it.isNotBlank()) }
                        else if(rule?.optString(0)=="elapsedHigh") {
                            // The high word preserves whole seconds for clocks under 2^21 seconds.
                            val seconds=Double.fromBits(values.getValue(rule.getString(1)).toLong() shl 32)
                            require(seconds>=0 && seconds<2097152)
                            val t=seconds.toInt()
                            (t/3600).toString()+":"+(t/60%60).toString().padStart(2,'0')+":"+(t%60).toString().padStart(2,'0')
                        } else if(rule?.optString(0)=="timer") {
                            val rate=rule.getInt(2)
                            val seconds=(values.getValue(rule.getString(1))+rate-1)/rate
                            val digits=rule.optString(3)
                            val minutes=(seconds/60).toString()
                            val tail=":"+(seconds%60).toString().padStart(2,'0')
                            if(digits.isEmpty()) minutes.padStart(2,'0')+tail
                            else (minutes+tail).map { ch -> if(ch==':') ch else digits[ch.digitToInt()] }.joinToString("")
                        } else values.getValue(key).toString().padStart(it.groupValues[2].lastOrNull()?.digitToInt() ?: 1,'0')
                    }
                    val order=row.optJSONArray(6)
                    val cy=if(order==null) y else {
                        val key=order.getString(0)
                        // Some games store the rider at each place instead of each rider's place.
                        val place=if(order.length()==5) {
                            val rider=order.getInt(3)
                            val count=order.getInt(4)
                            require(count in 1..64 && rider in 0 until count)
                            (0 until count).first { values.getValue(key+it)==rider }
                        } else values.getValue(key)
                        y+place*order.getInt(1)
                    }
                    if(order?.optBoolean(2)==true) {
                        ink.color=0xff165f9a.toInt()
                        c.drawRoundRect(x-478f,cy-h*.74f,x+478f,cy+h*.74f,16f,16f,ink)
                        ink.color=Color.WHITE
                    }
                    val limit=row.optJSONObject(6)?.optInt("maxWidth",Int.MAX_VALUE) ?: Int.MAX_VALUE
                    drawText(content,x,cy,h,row.getInt(5),row.optString(6)=="left",maxWidth=limit.toFloat())
                }
                "counter" -> counter(row.getString(4),row.getString(5),x,y,h,row.getInt(6))
                "fuel" -> {
                    val amount=Float.fromBits(values.getValue(row.getString(4)))
                    val cap=Float.fromBits(values.getValue(row.getString(5)))
                    val w=row.getInt(6).toFloat()
                    if(cap>0 && amount in 0f..cap) {
                        ink.color=0xffff343c.toInt()
                        c.drawRect(x-w/2,y-h/2,x-w/2+w*amount/cap,y+h/2,ink)
                        ink.color=Color.WHITE
                    }
                }
                "field" -> {
                    val scale=h/row.getInt(8)
                    val fx=row.getString(5)
                    val fz=row.getString(6)
                    val id=row.getString(7)
                    for (pass in 0..2) for (i in 0 until row.getInt(4)) {
                        val layer=when { values[id+i]==0 -> 2; i==0 -> 1; else -> 0 }
                        if (layer!=pass) continue
                        val u=x+scale*Float.fromBits(values.getValue(fx+i))
                        val t=y+scale*Float.fromBits(values.getValue(fz+i))
                        val radius=when (layer) { 2 -> 19f; 1 -> 15f; else -> 8f }
                        ink.color=0xff020617.toInt()
                        c.drawCircle(u,t,radius,ink)
                        ink.color=when(layer) { 2 -> 0xff00f4ff.toInt(); 1 -> 0xffffe42f.toInt(); else -> 0xffed4961.toInt() }
                        c.drawCircle(u,t,radius-3,ink)
                    }
                    ink.color=Color.WHITE
                }
                "rankGrid" -> {
                    val cols=row.getInt(5)
                    repeat(row.getInt(4)) { i ->
                        val u=x+i%cols*row.getInt(6)
                        val t=y+i/cols*row.getInt(7)
                        val player=values[row.getString(9)+i]==0
                        if(player || i==0) {
                            val r=h/2+5
                            ink.color=if(player) 0xff00f4ff.toInt() else 0xffffe42f.toInt()
                            c.drawRect(u-r,t-r,u+r,t+r,ink)
                            ink.color=Color.WHITE
                        }
                        draw(row.getString(10)+values.getValue(row.getString(8)+i),u,t,h)
                        text((i+1).toString(),u,t+h/2+23,32f,0)
                    }
                }
                "lineMap","survey","route" -> requireNotNull(course).draw(c,row,values)
                "project" -> {
                    val scale=row.getDouble(3).toFloat()
                    val cosine=row.getDouble(11).toFloat()
                    val sine=row.getDouble(12).toFloat()
                    val highlight=values.getValue(row.getString(14))
                    for (pass in 0..1) for(i in 0 until row.getInt(6)) {
                        val rank=values.getValue(row.getString(13)+i)
                        val selected=rank==highlight
                        if (selected!=(pass==1)) continue
                        val a=Float.fromBits(values.getValue(row.getString(4)+i))-row.getInt(7)
                        val b=Float.fromBits(values.getValue(row.getString(5)+i))-row.getInt(8)
                        val u=x+scale*(row.getInt(9)+a*cosine-b*sine)
                        val v=y+scale*(row.getInt(10)+a*sine+b*cosine)
                        if (selected) {
                            ink.color=0xff00eeff.toInt()
                            c.drawCircle(u,v,37f,ink)
                            ink.color=Color.WHITE
                        }
                        draw(row.getString(15),u,v,if(selected) 62f else 44f)
                        text(rank.toString(),u,v,if(selected) 46f else 33f,0)
                    }
                }
                "soccerField" -> {
                    val width=row.getInt(4).toFloat()
                    val left=x-width/2
                    val top=y-h/2
                    for(i in 0 until 10) {
                        ink.color=if(i%2==0) 0xff186048.toInt() else 0xff14563f.toInt()
                        c.drawRect(left+i*width/10,top,left+(i+1)*width/10,top+h,ink)
                    }
                    val lines=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color=0xffb9e3c8.toInt()
                        style=Paint.Style.STROKE
                        strokeWidth=3f
                    }
                    c.drawRect(left,top,left+width,top+h,lines)
                    c.drawLine(x,top,x,top+h,lines)
                    c.drawCircle(x,y,width*.09f,lines)
                    for(sign in listOf(-1,1)) {
                        fun area(length:Float,depth:Float) {
                            val a=x+sign*width/2
                            val b=a-sign*length*width
                            c.drawRect(minOf(a,b),y-depth*h/2,maxOf(a,b),y+depth*h/2,lines)
                        }
                        area(.16f,.59f)
                        area(.054f,.27f)
                        area(-.023f,.11f)
                    }
                    ink.color=Color.WHITE
                }
                "pitch" -> {
                    val width=row.getInt(4).toFloat()
                    val count=row.getInt(5)
                    val owner=values.getValue(row.getString(8))
                    val strip=width/12f
                    val left=x-width/2
                    for(i in 0..11) {
                        ink.color=when(i) {
                            0 -> 0xff883136.toInt()
                            11 -> 0xff1c517e.toInt()
                            else -> if(i%2==0) 0xff156444.toInt() else 0xff125238.toInt()
                        }
                        val edge=left+i*strip
                        c.drawRect(edge,y-h/2,edge+strip,y+h/2,ink)
                    }
                    ink.color=0xffaed6c4.toInt()
                    for(i in 0..12) {
                        val a=left+i*strip
                        c.drawRect(a-1,y-h/2,a+1,y+h/2,ink)
                    }
                    for(sign in listOf(-1,1)) {
                        val b=y+sign*h/2
                        c.drawRect(left,b-1,left+width,b+1,ink)
                        for(i in 5..55) {
                            val a=left+strip*i/5
                            c.drawRect(a-1,y+sign*h*.18f-4,a+1,y+sign*h*.18f+4,ink)
                        }
                    }
                    fun player(i:Int) {
                        val xx=x+Float.fromBits(values.getValue(row.getString(6)+i))*width/row.getInt(9)
                        val yy=y+Float.fromBits(values.getValue(row.getString(7)+i))*h/row.getInt(10)
                        ink.color=if(i==owner) 0xffffdf53.toInt() else 0xff031822.toInt()
                        c.drawCircle(xx,yy,if(i==owner) 20f else 15f,ink)
                        ink.color=if(i<count) 0xffff665a.toInt() else 0xff52c6ff.toInt()
                        c.drawCircle(xx,yy,12f,ink)
                    }
                    for(i in 0 until count*2) if(i!=owner) player(i)
                    if(owner in 0 until count*2) player(owner)
                    ink.color=Color.WHITE
                }
                "markers2d" -> {
                    val ox=row.getInt(8)
                    val oz=row.getInt(9)
                    val ratio=row.getDouble(10).toFloat()
                    fun marker(a:Float,b:Float,r:Float,color:Int) {
                        val xx=x+(a-ox)*ratio
                        val yy=y+(b-oz)*ratio
                        ink.color=0xff051426.toInt()
                        c.drawCircle(xx,yy,r,ink)
                        ink.color=color
                        c.drawCircle(xx,yy,r-1,ink)
                    }
                    for (i in 0 until row.getInt(4)) {
                        val lit=values.getValue(row.getString(7)+i)!=0
                        marker(values.getValue(row.getString(5)+i).toFloat(),values.getValue(row.getString(6)+i).toFloat(),
                            h/2,if (lit) 0xff5a737a.toInt() else 0xffffe674.toInt())
                    }
                    val actors=row.getJSONArray(11)
                    for (i in 0 until actors.length()) {
                        val actor=actors.getJSONArray(i)
                        val divisor=actor.getDouble(2).toFloat()
                        marker(values.getValue(actor.getString(0))/divisor,values.getValue(actor.getString(1))/divisor,
                            h*1.15f,Color.parseColor(actor.getString(3)))
                    }
                    ink.color=Color.WHITE
                }
                "heading" -> {
                    fun number(i:Int)=values.getValue(row.getString(i))
                    val unit=row.getDouble(9).toFloat()
                    val cx=x+(number(4)-row.getInt(7))*unit
                    val cy=y-(number(5)-row.getInt(8))*unit
                    val angle=number(6)*Math.PI/32768
                    val path=Path()
                    fun point(turn:Double,length:Float) {
                        val u=cx+kotlin.math.cos(angle+turn).toFloat()*h*length
                        val v=cy-kotlin.math.sin(angle+turn).toFloat()*h*length
                        if (turn==0.0) path.moveTo(u,v) else path.lineTo(u,v)
                    }
                    point(0.0,.65f)
                    point(2.45,.59f)
                    point(Math.PI,.25f)
                    point(-2.45,.59f)
                    path.close()
                    ink.color=0xff73ff8c.toInt()
                    c.drawPath(path,ink)
                    ink.color=Color.WHITE
                }
                "overworld" -> {
                    val card="card"+values.getValue("scene")
                    if (card in art) draw(card,if (region==null) 620f else x,198f,83f)
                    if (region==null) continue
                    val entry=requireNotNull(regions).getJSONArray(region)
                    val key="map$region"
                    val map=art.getValue(key)
                    val scale=minOf(550f/map.width,h/map.height)
                    draw(key,x,y,map.height*scale)
                    fun coord(k:Int,name:String)=entry.getDouble(k).toFloat()+
                        Float.fromBits(values.getValue(name))/entry.getInt(k+2)
                    val u=coord(1,"x")
                    val v=coord(2,"z")
                    if (u<0 || v<0 || u>=map.width || v>=map.height) continue
                    val cx=PageInk.start(map,x,map.width*scale)+u*scale
                    val cy=y+(v-map.height/2f)*scale
                    ink.color=0xff372008.toInt()
                    c.drawCircle(cx,cy,14.5f,ink)
                    ink.color=0xffffdb42.toInt()
                    c.drawCircle(cx,cy,11.5f,ink)
                    ink.color=Color.WHITE
                }
                "pointer" -> {
                    fun offset(i:Int):Float {
                        val key=row.getString(i)
                        val value=values.getValue(key)
                        val field=spec.getJSONObject("fields").getJSONArray(key)
                        val position=if(field.optString(4)=="float") Float.fromBits(value) else value.toFloat()
                        return position*row.getDouble(i+2).toFloat()
                    }
                    val cx=x+offset(4)
                    val cy=y+offset(5)
                    if (row.optString(8).startsWith("#")) {
                        ink.color=Color.BLACK
                        c.drawCircle(cx,cy,h/2,ink)
                        ink.color=Color.parseColor(row.getString(8))
                        c.drawCircle(cx,cy,h/2-3,ink)
                        ink.color=Color.WHITE
                    } else if (row.length()>8) {
                        val key=row.getString(8)
                        if (row.length()==11) {
                            // The vehicle basis gives the heading in the course plane.
                            val dx=Float.fromBits(values.getValue(row.getString(9)))
                            val dz=Float.fromBits(values.getValue(row.getString(10)))
                            require(dx.isFinite() && dz.isFinite())
                            val save=c.save()
                            try {
                                c.rotate(Math.toDegrees(kotlin.math.atan2(-dz,dx).toDouble()).toFloat(),cx,cy)
                                draw(key,cx,cy,h)
                            } finally { c.restoreToCount(save) }
                        } else if (row.length()>9) {
                            val degrees=Float.fromBits(values.getValue(row.getString(9)))
                            val count=row.getInt(11)
                            require(count in 1..64 && degrees.isFinite())
                            val turn=(degrees-row.getDouble(10))/360.0
                            val frame=kotlin.math.floor((turn-kotlin.math.floor(turn))*count+0.5).toInt()%count
                            draw(key+frame,cx,cy,h)
                        } else draw(key,cx,cy,h)
                    } else {
                        ink.color=0xff372008.toInt()
                        c.drawCircle(cx,cy,h/2,ink)
                        ink.color=0xffffdb42.toInt()
                        c.drawCircle(cx,cy,h/2-3,ink)
                        ink.color=Color.WHITE
                    }
                }
                "inventory" -> {
                    val cols=row.getInt(7)
                    val counts=row.getJSONObject(11)
                    repeat(row.getInt(6)) { slot ->
                        val id=values.getValue(row.getString(4)+slot)
                        val radius=row.optInt(13)
                        val angle=2*Math.PI*slot/row.getInt(6)
                        val xx=x+if(radius>0) radius*kotlin.math.sin(angle).toFloat() else ((slot%cols)*row.getInt(8)).toFloat()
                        val yy=y+if(radius>0) -radius*kotlin.math.cos(angle).toFloat() else ((slot/cols)*row.getInt(9)).toFloat()
                        if (id==row.getInt(10)) {
                            ink.alpha=59
                            draw("empty",xx,yy,h)
                            ink.alpha=255
                        } else {
                            draw(row.getString(5)+id,xx,yy,h)
                            val key=counts.optString(slot.toString())
                            if (key.isNotEmpty()) {
                                val count=values.getValue(key).toString()
                                if (spec.optBoolean("countBelow")) {
                                    val size = if (belowGame) (28f/s).coerceIn(36f,46f) else 36f
                                    text(count,xx,yy+row.getInt(9)/2f,size,3)
                                }
                                else text(count,xx+h*.28f,yy+h*.35f,h*.42f,1)
                            }
                        }
                    }
                }
                "meter" -> {
                    val step=row.getInt(7)
                    val cols=row.getInt(8)
                    val total=values.getValue(row.getString(6))/step
                    repeat(total) { i ->
                        val part=(values.getValue(row.getString(5))-step*i).coerceIn(0,step)
                        draw(row.getString(4)+((4*part+step-1)/step),
                            x+(i%cols-(cols-1)/2f)*row.getInt(9),y+i/cols*row.getInt(10),h)
                    }
                }
                "bits" -> {
                    val keys=row.getJSONArray(4)
                    val flags=values.getValue(row.getString(5))
                    val n=row.getInt(6)
                    repeat(n) { i ->
                        ink.alpha=if ((flags ushr (i+row.optInt(8))) and 1==1) 255 else 82
                        draw(keys.getString(i%keys.length()),x+row.getInt(7)*(i-(n-1)/2f),y,h)
                    }
                    ink.alpha=255
                }
                "bar" -> {
                    val cap=(row.get(5) as? Number)?.toInt() ?: values.getValue(row.getString(5))
                    val n=values.getValue(row.getString(4))
                    val radius=row.getInt(6)/2f
                    ink.color=0xffe7edff.toInt()
                    c.drawRect(x-radius,y-h/2,x+radius,y+h/2,ink)
                    ink.color=0xff080c15.toInt()
                    c.drawRect(x-radius+2,y-h/2+2,x+radius-2,y+h/2-2,ink)
                    if (n in 1..cap) {
                        val palette=row.optJSONArray(7)
                        val key=if (palette==null) row.getString(7)
                            else palette.getString(1+values.getValue(palette.getString(0)))
                        val right=x-radius+4+(radius*2-8)*n/cap
                        val strip=art[key]
                        if(strip==null) {
                            ink.color=Color.parseColor(key)
                            c.drawRect(x-radius+4,y-h/2+4,right,y+h/2-4,ink)
                        } else {
                            ink.color=Color.WHITE
                            c.save()
                            c.clipRect(x-radius+4,y-h/2+4,right,y+h/2-4)
                            c.drawBitmap(strip,null,RectF(x-radius+4,y-h/2+4,x+radius-4,y+h/2-4),ink)
                            c.restore()
                        }
                    }
                    ink.color=Color.WHITE
                }
                "choice" -> {
                    val id=values.getValue(row.getString(5))
                    if (row.length()<=6 || id!=row.getInt(6)) draw(row.getString(4)+id,x,y,h)
                }
                "hours" -> {
                    fun digits(i:Int)=values.getValue(row.getString(i)).toString().padStart(2,'0')
                    val distance=h*row.optDouble(6,1.0).toFloat()
                    val gap=row.optInt(7,-10)
                    text(digits(4),x-distance,y,h,gap)
                    text(digits(5),x+distance,y,h,gap)
                    ink.color=0xfffff2b1.toInt()
                    c.drawCircle(x,y-h*.18f,h*.055f,ink)
                    c.drawCircle(x,y+h*.18f,h*.055f,ink)
                    ink.color=Color.WHITE
                }
                "clock","standings","markers","splits","raceMap" -> races.render(row,x,y,h)
                "terrain" -> {
                    val key=row.getString(4)
                    if (courseTable != null && (!mapped || courseTable.getJSONObject("maps").optString(requireNotNull(level)) != key)) continue
                    // The level's map is still being drawn.
                    if (key !in art && levelMaps?.containsValue(key)==true) continue
                    draw(key,x,y,h)
                    if (values[row.getString(5)]==row.getInt(6)) {
                        val pos=spec.getJSONObject("projection").getJSONArray(key)
                        fun delta(k:Int)=((Float.fromBits(values.getValue(row.getString(8+k)))-pos.getDouble(k))*h*pos.getDouble(2)).toFloat()
                        val dx=delta(0)
                        val dy=delta(1)
                        val terrain=art.getValue(key)
                        val u=((dx/h+.5f)*terrain.width).toInt()
                        val v=((dy/h+.5f)*terrain.height).toInt()
                        if (u in 0 until terrain.width && v in 0 until terrain.height && Color.alpha(terrain.getPixel(u,v))!=0)
                            draw(row.getString(7),x+dx,y+dy,75f)
                    }
                }
                else -> error("unknown page widget")
            }
        }
        c.restore()
    }
}
