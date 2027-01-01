package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.json.JSONObject

/** The numbers of a page from the ones the game was read for, and whether they make sense together. */
internal object PageRules {
    /** Resolve exact memory checks once from the verified ROM, before building the host plan. */
    fun cartridgeChecks(spec:JSONObject, bytes:ByteArray) {
        if (spec.has("clancerStages")) Clancer.prepare(spec,bytes)
        if (spec.has("festivalScenes")) FestivalStall.prepare(spec,bytes)
        if (spec.has("watchTable")) GadgetWatch.prepare(spec, bytes)
        spec.optJSONObject("groveRooms")?.let { LumGrove.prepare(it,bytes) }
        val checks=spec.optJSONObject("cartridgeChecks") ?: return
        val fields=spec.getJSONObject("fields")
        val base=if (spec.has("chunks")) spec.getJSONObject("cartridge").getInt("base") else 0
        require(base>=0)
        for (key in checks.keys()) {
            val field=fields.getJSONArray(key)
            val width=field.getInt(1)
            val address=checks.getString(key).toInt(16)
            require(address>=base && width in listOf(1,2,4) && field.length()==4)
            val start=address-base
            require(start<=bytes.size-width)
            var value=0L
            for (i in 0 until width) value=value*256+(bytes[start+i].toInt() and 255)
            field.put(2,value).put(3,value)
        }
    }

    /**
     * What [spec]'s page draws from [snapshot], the values of [names] in their order; null when they contradict each other or
     * the profile, or need a picture that isn't among [pictures]: then nothing is shown, never a part.
     */
    fun values(spec: JSONObject, names: List<String>, snapshot: IntArray, pictures: Set<String>,
               hints: Boolean = false): Map<String, Int>? = try {
        val raw=reading(spec,names,snapshot)
        val mode = spec.optString("versus")
        // A moment can come up in a menu, which would show the title, but never over a pause.
        val moment = if (PageRows.paused(spec,raw)) 0 else PageRows.moment(spec,raw,hints)
        if (moment > 0) moment(spec,raw + (PageRows.MOMENT to moment),pictures)
        else signal(spec,raw) ?: if (Versus.active(mode, raw)) Versus.page(mode, raw)
        else if (PageRows.held(spec,raw)) null
        else computed(spec,raw).takeIf { agrees(spec, it, pictures) }
    } catch (_: Exception) { null } // a value outside what the rules know, seen for a moment between two scenes

    /** A moment's page, or null while a picture or value it needs isn't there. */
    private fun moment(spec: JSONObject, raw: Map<String, Int>, pictures: Set<String>): Map<String, Int>? {
        val part = requireNotNull(PageRows.moment(spec,raw))
        val art = part.optJSONArray("art")
        if (art != null && (0 until art.length()).any { art.getString(it) !in pictures }) return null
        val row = computed(part,raw)
        return row.takeIf { consistent(part,it,PageRows.select(spec,it)) }
    }

    /** What to show while the game is held: the last page, dimmed. */
    val HELD = mapOf(PageRows.PAUSED to 1)

    /** Explicit title or pause, even when artwork is unavailable. Other readings keep the last scene bright while waiting. */
    fun signal(spec: JSONObject, names: List<String>, snapshot: IntArray): Map<String, Int>? = try {
        signal(spec, reading(spec, names, snapshot))
    } catch (_: Exception) { null } // as in values(): the next reading may be right again

    /** The fields by name. While the instrument is played, the scene's own film sign doesn't count as one. */
    private fun reading(spec: JSONObject, names: List<String>, snapshot: IntArray): Map<String, Int> {
        val read = names.mapIndexed { i, key -> key to snapshot[i] }.toMap()
        if (spec.has("sparseBoard")) return BlastBoard.read(spec,read,snapshot)
        if (spec.has("fieldMaps")) return FieldCase.project(spec,read)
        if (spec.has("channelOffsets")) return SpyTV.collection(read)
        if (spec.has("orderCounts")) return FieldOrders.select(spec,read)
        spec.optJSONObject("stageTargets")?.takeIf { "folder" in read }?.let { return read + StageTarget.of(it, read) }
        if (spec.has("tattles") && "battleState" in read) return read + TattleCard.of(read, spec.optJSONObject("tattleBook"))
        val second = spec.optString("instrument")=="town"
        if (!spec.has("instrument") || !InstrumentPage.active(second,read)) return read
        return read + (if (second) "hud" to 50 else "scripted" to 0) + ("@instrument" to 1)
    }

    private fun signal(spec: JSONObject, raw: Map<String, Int>): Map<String, Int>? {
        if ("laceIcon" in raw && LaceCounter.digits(raw)==null) return mapOf(PageRows.TITLE to 1)
        if ("courtBuffer" in raw && !CourtRecords.active(raw)) return mapOf(PageRows.TITLE to 1)
        // During a knockdown the old digits survive the bout clock. Null would
        // retain them on the panel all the way through the round recap.
        val clockGone = "roundText2" in raw &&
            spec.optJSONArray("page")?.optJSONArray(0)?.optString(0) == "boutClock" &&
            !BoutClock.active(raw)
        return if (clockGone || PageRows.title(spec,raw)) mapOf(PageRows.TITLE to 1)
            else if (PageRows.paused(spec,raw)) HELD else null
    }

    private fun computed(spec: JSONObject, read: Map<String, Int>): Map<String, Int> = read.toMutableMap().apply {
        if (spec.optBoolean("indexedSize")) require(CommandDeck.camera(read))
        if (spec.has("scanner")) DigScanner.locate(spec,this)
        if ("deliveryID" in read) PaperRoute.select(this)
        spec.optJSONObject("visorMissions")?.let { IceVisor.select(it,this) }
        if (spec.has("clancerStages")) Clancer.select(spec.getJSONObject("clancerRooms"),this)
        spec.optJSONObject("watchTable")?.let { GadgetWatch.select(it, this) }
        spec.optJSONObject("groveRooms")?.let { LumGrove.select(it, this) }
        if (spec.optBoolean("dungeonPlayers")) DungeonPlayers.select(this)
        if (spec.has("harvestTerrain")) {
            val x = Float.fromBits(getValue("px"))
            val z = Float.fromBits(getValue("pz"))
            require(x != 0f || z != 0f || Float.fromBits(getValue("alt")) != 0f)
            if (getValue("world") == 1 && getValue("level") == spec.getInt("harvestTerrain") &&
                x in -22784f..6400f && z in -22784f..6400f) this["@terrain"] = 1
        }
        if (spec.has("duelDigitBase")) {
            // Mace can place both timer objects one slot later. The glyph pointer in
            // each object must identify exactly the digit that object claims to show.
            val digitBase = spec.getLong("duelDigitBase").toInt()
            val slot = listOf("", "Alt").single { suffix ->
                fun digit(key: String, max: Int): Boolean {
                    val n = read.getValue(key + suffix)
                    return n in 0..max && read[key + suffix + "Tile"] == digitBase + n * 32
                }
                digit("tens", 6) && digit("ones", 9)
            }
            this["tens"] = read.getValue("tens$slot")
            this["ones"] = read.getValue("ones$slot")
        }
        // Solo and multiplayer share the same fixed slots. Only occupied slots have ranks.
        spec.optJSONObject("raceOrder")?.let { order ->
            val count=read.getValue(order.getString("count"))
            require(count in 1..30)
            val columns=order.getJSONArray("columns")
            val prefix=order.getString("rank")
            val seen=BooleanArray(count)
            for (slot in 0 until count) {
                val rank=read.getValue(prefix+slot)
                require(rank in 1..count && !seen[rank-1])
                seen[rank-1]=true
                this["id"+(rank-1)]=slot
                for (j in 0 until columns.length()) {
                    val key=columns.getString(j)
                    this[key+(rank-1)]=read.getValue(key+slot)
                }
            }
        }
        spec.optJSONObject("campaignIndex")?.let { CampaignChart.locate(it, this) }
        val ops = spec.optJSONObject("compute") ?: JSONObject()
        // JSON object iteration order differs between Android and desktop readers.
        // Evaluate a dependency only once, rejecting cycles and excessive nesting.
        val pending=mutableSetOf<String>()
        fun number(name:String):Int {
            this[name]?.let { return it }
            require(pending.size<32 && pending.add(name))
            val op = ops.getJSONArray(name)
            val result = when(op.getString(0)) {
                // A packed group may straddle two words. Bytes are read big-endian,
                // but the first flag in each byte is its least significant bit.
                "countGroup" -> {
                    val width = op.getInt(2).also { require(it in 1..256) }
                    val group = number(op.getString(3)).also { require(it in 0..319) }
                    (0 until width).count {
                        val bit = group * width + it
                        val word = number(op.getString(1) + (bit / 16))
                        (word ushr ((bit % 16) xor 8)) and 1 != 0
                    }
                }
                "count" -> (0 until op.getInt(2).also { require(it in 0..320) }).sumOf {
                    Integer.bitCount(number(op.getString(1)+it) and op.getInt(3))
                }
                // Whether a list of slots has one id, such as a bag that adds room.
                "holds" -> if ((0 until op.getInt(2).also { require(it in 0..320) }).any {
                    number(op.getString(1)+it) == op.getInt(3)
                }) 1 else 0
                "weightedScore" -> {
                    val count = number(op.getString(1)).coerceAtMost(op.getInt(4))
                    val prefix = op.getString(2)
                    val weights = op.getJSONArray(3)
                    val limit = op.getInt(4)
                    (0 until count).sumOf { i ->
                        weights.getInt(number(prefix+i))
                    }.coerceAtMost(limit)
                }
                "floorAt" -> maxOf(number(op.getString(1)),op.getInt(2))
                "threshold" -> if (number(op.getString(1)) >= op.getInt(2)) op.getInt(4) else op.getInt(3)
                // Snap's report overlay reuses the camera callback word for image data.
                "zeroWhen" -> if (number(op.getString(2)) == op.getInt(3)) 0 else number(op.getString(1))
                "times" -> number(op.getString(1))*op.getInt(2)
                "scale" -> kotlin.math.round(Float.fromBits(number(op.getString(1))).toDouble()*op.getDouble(2)).toInt()
                "tickHundredths" -> {
                    val ticks = number(op.getString(1))
                    val rate = op.getInt(2)
                    require(ticks in 0..Int.MAX_VALUE/100 && rate > 0)
                    ticks * 100 / rate
                }
                "hundredths" -> number(op.getString(1)) / 10
                "whole" -> Float.fromBits(number(op.getString(1))).toInt()
                "ceil" -> kotlin.math.ceil(Float.fromBits(number(op.getString(1))).toDouble()/op.optInt(2,1)).toInt()
                "capAt" -> minOf(number(op.getString(1)),number(op.getString(2)))
                "plus" -> number(op.getString(1))+op.getInt(2)
                "subtract" -> number(op.getString(1))-number(op.getString(2))-op.optInt(3,0)
                "bits" -> (number(op.getString(1)) ushr op.getInt(2)) and op.getInt(3)
                "add" -> (1 until op.length()).sumOf { number(op.getString(it)) }
                "percent" -> ((2 until op.length()).sumOf { number(op.getString(it)) }*100 + op.getInt(1)/2)/op.getInt(1)
                else -> error("page rule")
            }
            pending.remove(name)
            this[name]=result
            return result
        }
        for (name in ops.keys()) {
            when (ops.getJSONArray(name).getString(0)) {
                "label","timer","elapsedHigh" -> continue
                else -> number(name)
            }
        }
    }

    private fun agrees(spec: JSONObject, row: Map<String, Int>, pictures: Set<String>): Boolean {
        spec.optJSONArray("ticketAreas")?.let { areas ->
            // A demo can visit a playable scene. The area also selects the
            // ticket bitfield, so reject a partial change of scene.
            if (row["screenMode"]!=0) return false
            val scenes=areas.getJSONArray(row.getValue("area"))
            if ((0 until scenes.length()).none { scenes.getInt(it)==row["scene"] }) return false
        }
        if (spec.has("fieldMaps") && FieldCase.picture(row) !in pictures) return false
        if (spec.has("festivalScenes")) {
            if (!FestivalStall.matches(spec.getJSONArray("festivalResources"),row)) return false
            if (FestivalStall.portrait(row.getValue("hero")) !in pictures) return false
        }
        if (spec.has("courseArt") && row["courseID"] != spec.getInt("decodedCourse")) return false
        if (spec.has("rallyFiles") && !RallyRoad.matches(spec,row)) return false
        if (spec.optBoolean("neonMap") &&
            (row["mirror"] != spec.getInt("decodedMirror") || !NeonRoute.valid(row))) return false
        if ("wrestler" in row && (row["wrestler"] != row["bout"] || row["bout"] != row["slot"])) return false
        if ("middleId" in row && "cage" in row && HamsterVoice.slots(row)==null) return false
        if ("strainLeft" in row && SumoRing.meters(row)==null) return false
        if ("pushLeft" in row && SumoEdit.meters(row)==null) return false
        if ("memoryPhase" in row && row["remainingTime"]!=row["shownTime"]) return false
        if ("practiceA" in row && SoccerBadge.training(row)==null) return false
        if ("studField" in row && !DerbyDistance.matches(row)) return false
        if ("shogiHead" in row && ShogiPosition.pieces(row)==null) return false
        when (spec.optJSONArray("page")?.optJSONArray(0)?.optString(0)) {
            "razorClock" -> {
                // The level selector changes before the game replaces its active park record.
                val level=row.getValue("level")
                if (level !in 0..8 || row["parkRecord"]!=0x800cc95c.toInt()+188*level) return false
            }
            "speedway" -> {
                val laps=row.getValue("lapLimit")
                if (laps !in 1..208 || row.getValue("lap") !in 0..laps ||
                    row.getValue("pointCount")!=spec.getJSONArray("route").getInt(1)) return false
            }
            "overdriveTracker" -> {
                val route = OverdriveTracker.route(row.getValue("course"))
                if ("route$route" !in pictures || "rival" !in pictures) return false
            }
            "bombBase" -> {
                val room = BombBase.room(row)
                if (room !in pictures) return false
                if (room.startsWith("small/") &&
                    (Float.fromBits(row.getValue("px")) !in 1550f..3150f ||
                     Float.fromBits(row.getValue("pz")) !in 750f..2350f)) return false
            }
            "mahjongDo" -> if (MahjongDo.hand(row) == null) return false
            "jinseiGame" -> if (!JinseiGame.valid(row)) return false
            "stableGate" -> if (!StableGate.valid(row)) return false
            "mahjongSchool" -> if (MahjongSchool.hand(row) == null) return false
            "mahjongMaster" -> if (MahjongMaster.hand(row) == null) return false
            "hourouki" -> if (Hourouki.hand(row) == null) return false
        }
        if ("tennisPair" in row && !GrassCourt.matches(row)) return false
        if (spec.has("matchArt")) {
            val teams = spec.getJSONArray("decodedTeams")
            val fields = spec.optJSONArray("matchFields")
            val first = fields?.getString(0) ?: "teamA"
            val second = fields?.getString(1) ?: "teamB"
            if (row[first] != teams.getInt(0) || row[second] != teams.getInt(1)) return false
        }
        spec.optJSONArray("flagWords")?.let { if (CupPitch.swapped(it,row)==null) return false }
        val allowed=spec.optJSONObject("allowed")
        if (allowed!=null) for (key in allowed.keys()) {
            val list=allowed.getJSONArray(key)
            if ((0 until list.length()).none { list.getInt(it)==row[key] }) return false
        }
        spec.optJSONArray("ranges")?.let { ranges ->
            for (i in 0 until ranges.length()) {
                val range=PageRows.active(ranges.getJSONArray(i),row) ?: continue
                val field=range.getString(0)
                val value=row.getValue(field)
                val type=spec.optJSONObject("fields")?.optJSONArray(field)
                val number=when {
                    type?.optString(type.length()-1)=="float" -> Float.fromBits(value).toDouble()
                    type!=null && type.getLong(3)>Int.MAX_VALUE -> (value.toLong() and 0xffffffffL).toDouble()
                    else -> value.toDouble()
                }
                if (number !in range.getDouble(1)..range.getDouble(2)) return false
            }
        }
        val layout=PageRows.select(spec,row)
        if (!consistent(spec,row,layout)) return false
        for (k in 0 until layout.length()) {
            val w=layout.getJSONArray(k)
            when (w.getString(0)) {
                "smashPlatforms" -> if (!SmashStage.validPlatforms(row)) return false
                "smashRace" -> if (!SmashStage.validRace(row)) return false
                "smashStage" -> if (row["scene"] == 53) return false
                "smashTargets" -> if (!SmashStage.validTargets(row)) return false
                "liveWord" -> {
                    val name = PageRows.liveWord(row, w.getString(4)) ?: return false
                    if (name.any { it != ' ' && it.toString() !in pictures }) return false
                }
                "clubBadge" -> if ("badge" + row.getValue(w.getString(4)) !in pictures) return false
                "boutClock" -> if (!BoutClock.active(row)) return false
                "cupBoard" -> if (!CupBoard.matches(row, pictures)) return false
                "fairway" -> if (row["sections"]==13 && WaialaeBoard.hole(row) !in pictures) return false
                "villageTalk" -> if (VillageTalk.message(row)==null) return false
                "templeFight" -> if (if ("lifeA" in row) !StadiumBout.matches(row,pictures) else !TempleFight.matches(row,pictures)) return false
                "hardwood" -> if (!Hardwood.active(row)) return false
                // GP II updates the field before the position on the player's HUD.
                "gridGantry" -> if ("hudRank" in row && row["hudRank"] != row["rank${row["driver"]}"]) return false
                "stadiumParty" -> {
                    val slot = StadiumParty.slot(spec,row)
                    if (slot !in 0..5 || row["current"] != row["species$slot"]) return false
                    if ("storm" !in pictures || (0..5).any { "font$it" !in pictures }) return false
                    if ((0..5).any { row.getValue("hp$it") !in 0..row.getValue("cap$it") }) return false
                }
                "arena", "teamSheet" -> {
                    val arena=w.getString(0)=="arena"
                    val count=row.getValue(if (arena) "party" else "size")
                    if (count !in 1..6) return false
                    if (arena) {
                        val slots=spec.getJSONObject("allowed").getJSONArray("active")
                        if ((0 until count).none { slots.getInt(it)==row["active"] }) return false
                    } else if ("ball" !in pictures) return false
                    for (i in 0 until count) {
                        if ("face"+row.getValue("index$i") !in pictures) return false
                        if (row.getValue("hp$i") !in 0..row.getValue("cap$i")) return false
                    }
                }
                "scorecard" -> {
                    val hole=row.getValue("hole")
                    if(row["par"]!=row["par$hole"]) return false
                    for(i in 0..17) {
                        val strokes=row.getValue("score$i")
                        if((strokes>0)!=(i<hole) || strokes>3*row.getValue("par$i")) return false
                    }
                }
                "towerClock" -> if (row["day"]==0 && !TowerClock.validOpening(row)) return false
                "speedwaySign" -> if (spec.has("speedwayTransform")) {
                    val pointer=layout.getJSONArray(k+3)
                    val x=pointer.getInt(1)+Float.fromBits(row.getValue("x"))*pointer.getDouble(6)
                    val y=pointer.getInt(2)+Float.fromBits(row.getValue("z"))*pointer.getDouble(7)
                    if (row["racePhase"] !in 0..10 || row["demo"]!=0 ||
                        x !in 152.0..1088.0 || y !in 332.0..948.0) return false
                }
                "inventory" -> repeat(w.getInt(6)) { slot ->
                    val id=row.getValue(w.getString(4)+slot)
                    if (id!=w.getInt(10)) {
                        if (!pictures.contains(w.getString(5)+id)) return false
                        w.optJSONArray(12)?.getJSONArray(slot)?.let { range ->
                            if (id !in range.getInt(0)..range.getInt(1)) return false
                        }
                    }
                }
                "meter" -> {
                    val max=row.getValue(w.getString(6))
                    val step=w.getInt(7)
                    if (step<=0 || max/step !in 0..320 || max%step!=0 || row.getValue(w.getString(5))>max) return false
                }
            }
        }
        val checks=spec.optJSONArray("permutations") ?: return true
        return (0 until checks.length()).all { k ->
            val test=PageRows.active(checks.getJSONArray(k),row) ?: return@all true
            val n=test.getInt(1)
            val first=test.optInt(2,0)
            if (n !in 1..minOf(320,row.size)) return@all false
            val seen=BooleanArray(n)
            val prefix=test.getString(0)
            for (i in 0 until n) {
                val index=row.getValue(prefix+i).toLong()-first
                if (index !in 0L until n.toLong() || seen[index.toInt()]) return@all false
                seen[index.toInt()]=true
            }
            true
        }
    }

    private fun consistent(spec:JSONObject,row:Map<String,Int>,rows:JSONArray):Boolean {
        spec.optJSONArray("healthStatus")?.let { rules ->
            for (i in 0 until rules.length()) {
                val pair=rules.getJSONArray(i)
                if ((row.getValue(pair.getString(0))==0)!=(row.getValue(pair.getString(1))==1)) return false
            }
        }
        for(i in 0 until rows.length()) {
            val widget=rows.getJSONArray(i)
            // Validate loop bounds before checking or drawing the selected widgets.
            val count=when(widget.getString(0)) {
                "entries","field","rankGrid","markers2d","standings","markers" -> widget.getInt(4)
                "inventory","project" -> widget.getInt(6)
                "raceMap" -> widget.getInt(5).also { require(widget.getInt(6) in 1..320) }
                "fill" -> widget.optInt(6,-1).takeIf { it>=0 } ?: row.getValue(widget.getString(6))
                "bits" -> widget.getInt(6).also { require(it in 0..32) }
                else -> 0
            }
            if (count !in 0..320) return false
            when(widget.getString(0)) {
                "raceMap" -> {
                    for (i in 0 until widget.getInt(5)) {
                        val lap=row.getValue("lap$i")
                        val progress=Float.fromBits(row.getValue("distance$i"))/widget.getDouble(7)
                        if (progress !in (lap-.25)..(lap+1.03)) return false
                    }
                }
                "splits" -> {
                    val keys=widget.getJSONArray(4)
                    val lap=row.getValue(widget.getString(6))
                    if(lap !in 0 until keys.length()) return false
                    var remaining=row.getValue(widget.getString(5))
                    for (k in 0 until keys.length()) {
                        val t=row.getValue(keys.getString(k))
                        if(t !in 0..remaining || (k<lap)!=(t>0)) return false
                        remaining-=t
                    }
                }
                "bar" -> {
                    val limit=widget.get(5)
                    val cap=if(limit is String) row.getValue(limit) else widget.getInt(5)
                    if(cap<=0 || row.getValue(widget.getString(4)) !in 0..cap) return false
                }
            }
        }
        return true
    }
}
