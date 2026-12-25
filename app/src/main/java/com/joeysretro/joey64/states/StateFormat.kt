package com.joeysretro.joey64.states

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * RetroArch's save state file (plan, Phase 3: states in RetroArch's format, so RetroArch's states
 * load in Joey64 and ours can go back), as RetroArch 1.15+ writes it (tasks/task_save.c,
 * libretro-common/streams/rzip_stream.c):
 *  - RASTATE: "RASTATE" + version 1, then blocks of a 4-byte tag, a u32 size and the data padded
 *    to 8 bytes. "MEM " holds the core's own data (mupen64plus-next: "M64+SAVE..."), "END " ends it.
 *    "ACHV" holds the achievements' progress (rcheevos' rc_client_serialize_progress, after MEM, as
 *    RetroArch writes it); RetroArch's "RPLY" (replays) is skipped on reading.
 *  - RZIP, around the whole file when compression is on (RetroArch's default): "#RZIPv" 1 "#", a
 *    u32 chunk size, the u64 total size, then chunks of a u32 compressed size and zlib data.
 * Older RetroArch wrote the core's data alone, which reads too.
 */
object StateFormat {
    private const val RZIP_MAGIC = "#RZIPv\u0001#"
    private const val RZIP_HEADER = 20
    private const val RZIP_CHUNK = 131072
    private const val RZIP_LEVEL = 6
    private const val RASTATE = "RASTATE"
    private const val RASTATE_VERSION = 1
    private const val MAX_STATE = 64L * 1024 * 1024
    private const val VRU = "VRU "
    private const val WIDE = "WIDE"
    private const val CHEATS = "CHTO"

    /**
     * A state file's parts: the core's data, the achievements' progress, a Voice Recognition Unit game's word list,
     * the picture's shape with automatic widescreen and what the game had where cheats changed its memory (each null
     * when it has none).
     */
    class Parts(val mem: ByteArray, val achv: ByteArray?, val vru: ByteArray? = null, val wide: ByteArray? = null, val cheats: ByteArray? = null)

    /**
     * The core's [data] as a RetroArch state file: RASTATE with a MEM block, then an ACHV block when
     * [achv] has any, then a "VRU " block when [vru] has any (Joey64's own, 2026-12-06: the words a Voice Recognition
     * Unit game sent, which the core's state doesn't hold; RetroArch skips blocks it doesn't know), then a "WIDE" block
     * when [wide] has any (Joey64's own: the picture's shape with automatic widescreen, one byte), then a "CHTO"
     * block when [cheats] has any (Joey64's own: the game's own values where cheats changed its memory, the core's
     * joey64_cheat_originals), RZIP-compressed when [compress].
     */
    fun wrap(data: ByteArray, achv: ByteArray? = null, compress: Boolean = true, vru: ByteArray? = null, wide: ByteArray? = null, cheats: ByteArray? = null): ByteArray {
        val aligned = (data.size + 7) and 7.inv()
        val achvAligned = achv?.takeIf { it.isNotEmpty() }?.let { 8 + ((it.size + 7) and 7.inv()) } ?: 0
        val vruAligned = vru?.takeIf { it.isNotEmpty() }?.let { 8 + ((it.size + 7) and 7.inv()) } ?: 0
        val wideAligned = wide?.takeIf { it.isNotEmpty() }?.let { 8 + ((it.size + 7) and 7.inv()) } ?: 0
        val cheatsAligned = cheats?.takeIf { it.isNotEmpty() }?.let { 8 + ((it.size + 7) and 7.inv()) } ?: 0
        val out = ByteArray(8 + 8 + aligned + achvAligned + vruAligned + wideAligned + cheatsAligned + 8)
        RASTATE.toByteArray(Charsets.ISO_8859_1).copyInto(out, 0)
        out[7] = RASTATE_VERSION.toByte()
        block(out, 8, "MEM ", data.size)   // the exact size: some cores need it, RetroArch notes
        data.copyInto(out, 16)
        var at = 16 + aligned
        if (achvAligned > 0) {
            block(out, at, "ACHV", achv!!.size)
            achv.copyInto(out, at + 8)
            at += achvAligned
        }
        if (vruAligned > 0) {
            block(out, at, VRU, vru!!.size)
            vru.copyInto(out, at + 8)
            at += vruAligned
        }
        if (wideAligned > 0) {
            block(out, at, WIDE, wide!!.size)
            wide.copyInto(out, at + 8)
            at += wideAligned
        }
        if (cheatsAligned > 0) {
            block(out, at, CHEATS, cheats!!.size)
            cheats.copyInto(out, at + 8)
            at += cheatsAligned
        }
        block(out, at, "END ", 0)
        return if (compress) rzip(out) else out
    }

    /**
     * [wrap] for a core state in the file [src], written to [dst] (RASTATE with its MEM block, RZIP-compressed) a
     * 128 KB chunk at a time, so neither the ~16.8 MB state nor the file is ever whole in the heap. The state request's
     * Yes read the ring's state and wrapped it in memory: 3 copies of ~16 MB, an OutOfMemoryError on the Retroid
     * Pocket 2S's 192 MB heap (player crash, 0.2.13, 2026-12-08, Pokemon Puzzle League).
     */
    fun wrapFile(src: java.io.File, dst: java.io.File) {
        val size = src.length()
        if (size <= 0 || size > MAX_STATE) throw IOException("state ${src.name}: size $size")
        val aligned = (size + 7) and 7L.inv()
        val total = 16 + aligned + 8
        val head = ByteArray(16).also {
            RASTATE.toByteArray(Charsets.ISO_8859_1).copyInto(it, 0)
            it[7] = RASTATE_VERSION.toByte()
            block(it, 8, "MEM ", size.toInt())
        }
        val end = ByteArray(8).also { block(it, 0, "END ", 0) }
        val chunk = ByteArray(RZIP_CHUNK)
        val buf = ByteArray(RZIP_CHUNK + RZIP_CHUNK / 8 + 64)
        val deflater = Deflater(RZIP_LEVEL)
        try {
            src.inputStream().buffered().use { input ->
                java.io.BufferedOutputStream(dst.outputStream()).use { out ->
                    out.write(RZIP_MAGIC.toByteArray(Charsets.ISO_8859_1))
                    out.write(le(RZIP_CHUNK.toLong(), 4))
                    out.write(le(total, 8))
                    var at = 0L   // place in the plain RASTATE file
                    var read = 0L // bytes of src read
                    while (at < total) {
                        val n = minOf(RZIP_CHUNK.toLong(), total - at).toInt()
                        // The chunk's bytes: the 16-byte head, then src, then src's padding (zeros), then END.
                        var i = 0
                        while (i < n) {
                            val p = at + i
                            when {
                                p < 16 -> { chunk[i] = head[p.toInt()]; i++ }
                                p < 16 + size -> {
                                    val want = minOf(n - i, (16 + size - p).toInt())
                                    val got = input.read(chunk, i, want)
                                    if (got <= 0) throw IOException("state ${src.name} ended at $read of $size bytes")
                                    read += got; i += got
                                }
                                p < 16 + aligned -> { chunk[i] = 0; i++ }
                                else -> { chunk[i] = end[(p - 16 - aligned).toInt()]; i++ }
                            }
                        }
                        deflater.reset()
                        deflater.setInput(chunk, 0, n)
                        deflater.finish()
                        var len = 0
                        while (!deflater.finished()) {
                            if (len == buf.size) throw IOException("rzip chunk grew past its buffer")
                            len += deflater.deflate(buf, len, buf.size - len)
                        }
                        out.write(le(len.toLong(), 4))
                        out.write(buf, 0, len)
                        at += n
                    }
                }
            }
        } finally {
            deflater.end()
        }
    }

    /**
     * The core's data in a state file's [bytes] (RZIP or not, RASTATE or bare), or null when it
     * isn't a state this can read.
     */
    fun unwrap(bytes: ByteArray): ByteArray? = read(bytes)?.mem

    fun unwrap(input: InputStream): ByteArray? = unwrap(input.readBytes())

    /** [unwrap] with the ACHV block too. A bare state (older RetroArch) has none. */
    fun read(bytes: ByteArray): Parts? {
        val plain = if (startsWith(bytes, RZIP_MAGIC)) unrzip(bytes) ?: return null else bytes
        if (!startsWith(plain, RASTATE)) return plain.takeIf { it.isNotEmpty() }?.let { Parts(it, null) }
        var mem: ByteArray? = null
        var achv: ByteArray? = null
        var vru: ByteArray? = null
        var wide: ByteArray? = null
        var cheats: ByteArray? = null
        var at = 8
        while (at + 8 <= plain.size) {
            val tag = String(plain, at, 4, Charsets.ISO_8859_1)
            val size = le32(plain, at + 4)
            if (size < 0 || at + 8 + size > plain.size) break
            when (tag) {
                "MEM " -> mem = plain.copyOfRange(at + 8, at + 8 + size.toInt())
                "ACHV" -> achv = plain.copyOfRange(at + 8, at + 8 + size.toInt()).takeIf { it.isNotEmpty() }
                VRU -> vru = plain.copyOfRange(at + 8, at + 8 + size.toInt()).takeIf { it.isNotEmpty() }
                WIDE -> wide = plain.copyOfRange(at + 8, at + 8 + size.toInt()).takeIf { it.isNotEmpty() }
                CHEATS -> cheats = plain.copyOfRange(at + 8, at + 8 + size.toInt()).takeIf { it.isNotEmpty() }
                "END " -> break
            }
            at += 8 + ((size.toInt() + 7) and 7.inv())
        }
        return mem?.let { Parts(it, achv, vru, wide, cheats) }
    }

    private fun block(out: ByteArray, at: Int, tag: String, size: Int) {
        tag.toByteArray(Charsets.ISO_8859_1).copyInto(out, at)
        for (i in 0 until 4) out[at + 4 + i] = (size ushr (8 * i)).toByte()
    }

    private fun rzip(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size / 3 + 64)
        out.write(RZIP_MAGIC.toByteArray(Charsets.ISO_8859_1))
        out.write(le(RZIP_CHUNK.toLong(), 4))
        out.write(le(data.size.toLong(), 8))
        val deflater = Deflater(RZIP_LEVEL)
        val buf = ByteArray(RZIP_CHUNK + RZIP_CHUNK / 8 + 64)
        try {
            var at = 0
            while (at < data.size) {
                val n = minOf(RZIP_CHUNK, data.size - at)
                deflater.reset()
                deflater.setInput(data, at, n)
                deflater.finish()
                var len = 0
                while (!deflater.finished()) {
                    if (len == buf.size) throw IOException("rzip chunk grew past its buffer")
                    len += deflater.deflate(buf, len, buf.size - len)
                }
                out.write(le(len.toLong(), 4))
                out.write(buf, 0, len)
                at += n
            }
        } finally {
            deflater.end()
        }
        return out.toByteArray()
    }

    private fun unrzip(bytes: ByteArray): ByteArray? {
        if (bytes.size < RZIP_HEADER) return null
        val total = le64(bytes, 12)
        // The core's state is ~16 MB; a damaged header could ask for up to 2 GB and crash the app.
        if (total <= 0 || total > MAX_STATE) return null
        val out = ByteArray(total.toInt())
        var at = RZIP_HEADER
        var filled = 0
        val inflater = Inflater()
        try {
            while (filled < out.size && at + 4 <= bytes.size) {
                val n = le32(bytes, at).toInt()
                at += 4
                // As Long: a length near 2 GB made at + n wrap below the file's size, and setInput then threw
                // ArrayIndexOutOfBounds on the state thread (code audit 3, p1 L1).
                if (n <= 0 || at.toLong() + n > bytes.size) return null
                inflater.reset()
                inflater.setInput(bytes, at, n)
                while (!inflater.finished() && filled < out.size) {
                    val r = inflater.inflate(out, filled, out.size - filled)
                    if (r == 0 && (inflater.needsInput() || inflater.needsDictionary())) return null
                    filled += r
                }
                at += n
            }
        } catch (e: Exception) {
            // A damaged or made-up state: bad deflate data (DataFormatException) or anything else the reader trips on.
            return null
        } finally {
            inflater.end()
        }
        return out.takeIf { filled == out.size }
    }

    private fun startsWith(b: ByteArray, magic: String): Boolean =
        b.size >= magic.length && magic.indices.all { b[it] == magic[it].code.toByte() }

    private fun le(v: Long, n: Int) = ByteArray(n) { (v ushr (8 * it)).toByte() }

    private fun le32(b: ByteArray, at: Int): Long =
        (0 until 4).fold(0L) { acc, i -> acc or ((b[at + i].toLong() and 0xFF) shl (8 * i)) }

    private fun le64(b: ByteArray, at: Int): Long =
        (0 until 8).fold(0L) { acc, i -> acc or ((b[at + i].toLong() and 0xFF) shl (8 * i)) }
}

/**
 * Which file holds which slot, by RetroArch's names (decided 2026-11-04: 10 slots and an auto slot,
 * matching RetroArch's slots 0-9 and `.auto`, so imported states line up). The pause menu calls
 * them Slot 1 to Slot 10: Slot 1 is RetroArch's slot 0 (`.state`), Slot 10 its slot 9 (`.state9`).
 */
object StateSlots {
    const val COUNT = 10
    /** The auto slot: written on Quit to library, used by Continue. */
    const val AUTO = 0
    /**
     * The older quit saves (Settings › Saves › Quit saves to keep, Saves mockup 2026-11-07):
     * Auto 2 is slot [AUTO_OLDER], up to Auto 10, as `.state.auto2` ... `.state.auto10` (RetroArch has
     * no such files). Each quit moves Auto to Auto 2, Auto 2 to Auto 3, and so on.
     */
    // Far above the slots (was 11): Increment save state automatically counts the slots up past 10 (2026-12-14). Not
    // negative: GameStates' NONE / STAGED are.
    const val AUTO_OLDER = 1_000_000
    /** The highest slot Increment save state automatically makes. */
    const val SLOT_MAX = AUTO_OLDER - 1
    const val AUTO_MAX = 10

    /** Numbered slots never wrap onto an existing save or spill into the auto range. */
    fun nextNumbered(used: Collection<Int>): Int? {
        val last = used.maxOrNull() ?: return 1
        return if (last < SLOT_MAX) last + 1 else null
    }

    /** Auto n (1 = [AUTO]). */
    fun auto(n: Int): Int = if (n <= 1) AUTO else AUTO_OLDER + n - 2

    fun isAuto(slot: Int) = slot == AUTO || slot in AUTO_OLDER until AUTO_OLDER + AUTO_MAX - 1

    /** Which Auto [slot] is: 1 for [AUTO], 2 for Auto 2 ... */
    fun autoNumber(slot: Int) = if (slot == AUTO) 1 else slot - AUTO_OLDER + 2

    /** [saveName] is the ROM's file name without extension, as saves are named. */
    fun fileName(saveName: String, slot: Int): String = when (slot) {
        AUTO -> "$saveName.state.auto"
        1 -> "$saveName.state"
        in AUTO_OLDER until AUTO_OLDER + AUTO_MAX - 1 -> "$saveName.state.auto${autoNumber(slot)}"
        in 2..SLOT_MAX -> "$saveName.state${slot - 1}"
        else -> throw IllegalArgumentException("no slot $slot")
    }

    /** The slot a file in the states folder is ([saveName]'s `.state` = 1, `.stateN` = N + 1), or null (another game's, an auto save state, a picture). */
    fun slotOf(saveName: String, fileName: String): Int? {
        if (!fileName.startsWith("$saveName.state")) return null
        val rest = fileName.substring(saveName.length + 6)
        if (rest.isEmpty()) return 1
        // `.state0` isn't a slot: RetroArch's slot 0 is `.state` (Slot 1), and taking `.state0` as Slot 1 too counted a
        // slot that loads, lists and deletes as `.state` (Increment, Save states to keep).
        if (rest.length > 6 || !rest.all { it in '0'..'9' } || rest[0] == '0') return null
        return (rest.toInt() + 1).takeIf { it <= SLOT_MAX }
    }

    /** The pause menu's name for [slot]. */
    fun label(words: com.joeysretro.joey64.launcher.text.Words, slot: Int) = when {
        slot == AUTO -> words.get(com.joeysretro.joey64.R.string.library_start_auto)
        isAuto(slot) -> words.get(com.joeysretro.joey64.R.string.state_slot_auto_n, autoNumber(slot))
        else -> words.get(com.joeysretro.joey64.R.string.state_slot_n, slot)
    }

    /** [slot]'s name in the log, always English. */
    fun logName(slot: Int) = when {
        slot == AUTO -> "Auto save state"
        isAuto(slot) -> "Auto save state ${autoNumber(slot)}"
        else -> "Slot $slot"
    }

    /** RetroArch's picture of a state sits beside it as `<state file>.png`. */
    fun thumbnailName(saveName: String, slot: Int) = fileName(saveName, slot) + ".png"
}
