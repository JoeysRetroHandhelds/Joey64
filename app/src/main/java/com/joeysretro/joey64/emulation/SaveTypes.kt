package com.joeysretro.joey64.emulation

import android.content.Context
import com.joeysretro.joey64.JLog

/**
 * What Settings › Emulation › Save type's Automatic gives a game (approved savetype mockup 2026-12-11): the save chip
 * the core picks when nothing is forced, so the row can say "Automatic · EEPROM 16 Kbit" and why. It mirrors the
 * core's order (rom.c open_rom): its built-in ROM list by MD5, then by the header's CRC pair; a ROM the list doesn't know
 * takes the homebrew header's type (cartridge ID "ED"), else its game ID's (rom_savetype_from_game_id, with its
 * per-region rules), else EEPROM 4 Kbit. The data is `assets/savetypes.tsv`, made by devtools/make-savetypedb.py from
 * the core's list; the core itself still decides at game start, this only shows it.
 */
object SaveTypes {
    /** The choices' values, as Settings stores them; `none` only comes from the list (a game with no save chip). */
    const val EEPROM_4K = "eeprom4k"
    const val EEPROM_16K = "eeprom16k"
    const val SRAM = "sram"
    const val FLASH = "flash"
    const val NONE = "none"

    /** The core's m64p_rom_save_type for a picked value, as N64_SAVE_TYPE; null for Automatic. */
    fun coreType(value: String): Int? = when (value) {
        EEPROM_4K -> 0; EEPROM_16K -> 1; SRAM -> 2; FLASH -> 3; else -> null
    }

    enum class How { List, GameId, Header, Default }

    /** Automatic's pick: the type, how it was found, and for [How.GameId] the game the ID belongs to. */
    data class Pick(val type: String, val how: How, val idName: String? = null)

    class Table(val md5: Map<String, String>, val crc: Map<String, String>, val ids: Map<String, Pair<String, String>>) {
        /**
         * [headerKey] "CRC1-CRC2-CC" as the library keeps it, [headerId] the 4-character game code ("NB7E"), [revision]
         * the header's version byte. Null when the game hasn't been read yet (no MD5).
         */
        fun pick(md5: String?, headerKey: String?, headerId: String?, revision: Int?): Pick? {
            if (md5.isNullOrEmpty()) return null
            md5.lowercase().let { m -> this.md5[m]?.let { return Pick(it, How.List) } }
            headerKey?.split('-')?.takeIf { it.size >= 2 }?.let { k -> crc[k[0].uppercase() + "-" + k[1].uppercase()]?.let { return Pick(it, How.List) } }
            val code = headerId ?: return Pick(EEPROM_4K, How.Default)
            val rev = revision ?: 0
            if (code.length >= 3 && code.substring(1, 3) == "ED") return Pick(homebrew(rev shr 4), How.Header)
            val id = code.take(3)
            val region = code.getOrNull(3)
            val (t, name) = ids[id] ?: return Pick(EEPROM_4K, How.Default)
            val type = if (t == RULE) rule(id, region, rev) else t
            return Pick(type, How.GameId, name)
        }
    }

    private const val RULE = "rule"

    /** rom.c's per-region cases (ares' exceptions), kept in code there. */
    internal fun rule(id: String, region: Char?, revision: Int): String = when (id) {
        "NK4" -> if (region == 'J' && revision < 2) SRAM else EEPROM_16K
        "ND3", "ND4" -> if (region == 'J') EEPROM_16K else EEPROM_4K
        "N3H" -> if (region == 'J') SRAM else EEPROM_4K
        else -> EEPROM_4K
    }

    /** The Advanced Homebrew ROM Header's save type (n64brew.dev ROM_Header), as rom.c maps it. */
    internal fun homebrew(t: Int): String = when (t) {
        1 -> EEPROM_4K; 2 -> EEPROM_16K; 3, 4, 6 -> SRAM; 5 -> FLASH; else -> NONE
    }

    private fun value(tsv: String) = when (tsv) {
        "4k" -> EEPROM_4K; "16k" -> EEPROM_16K; "sram" -> SRAM; "flash" -> FLASH; "none" -> NONE; else -> tsv
    }

    fun parse(lines: Sequence<String>): Table {
        val m = HashMap<String, String>(4096); val c = HashMap<String, String>(2048); val i = HashMap<String, Pair<String, String>>()
        for (line in lines) {
            if (line.isEmpty() || line.startsWith("#")) continue
            val f = line.split('\t')
            if (f.size < 3) continue
            when (f[0]) {
                "m" -> m[f[1]] = value(f[2])
                "c" -> c[f[1]] = value(f[2])
                "i" -> i[f[1]] = value(f[2]) to f.getOrElse(3) { "" }
            }
        }
        return Table(m, c, i)
    }

    @Volatile private var table: Table? = null

    fun load(context: Context): Table = table ?: try {
        context.assets.open("savetypes.tsv").bufferedReader().useLines { parse(it) }
    } catch (e: Exception) {
        JLog.e("Joey64Emu", "can't read savetypes.tsv: $e"); Table(emptyMap(), emptyMap(), emptyMap())
    }.also { table = it }
}
