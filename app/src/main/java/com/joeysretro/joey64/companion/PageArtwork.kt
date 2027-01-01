package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import org.json.JSONObject
import org.json.JSONArray
import java.nio.ByteBuffer
import java.security.MessageDigest

/** A page's pictures, its map and its profile with the game's own words in it. */
internal class PageArtwork(val spec: JSONObject, val pictures: Map<String, Bitmap>, val map: MapLayer?,
                           /** Level maps still to draw, by name. */
                           val maps: Map<String, () -> Bitmap> = emptyMap()) {
    companion object {
        /** From the cartridge [rom], for a profile whose pictures are all there. */
        fun ofCartridge(profile: JSONObject, rom: ByteArray, cache: PageCache? = null): PageArtwork {
            val spec = JSONObject(profile.toString())
            val source = ByteBuffer.wrap(rom)
            if (spec.has("stringBanks")) PackedArt(source).strings(spec)
            if (spec.has("riders")) DirtOrder.riders(spec, source)
            words(spec, "words", rom)
            spec.optJSONObject("packedWords")?.let { packed ->
                // Each file gives its place, packed length, full size and, for a list of names, its kind.
                val files = packed.getJSONArray("files")
                require(files.length() in 1..8)
                val text = java.io.ByteArrayOutputStream()
                for (i in 0 until files.length()) {
                    val row = files.getJSONArray(i)
                    val start = row.getString(0).toInt(16)
                    val length = row.getInt(1)
                    val size = row.getInt(2)
                    text.write(if (row.optString(3) == "names")
                        AidynJournal.names(PageBanks.lzo(source, start, length, size).array())
                    else {
                        require(length == size)
                        rom.copyOfRange(start, start + size)
                    })
                }
                spec.put("packedLabels", packed.getJSONObject("labels"))
                words(spec, "packedLabels", text.toByteArray())
            }
            val work = cache?.takeIf { LevelPictures.maps(spec) != null }?.let { PageWork(it) }
            val pictures = PageBanks.decode(source, spec, work)
            if (spec.has("rallyFiles")) return PageArtwork(spec,pictures,RallyRoutes(spec,source))
            if (spec.optBoolean("nightSea")) return PageArtwork(spec, pictures + NightSea.text(rom), null)
            return PageArtwork(spec, pictures, spec.optJSONArray("lineMap")?.let { LineMap(source, it) },
                work?.later.orEmpty())
        }

        // A game can relocate the same HUD between rounds. Only accept a complete
        // copy with the original checksum, never a mixture of two locations.
        internal fun verifiedBank(spec: JSONObject, snapshot: ByteArray): ByteArray {
            val count = spec.optInt("artCopies", 1)
            // Team textures move together while the lettering stays at one address.
            val shared = spec.optInt("artSharedTail", 0)
            require(shared in 0 until snapshot.size && shared % 4 == 0)
            val end = snapshot.size - shared
            require(count in 1..48 && end % count == 0)
            val length = end / count
            require(length > 0 && length % 4 == 0)
            val expected = spec.getString("artSha256")
            val courses = spec.optJSONObject("courseArt")
            val matches = spec.optJSONObject("matchArt")
            // Different racers or a second human can change the tiles. Bind each
            // complete alternate bank to the location where it was observed.
            val variants = spec.optJSONObject("artVariants")
            if (variants != null) require(courses == null && matches == null)
            val digest = MessageDigest.getInstance("SHA-256")
            fun MessageDigest.text() = digest().joinToString("") { "%02x".format(it) }
            // Pictures the game loads side by side, in any combination. Each must be
            // one the cartridge has; everything between them keeps the one checksum.
            spec.optJSONArray("artParts")?.let { parts ->
                require(count == 1 && shared == 0 && courses == null && matches == null && variants == null)
                val names = spec.getJSONArray("artKnown")
                val known = (0 until names.length()).mapTo(HashSet()) { names.getString(it) }
                val part = MessageDigest.getInstance("SHA-256")
                var at = 0
                for (i in 0 until parts.length()) {
                    val row = parts.getJSONArray(i)
                    val from = row.getInt(0)
                    val size = row.getInt(1)
                    require(from in at..snapshot.size && size > 0 && size % 4 == 0 && from % 4 == 0 && size <= snapshot.size - from)
                    digest.update(snapshot, at, from - at)
                    part.update(snapshot, from, size)
                    check(part.text() in known) { "unknown picture $i" }
                    at = from + size
                }
                digest.update(snapshot, at, snapshot.size - at)
                check(digest.text() == expected) { "unknown texture bank" }
                return snapshot
            }
            repeat(count) { i ->
                val start = i * length
                digest.update(snapshot, start, length)
                if (shared > 0) digest.update(snapshot, end, shared)
                val hash = digest.text()
                if (courses != null) {
                    // Each candidate includes the live course ID. Bind the decoded
                    // map to that ID even if gameplay advances during decoding.
                    if (!courses.has(hash)) return@repeat
                    if (spec.optBoolean("neonMap")) {
                        // Mirrored races have the same lap length but a different map.
                        val course = courses.getJSONArray(hash)
                        spec.put("decodedCourse",course.getInt(0))
                        spec.put("decodedMirror",course.getInt(1))
                    } else spec.put("decodedCourse", courses.getInt(hash))
                    // Equal-sized snapshots may contain different length closed loops.
                    spec.optJSONObject("coursePoints")?.let { counts ->
                        spec.getJSONArray("route").put(1, counts.getInt(hash))
                    }
                } else if (matches != null) {
                    val teams = matches.optJSONArray(hash) ?: return@repeat
                    require(teams.length() == 2)
                    spec.put("decodedTeams", teams)
                } else {
                    val original = hash == expected && (i == 0 || variants == null)
                    if (!original && variants?.optInt(hash, -1) != i) return@repeat
                }
                if (count == 1) return snapshot
                val bank = ByteArray(length + shared)
                snapshot.copyInto(bank, 0, start, start + length)
                if (shared > 0) snapshot.copyInto(bank, length, end)
                return bank
            }
            error("unknown texture bank")
        }

        /**
         * Reuse glyphs and expand strided reads after verifying the compact bank.
         * Each part gives source, destination and length in bytes, optionally
         * followed by row count and signed input and positive output strides.
         * Unused regions of a sparse atlas stay zero-filled.
         */
        internal fun assemble(source: ByteArray, layout: JSONObject): ByteArray {
            val size = layout.getInt("size")
            require(size in 4..256 * 1024 && size % 4 == 0)
            val result = ByteArray(size)
            val parts = layout.getJSONArray("parts")
            require(parts.length() in 1..256)
            for (i in 0 until parts.length()) {
                val row = parts.getJSONArray(i)
                require(row.length() == 3 || row.length() == 6)
                val from = row.getInt(0)
                val to = row.getInt(1)
                val length = row.getInt(2)
                val count = row.optInt(3, 1)
                val inputStride = row.optInt(4, length)
                val outputStride = row.optInt(5, length)
                require(length in 1..minOf(size, source.size) && count in 1..(size / length))
                require(from in 0..(source.size - length) && to in 0..(size - length))
                val last = from + inputStride.toLong() * (count - 1)
                require(last in 0L..(source.size - length).toLong())
                require(outputStride >= length && to + outputStride.toLong() * (count - 1) <= size - length)
                for (n in 0 until count) {
                    val start = from + n * inputStride
                    source.copyInto(result, to + n * outputStride, start, start + length)
                }
            }
            return result
        }

        /** From the running game's [snapshot] and [extra], a part of the cartridge. */
        fun ofScene(profile: JSONObject, snapshot: ByteArray, extra: ByteArray?): PageArtwork {
            val spec = JSONObject(profile.toString())
            val compact = verifiedBank(spec, if (spec.optBoolean("briefings")) NabooRack.copies(snapshot) else snapshot)
            val bytes = spec.optJSONObject("artAssembly")?.let { assemble(compact, it) } ?: compact
            for(i in bytes.indices step 4) {
                val a=bytes[i]
                val b=bytes[i+1]
                bytes[i]=bytes[i+3]
                bytes[i+1]=bytes[i+2]
                bytes[i+2]=b
                bytes[i+3]=a
            }
            if (spec.optBoolean("northIsland")) return PageArtwork(spec,NorthIsland.map(bytes),null)
            if (spec.optBoolean("riverVillage")) return PageArtwork(spec,RiverVillage.map(bytes),null)
            val banks=spec.getJSONArray("banks")
            for (i in 0 until banks.length()) {
                val rows=banks.getJSONObject(i).optJSONArray("swizzle") ?: continue
                for (k in 0 until rows.length()) {
                    val row=rows.getJSONArray(k)
                    val stride=row.getInt(1)
                    val unit=row.getInt(3)
                    require(unit in listOf(4,8) && stride%(2*unit)==0)
                    for (y in 1 until row.getInt(2) step 2) {
                        for (x in 0 until stride step 2*unit) {
                            val p=row.getInt(0)+y*stride+x
                            for (d in p until p+unit) {
                                val t=bytes[d]
                                bytes[d]=bytes[d+unit]
                                bytes[d+unit]=t
                            }
                        }
                    }
                }
            }
            words(spec,"residentWords",bytes)
            if (spec.optBoolean("briefings")) NabooRack.prepare(spec,bytes)
            val source=ByteBuffer.wrap(bytes)
            if (spec.has("speedwayTransform")) SpeedwaySign.prepare(spec,source)
            val decodedRoute=spec.optJSONArray("lineMap")?.let { LineMap(source,it) }
                ?: spec.optJSONArray("route")?.let { layout ->
                val widget=spec.getJSONArray("page").let { rows ->
                    (0 until rows.length()).map { rows.getJSONArray(it) }.first { it.getString(0)=="route" }
                }
                Course(source,layout,widget)
            }
            val decoded=when {
                extra==null -> PageBanks.decode(source,spec)
                // A live indexed tile may use a fixed palette from the cartridge.
                spec.getJSONObject("cartridge").optBoolean("append") ->
                    PageBanks.decode(ByteBuffer.wrap(bytes+extra),spec)
                else -> PageBanks.decode(source,spec) + PageBanks.decode(
                    ByteBuffer.wrap(extra),spec.getJSONObject("cartridge"))
            }
            if (spec.has("watchTable")) GadgetWatch.lettering(spec, decoded)
            if (spec.optBoolean("clubLedger"))
                return PageArtwork(spec, ClubLedger.prepare(source,decoded), decodedRoute)
            if (spec.optBoolean("wireRun"))
                return PageArtwork(spec, WireRun.prepare(source,decoded), decodedRoute)
            return PageArtwork(spec, decoded, decodedRoute)
        }

        fun words(spec: JSONObject, key: String, archive: ByteArray) {
            if (key == "words" && spec.has("channelOffsets")) {
                SpyTV.prepare(spec,archive)
                return
            }
            spec.optJSONObject(key)?.let { words ->
                // Build this table once, after checking the whole resident bank. PagePanel
                // resolves each label from the same snapshot as its rank, even on rewind.
                val resident = key == "residentWords"
                val offsets = spec.optJSONArray(if (resident) "rosterOffsets" else "clubOffsets")
                val labels = offsets?.let {
                    require((!resident || spec.getBoolean("fixedRosterArt")) && it.length() in 1..256)
                    val table = JSONObject()
                    for (i in 0 until it.length()) {
                        val start = it.getInt(i)
                        require(start in archive.indices)
                        val limit = minOf(archive.size,start+64)
                        val end = (start until limit).first { j -> archive[j].toInt()==0 }
                        val name = String(archive,start,end-start,Charsets.US_ASCII).trimEnd().uppercase(java.util.Locale.ROOT)
                        require(name.isNotBlank() && name.all { c ->
                            c in 'A'..'Z' || c in '0'..'9' || c==' ' || c=='-' || c.code==39 || (!resident && c=='.')
                        })
                        table.put(i.toString(),name)
                    }
                    table
                }
                val layout=spec.getJSONArray("page")
                for(k in 0 until layout.length()) {
                    val w=layout.getJSONArray(k)
                    if (w.getString(0)!="word") continue
                    if (labels != null) {
                        val model = w.getString(4)
                        val compute = spec.optJSONObject("compute") ?: JSONObject().also { spec.put("compute",it) }
                        compute.put(model,JSONArray().put("label").put(words.getString(model)).put(labels))
                        w.put(0,"text")
                        w.put(4,"{$model}")
                        continue
                    }
                    val pos=words.getString(w.getString(4)).toInt(16)
                    val length=(1..63).first { archive[pos+it].toInt()==0 }
                    // Of a line the game prints a number into, the words before it.
                    val text=String(archive,pos,length,Charsets.US_ASCII).substringBefore('%').trimEnd().uppercase(java.util.Locale.ROOT)
                    require(text.isNotEmpty() && text.all { it in 'A'..'Z' || it in '0'..'9' || it==' ' || it=='.' || it==':' || it.code==39 })
                    w.put(0,"text")
                    w.put(4,text)
                }
            }
        }
    }
}
