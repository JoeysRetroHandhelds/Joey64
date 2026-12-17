package com.joeysretro.joey64.cheats

import org.json.JSONArray
import org.json.JSONObject

/**
 * Enhancement framework step 4 (2026-12-16, dev only): mods as manifests, matched to the exact ROM by MD5, each given to
 * the core as one cheat with a guard (cheat_guard.h), and refused when its writes or scratch overlap another mod's or a
 * code already on. Pure, for unit tests; MainActivity reads the files and logs [Plan.log].
 *
 * Manifest (one JSON object per file):
 *   id, title, kind, version            what it is
 *   md5: ["32 hex", ...]                the ROM builds it was made and checked for; nothing else gets it
 *   code: ["80081FD3 0001", ...]        the GameShark lines, in order (D0/D1 conditions as usual)
 *   verify: [{addr, size, value}]       words RDRAM must hold before the code goes on (addr hex N64 address or offset,
 *                                       size 1 or 2, value hex); at an address the code writes, the code's own value
 *                                       passes too. At least one, or the mod is refused (unverified).
 *   scratch: [{from, to}]               RDRAM the mod uses besides its writes (hex, to exclusive); optional
 *   game                                the copy it was made for, as shown ("GoldenEye 007 (USA)"); optional
 *   checked: {devices, date}            how many devices it was played on, and when (yyyy-MM-dd); optional
 *
 * Settings › Video's Enhancements group (approved mods mockup 2026-12-16) matches a widescreen or 60 fps version to a
 * manifest by its code ([match]): made for this copy (its guard goes on with it), made for another copy (not used), or
 * no manifest (as before).
 */
object Mods {
    data class Range(val from: Int, val to: Int) { fun overlaps(o: Range) = from < o.to && o.from < to }
    data class Word(val addr: Int, val size: Int, val value: Int)
    data class Checked(val devices: Int, val date: String)
    data class Mod(val id: String, val title: String, val md5: Set<String>, val code: List<String>, val verify: List<Word>, val scratch: List<Range>,
                   val game: String? = null, val checked: Checked? = null) {
        /** The code joined the way the core takes one cheat. */
        val line: String get() = code.joinToString(",")
        /** cheat_guard.h's text: ADDR=VAL per verify word. */
        val guard: String get() = verify.joinToString(",") { "%06X=%0${it.size * 2}X".format(it.addr, it.value) }
    }
    data class Plan(val mods: List<Mod>, val log: List<String>)

    private val HEX32 = Regex("[0-9A-Fa-f]{32}")
    private val LINE = Regex("([0-9A-Fa-f]{8})\\s+([0-9A-Fa-f]{4})")

    /** A manifest, or null with the reason in [why]. */
    fun parse(text: String, why: MutableList<String>? = null): Mod? = try {
        val o = JSONObject(text)
        val id = o.optString("id").ifEmpty { o.optString("title") }
        val md5 = o.optJSONArray("md5").strings().filter { HEX32.matches(it) }.map { it.uppercase() }.toSet()
        val code = o.optJSONArray("code").strings().map { it.trim() }.filter { it.isNotEmpty() }
        val verify = o.optJSONArray("verify").objects().map {
            val size = it.getInt("size")
            require(size == 1 || size == 2) { "verify size $size" }
            val a = hex(it.getString("addr")) and 0xFFFFFF
            require(size == 1 || a % 2 == 0) { "odd halfword address" }
            Word(a, size, hex(it.getString("value")))
        }
        val scratch = o.optJSONArray("scratch").objects().map { Range(hex(it.getString("from")) and 0xFFFFFF, hex(it.getString("to")) and 0xFFFFFF) }
        when {
            id.isEmpty() -> { why?.add("no id"); null }
            md5.isEmpty() -> { why?.add("$id: no md5"); null }
            code.isEmpty() || code.any { !LINE.matches(it) } -> { why?.add("$id: code missing or not GameShark lines"); null }
            else -> Mod(id, o.optString("title", id), md5, code, verify, scratch, o.optString("game").ifEmpty { null },
                o.optJSONObject("checked")?.let { c -> Checked(c.optInt("devices"), c.optString("date")).takeIf { it.devices > 0 } })
        }
    } catch (e: Exception) { why?.add("manifest not read: ${e.message}"); null }

    /** The RDRAM bytes a code writes (80/A0 one byte, 81/A1 two); null when it has lines whose writes can't be listed (50 patch codes). */
    fun writes(lines: List<String>): List<Range>? {
        val out = ArrayList<Range>()
        for (l in lines.flatMap { it.split(',') }) {
            val m = LINE.find(l) ?: continue
            val a = m.groupValues[1].toLong(16)
            val addr = (a and 0xFFFFFF).toInt()
            when ((a ushr 24).toInt()) {
                0x80, 0xA0 -> out += Range(addr, addr + 1)
                0x81, 0xA1 -> out += Range(addr, addr + 2)
                0x50 -> return null
            }
        }
        return out
    }

    /**
     * The mods this start gets: those made for [md5], verified, whose writes and scratch overlap nothing already taken.
     * [codesOn] are the cheats and codes on before mods (user cheats, widescreen/60 fps lines, dev cheats), one per entry.
     */
    fun plan(all: List<Mod>, md5: String?, codesOn: List<String>): Plan {
        val log = ArrayList<String>()
        val key = md5?.uppercase()
        val taken = ArrayList<Pair<String, Range>>()
        codesOn.forEachIndexed { i, c -> writes(listOf(c))?.forEach { taken += "code $i" to it } }
        val out = ArrayList<Mod>()
        for (m in all.sortedBy { it.id }) {
            if (key == null || key !in m.md5) continue
            if (m.verify.isEmpty()) { log += "mod ${m.id}: refused, no verify words"; continue }
            val w = writes(m.code)
            if (w == null) { log += "mod ${m.id}: refused, its code has lines whose writes can't be listed"; continue }
            val mine = w + m.scratch
            val clash = taken.firstOrNull { (_, r) -> mine.any { it.overlaps(r) } }
            if (clash != null) {
                val r = mine.first { it.overlaps(clash.second) }
                log += "mod ${m.id}: refused, %06X-%06X overlaps ${clash.first}".format(r.from, r.to - 1)
                continue
            }
            mine.forEach { taken += "mod ${m.id}" to it }
            out += m
            log += "mod ${m.id}: on, ${m.code.size} lines, ${m.verify.size} verify words${if (m.scratch.isEmpty()) "" else ", ${m.scratch.size} scratch"}"
        }
        return Plan(out, log)
    }

    /** How a widescreen or 60 fps version stands against the manifests. */
    sealed class Match {
        /** No manifest has this code: used as before, unverified. */
        object None : Match()
        /** Made and checked for this copy: goes on with its guard. */
        data class ThisCopy(val mod: Mod) : Match()
        /** A manifest has this code for other copies only (the same header, other bytes): not used. */
        data class OtherCopy(val mod: Mod) : Match()
    }

    /** "80081fd3  0001" -> "80081FD3 0001", each line of [lines] (entries may hold several, comma-joined). */
    fun norm(lines: List<String>): List<String> = lines.flatMap { it.split(',') }.mapNotNull { LINE.find(it) }
        .map { "${it.groupValues[1].uppercase()} ${it.groupValues[2].uppercase()}" }

    /** The manifest [codes] belong to for [md5], by the same lines in any order; [md5] null (a 64DD disk's cartridge) is never judged. */
    fun match(all: List<Mod>, md5: String?, codes: List<String>): Match {
        val want = norm(codes).sorted()
        if (want.isEmpty() || md5 == null) return Match.None
        val same = all.filter { norm(it.code).sorted() == want }
        if (same.isEmpty()) return Match.None
        val key = md5.uppercase()
        return same.firstOrNull { key in it.md5 && it.verify.isNotEmpty() }?.let { Match.ThisCopy(it) }
            ?: Match.OtherCopy(same.first())
    }

    /** The first of [cheats] (name to codes) whose writes overlap [codes]' writes or [scratch]; null when none does. */
    fun clash(codes: List<String>, scratch: List<Range>, cheats: List<Pair<String, List<String>>>): String? {
        val mine = (writes(codes) ?: return null) + scratch
        if (mine.isEmpty()) return null
        return cheats.firstOrNull { (_, c) -> writes(c)?.any { r -> mine.any { it.overlaps(r) } } == true }?.first
    }

    /** The manifests in [dir] (files/mods; none ship yet), by file name; unreadable ones go to [why]. */
    fun readDir(dir: java.io.File, why: MutableList<String>? = null): List<Mod> =
        dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }
            .mapNotNull { f -> runCatching { f.readText() }.getOrNull()?.let { parse(it, why) } }

    private fun hex(s: String) = s.trim().removePrefix("0x").toLong(16).toInt()
    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
}
