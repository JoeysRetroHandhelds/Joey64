package com.joeysretro.joey64.companion

import org.json.JSONObject

/** Extra reads stay separate from the solo fields so other cartridge revisions
 * can use the original plan verbatim. Only game modes with a live roster qualify. */
internal object Versus {
    fun word(address: Int) = listOf(address, 4, 0, -1, 0, -1, 0, 0, 0, 0, 0, 0, 0, 0)

    fun fields(spec: JSONObject): Map<String, List<Int>> {
        val result = linkedMapOf<String, List<Int>>()
        fun word(name: String, address: Int) {
            result[name] = Versus.word(address)
        }
        when (spec.optString("versus")) {
            "challenge" -> {
                word("rosterSize", 0xac530)
                word("preset", 0xacb98)
                word("rosterMask", 0xacb9c)
                word("weaponSet", 0xacba0)
                fun text(key: String, address: Int, size: Int) {
                    repeat(size) { word(key + it, address + it*4) }
                }
                text("sim", 0x157898, 5)
                text("challenge", 0x1aebfc, 3)
                text("kills", 0x1a9cc4, 2)
                text("deaths", 0x1a9f70, 2)
                for (i in 0..3) {
                    word("roster$i", 0xac500 + 4*i)
                    word("human$i", 0x9a024 + 4*i)
                    val base = 0xac7b8 + i*160
                    text("name${i}_", base, 3)
                    // Twelve 16-bit opponent counters, followed by deaths.
                    for (pair in 0..5) word("frags${i}_$pair", base + 36 + 4*pair)
                    word("lost$i", base + 60)
                }
            }
            "radar" -> {
                word("pilots", 0x16e0f0)
                word("participants", 0x16e624)
                for (i in 0..3) {
                    val base = 0x1379e0 + i*0x4e0
                    word("pilot$i", base + 456)
                    word("hp$i", base + 612)
                    word("x$i", base + 0x4c)
                    word("z$i", base + 0x54)
                }
            }
            "race" -> word("rank2", 0x46f00)
        }
        return result
    }

    fun active(mode: String, values: Map<String, Int>) = when (mode) {
        "challenge" -> values["multiplayer"] == 1 && values["stage"] == 50
        "scores" -> "objectiveList" in values
        "radar" -> values["mission"] == 20
        "race" -> values["players"] == 2
        else -> false
    }

    fun label(values: Map<String, Int>, name: String): String = buildString {
        for (i in 0..4) {
            val bits = values["$name$i"] ?: break
            for (shift in 24 downTo 0 step 8) {
                val code = (bits ushr shift) and 255
                if (code == 0 || code == 10) return@buildString
                append(code.toChar())
            }
        }
    }.trim().uppercase(java.util.Locale.ROOT)

    fun page(mode: String, values: Map<String, Int>): Map<String, Int>? {
        when (mode) {
            "challenge" -> {
                val count = when (values["rosterMask"]) {
                    0x30013 -> 2
                    0x30037 -> 3
                    0x3003f -> 4
                    else -> return null
                }
                if (values["preset"] != 0x00320464 || values["weaponSet"] != 0x01091407 ||
                    values["tick"] != 1 || values["objective"] != 0 ||
                    values["rosterSize"] != (if (count == 2) 3 else count+2)) return null
                if (values["update"] == 0) return PageRules.HELD
                if (label(values, "sim") != "COMBAT SIMULATOR" || label(values, "challenge") != "CHALLENGE 1" ||
                    label(values, "kills") != "KILLS" || label(values, "deaths") != "DEATHS") return null
                val row = mutableMapOf("@versus" to 1, "players" to count)
                for (i in 0 until count) {
                    if (values.getValue("human$i") ushr 23 != 0x100 ||
                        values["roster$i"] != 0x800ac7b8.toInt() + i*160) return null
                    if (label(values, "name${i}_") != "PLAYER " + (i+1)) return null
                    var kills = 0
                    for (j in 0 until values.getValue("rosterSize")) {
                        if (i == j) continue
                        val pair = values.getValue("frags${i}_${j/2}")
                        kills += if (j%2 == 0) pair ushr 16 else pair and 65535
                    }
                    val deaths = values.getValue("lost$i") ushr 16
                    if (kills > 999 || deaths > 999) return null
                    row["k$i"] = kills
                    row["d$i"] = deaths
                }
                for ((key, value) in values) {
                    if (key.startsWith("sim") || key.startsWith("challenge") || key.startsWith("kills") ||
                        key.startsWith("deaths") || key.startsWith("name")) row[key] = value
                }
                return row
            }
            "scores" -> {
                if (values["objectiveList"] != 0 || values["difficulty"] != -1 ||
                    values["scenario"] != 0 || values["multiFlag"] != 0x101 || values.getValue("stage") !in 1..255 ||
                    values.getValue("ticks") !in 1..21599999) return null
                var count = 0
                for (i in 0..3) {
                    val ptr = values.getValue("slot$i")
                    if (ptr == 0) continue
                    if (i != count || ptr ushr 23 != 0x100 || ptr and 3 != 0) return null
                    count++
                }
                if (count < 2) return null
                val row = mutableMapOf("@versus" to 1, "ticks" to values.getValue("ticks"), "players" to count)
                for (i in 0 until count) {
                    var score = 0
                    for (j in 0 until count) {
                        val kills = values.getValue("kill$i$j")
                        if (kills !in 0..9999) return null
                        score += if (i == j) -kills else kills
                    }
                    row["score$i"] = score
                }
                return row
            }
            "radar" -> {
                if (values["mode"] != 7 || values["play"] != 2 ||
                    values["pilots"] != 0x801379e0.toInt()) return null
                val row = mutableMapOf("@versus" to 1)
                var count = 0
                for (i in 0..3) {
                    val state = values.getValue("pilot$i")
                    if (state == 13) continue // unused slot still has coordinates and full shields
                    val hp = values.getValue("hp$i")
                    // A downed pilot goes through destruction and respawn with zero shields.
                    if (state != 3 && !(hp == 0 && (state == 4 || state == 6))) return null
                    if (hp !in 0..383) return null
                    row["hp$i"] = hp
                    for (axis in listOf("x$i", "z$i")) {
                        val bits = values.getValue(axis)
                        if (Float.fromBits(bits) !in -30000f..30000f) return null
                        row[axis] = bits
                    }
                    count++
                }
                // Before GO, empty slots may still look active. Wait for agreement.
                return row.takeIf { count >= 2 && count == values["participants"] }
            }
            "race" -> {
                val one = values.getValue("rank")
                val two = values.getValue("rank2")
                if (values["ai"] != 8 || one !in 0..9 || two !in 0..9 || one == two ||
                    values.getValue("course") !in 0..14 ||
                    Float.fromBits(values.getValue("left")) !in 1f..100f) return null
                return mapOf("@versus" to 1, "course" to values.getValue("course"),
                    "place0" to one+1, "place1" to two+1)
            }
        }
        return null
    }
}
