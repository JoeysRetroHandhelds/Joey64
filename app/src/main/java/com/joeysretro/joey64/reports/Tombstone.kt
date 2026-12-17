package com.joeysretro.joey64.reports

/**
 * A native crash's tombstone (Android 12+, ApplicationExitInfo.getTraceInputStream for REASON_CRASH_NATIVE)
 * read into a short text for a crash report: the signal, the abort message, and the crashing thread's
 * backtrace (library file name only, offset in it, function), then the crashing thread's sp and the memory map around
 * the fault address (the mapping it is in, or that it's in none, and its neighbours: player report 135, 2026-11-29, a
 * SEGV_ACCERR in a state load whose address no one could place). Only the fields named here are read, from AOSP's
 * system/core/debuggerd/proto/tombstone.proto:
 *  - Tombstone: tid 6, signal_info 10, abort_message 14, causes 15, threads 16 (map uint32 -> Thread: key 1,
 *    value 2), memory_mappings 17
 *  - Signal: number 1, name 2, code 3, code_name 4, has_fault_address 8, fault_address 9
 *  - Cause: human_readable 1
 *  - Thread: id 1, name 2, registers 3, current_backtrace 4
 *  - Register: name 1, u64 2
 *  - MemoryMapping: begin_address 1, end_address 2, read 4, write 5, execute 6, mapping_name 7
 *  - BacktraceFrame: rel_pc 1, function_name 4, function_offset 5, file_name 6, file_map_offset 7, build_id 8
 * Before the backtrace, the build ids of the libraries in it that aren't Android's own (/system, /apex): report 1073's
 * Turnip frames didn't fit the driver we thought it was, and nothing in the summary could say which file it was (2026-12-05).
 * Pure: unit tested, and checked on a real one (the Thor, kill -11, 2026-11-07).
 */
object Tombstone {
    const val MAX_FRAMES = 24

    private class Reader(val b: ByteArray, var pos: Int, val end: Int) {
        fun more() = pos < end
        fun varint(): Long {
            var r = 0L; var shift = 0
            while (true) {
                if (pos >= end || shift > 63) throw IllegalArgumentException("bad varint")
                val x = b[pos++].toInt() and 0xff
                r = r or ((x and 0x7f).toLong() shl shift)
                if (x and 0x80 == 0) return r
                shift += 7
            }
        }
        /** The next field: its number and wire type; [bytes] for type 2, [value] for 0/1/5. */
        var field = 0; var type = 0; var value = 0L; var start = 0; var len = 0
        fun next() {
            val key = varint()
            field = (key ushr 3).toInt(); type = (key and 7).toInt()
            when (type) {
                0 -> value = varint()
                1 -> { need(8); value = (0 until 8).fold(0L) { a, i -> a or ((b[pos + i].toLong() and 0xff) shl (8 * i)) }; pos += 8 }
                2 -> { val n = varint(); if (n < 0 || n > end - pos) throw IllegalArgumentException("bad length"); start = pos; len = n.toInt(); pos += len }
                5 -> { need(4); value = (0 until 4).fold(0L) { a, i -> a or ((b[pos + i].toLong() and 0xff) shl (8 * i)) }; pos += 4 }
                else -> throw IllegalArgumentException("wire type $type")
            }
        }
        private fun need(n: Int) { if (end - pos < n) throw IllegalArgumentException("short") }
        fun sub() = Reader(b, start, start + len)
        fun string() = String(b, start, len, Charsets.UTF_8)
    }

    private class Frame(var relPc: Long = 0, var function: String = "", var offset: Long = 0, var file: String = "",
                        var mapOffset: Long = 0, var buildId: String = "")
    private class Thread(var id: Long = 0, var name: String = "", var sp: Long = -1, val frames: MutableList<Frame> = mutableListOf())
    private class Mapping(var begin: Long = 0, var end: Long = 0, var r: Boolean = false, var w: Boolean = false,
                          var x: Boolean = false, var name: String = "")

    /** The summary, or null if [bytes] isn't a tombstone this can read. */
    fun summary(bytes: ByteArray, frames: org.json.JSONArray? = null): String? = try { read(bytes, frames) } catch (e: IllegalArgumentException) { null } catch (e: IndexOutOfBoundsException) { null }

    private fun read(bytes: ByteArray, frames: org.json.JSONArray?): String? {
        val r = Reader(bytes, 0, bytes.size)
        var tid = -1L; var abort = ""
        var sigNo = -1L; var sigName = ""; var code = -1L; var codeName = ""; var hasFault = false; var fault = 0L
        val threads = mutableListOf<Thread>()
        var cause = ""
        val maps = mutableListOf<Mapping>()
        while (r.more()) {
            r.next()
            when {
                r.field == 6 && r.type == 0 -> tid = r.value
                r.field == 14 && r.type == 2 -> abort = r.string()
                r.field == 10 && r.type == 2 -> {
                    val s = r.sub()
                    while (s.more()) {
                        s.next()
                        when {
                            s.field == 1 && s.type == 0 -> sigNo = s.value.toInt().toLong()
                            s.field == 2 && s.type == 2 -> sigName = s.string()
                            s.field == 3 && s.type == 0 -> code = s.value.toInt().toLong()
                            s.field == 4 && s.type == 2 -> codeName = s.string()
                            s.field == 8 && s.type == 0 -> hasFault = s.value != 0L
                            s.field == 9 && s.type == 0 -> fault = s.value
                        }
                    }
                }
                r.field == 15 && r.type == 2 && cause.isEmpty() -> {
                    val c = r.sub()
                    while (c.more()) { c.next(); if (c.field == 1 && c.type == 2) cause = c.string() }
                }
                r.field == 17 && r.type == 2 -> {
                    val m = r.sub(); val map = Mapping()
                    while (m.more()) {
                        m.next()
                        when {
                            m.field == 1 && m.type == 0 -> map.begin = m.value
                            m.field == 2 && m.type == 0 -> map.end = m.value
                            m.field == 4 && m.type == 0 -> map.r = m.value != 0L
                            m.field == 5 && m.type == 0 -> map.w = m.value != 0L
                            m.field == 6 && m.type == 0 -> map.x = m.value != 0L
                            m.field == 7 && m.type == 2 -> map.name = m.string()
                        }
                    }
                    maps += map
                }
                r.field == 16 && r.type == 2 -> {
                    val entry = r.sub()
                    while (entry.more()) {
                        entry.next()
                        if (entry.field == 2 && entry.type == 2) threads += thread(entry.sub())
                    }
                }
            }
        }
        if (sigNo < 0 && threads.isEmpty()) return null
        val sb = StringBuilder()
        sb.append("signal ").append(if (sigNo >= 0) sigNo.toString() else "?")
        if (sigName.isNotEmpty()) sb.append(" (").append(sigName).append(')')
        if (code >= 0) { sb.append(", code ").append(code); if (codeName.isNotEmpty()) sb.append(" (").append(codeName).append(')') }
        if (hasFault) sb.append(", fault addr 0x").append(java.lang.Long.toHexString(fault))
        if (abort.isNotBlank()) sb.append("\nabort: ").append(abort.trim().take(300))
        if (cause.isNotBlank()) sb.append("\ncause: ").append(cause.trim().take(200))
        val exact = threads.singleOrNull { tid > 0 && it.id == tid }
        if (frames != null) exact?.frames?.take(16)?.forEach { f ->
            val module = f.file.substringAfterLast('/')
            if (module.matches(Regex("""[a-zA-Z0-9_+.-]{1,92}\.so"""))) {
                val row = org.json.JSONObject().put("module", module).put("pc", java.lang.Long.toHexString(f.relPc))
                f.buildId.lowercase().takeIf { it.matches(Regex("(?:[a-f0-9]{2}){1,64}")) }?.let { row.put("buildId", it) }
                frames.put(row)
            }
        }
        val crashed = exact
        // Before the backtrace: a report keeps a summary's first 2000 characters (Reports.crash).
        if (crashed != null && crashed.sp >= 0) sb.append("\nsp 0x").append(java.lang.Long.toHexString(crashed.sp))
        if (hasFault && maps.isNotEmpty()) mapsNear(sb, maps.sortedWith { a, b -> java.lang.Long.compareUnsigned(a.begin, b.begin) }, fault)
        if (crashed != null) {
            buildIds(sb, crashed.frames.take(MAX_FRAMES))
            sb.append("\nthread ").append(crashed.name.ifEmpty { "?" })
            for ((i, f) in crashed.frames.take(MAX_FRAMES).withIndex()) {
                sb.append('\n').append('#').append(i.toString().padStart(2, '0')).append(" pc ")
                    .append(java.lang.Long.toHexString(f.relPc).padStart(8, '0')).append("  ")
                    .append(f.file.substringAfterLast('/').ifEmpty { "?" })
                if (f.mapOffset != 0L) sb.append(" (offset 0x").append(java.lang.Long.toHexString(f.mapOffset)).append(')')
                if (f.function.isNotEmpty()) sb.append(" (").append(f.function.take(120)).append('+').append(f.offset).append(')')
            }
            if (crashed.frames.size > MAX_FRAMES) sb.append("\n... ").append(crashed.frames.size - MAX_FRAMES).append(" more")
        }
        return sb.toString()
    }

    /** "build ids: libx.so 0123456789abcdef, ...": the first 4 libraries of [frames] not under /system or /apex, 16 hex each. */
    private fun buildIds(sb: StringBuilder, frames: List<Frame>) {
        val seen = LinkedHashMap<String, String>()
        for (f in frames) {
            if (f.buildId.isEmpty() || f.file.startsWith("/system/") || f.file.startsWith("/apex/")) continue
            val name = f.file.substringAfterLast('/').ifEmpty { "?" }
            if (name !in seen && seen.size < 4) seen[name] = f.buildId.take(16)
        }
        if (seen.isNotEmpty()) sb.append("\nbuild ids: ").append(seen.entries.joinToString(", ") { "${it.key} ${it.value}" })
    }

    /** The mapping [fault] is in (or "in no map") with the one before and after it; addresses compared unsigned. */
    private fun mapsNear(sb: StringBuilder, maps: List<Mapping>, fault: Long) {
        val inIt = maps.indexOfFirst { java.lang.Long.compareUnsigned(fault, it.begin) >= 0 && java.lang.Long.compareUnsigned(fault, it.end) < 0 }
        val after = maps.indexOfFirst { java.lang.Long.compareUnsigned(it.begin, fault) > 0 }.let { if (it < 0) maps.size else it }
        sb.append(if (inIt >= 0) "\nfault in map:" else "\nfault in no map; maps around it:")
        val from = if (inIt >= 0) inIt - 1 else after - 1
        val to = if (inIt >= 0) inIt + 1 else after
        for (i in from..to) {
            val m = maps.getOrNull(i) ?: continue
            sb.append('\n').append(if (i == inIt) "> " else "  ")
                .append(java.lang.Long.toHexString(m.begin)).append('-').append(java.lang.Long.toHexString(m.end)).append(' ')
                .append(if (m.r) 'r' else '-').append(if (m.w) 'w' else '-').append(if (m.x) 'x' else '-').append(' ')
                .append((if (m.name.startsWith("/")) m.name.substringAfterLast('/') else m.name).take(80))
        }
    }

    private fun thread(r: Reader): Thread {
        val t = Thread()
        while (r.more()) {
            r.next()
            when {
                r.field == 1 && r.type == 0 -> t.id = r.value
                r.field == 2 && r.type == 2 -> t.name = r.string()
                r.field == 3 && r.type == 2 -> {
                    val g = r.sub(); var name = ""; var v = 0L
                    while (g.more()) {
                        g.next()
                        if (g.field == 1 && g.type == 2) name = g.string() else if (g.field == 2 && g.type == 0) v = g.value
                    }
                    if (name == "sp") t.sp = v
                }
                r.field == 4 && r.type == 2 -> {
                    val fr = r.sub(); val f = Frame()
                    while (fr.more()) {
                        fr.next()
                        when {
                            fr.field == 1 && fr.type == 0 -> f.relPc = fr.value
                            fr.field == 4 && fr.type == 2 -> f.function = fr.string()
                            fr.field == 5 && fr.type == 0 -> f.offset = fr.value
                            fr.field == 6 && fr.type == 2 -> f.file = fr.string()
                            fr.field == 7 && fr.type == 0 -> f.mapOffset = fr.value
                            fr.field == 8 && fr.type == 2 -> f.buildId = fr.string()
                        }
                    }
                    t.frames += f
                }
            }
        }
        return t
    }
}
