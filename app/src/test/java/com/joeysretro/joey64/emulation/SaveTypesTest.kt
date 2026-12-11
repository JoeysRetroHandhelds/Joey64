package com.joeysretro.joey64.emulation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SaveTypesTest {
    private val table: SaveTypes.Table by lazy {
        val f = listOf(File("src/main/assets/savetypes.tsv"), File("app/src/main/assets/savetypes.tsv")).first { it.exists() }
        f.bufferedReader().useLines { SaveTypes.parse(it) }
    }

    @Test fun listByMd5() {
        // Banjo-Tooie (U), Super Mario 64 (U), Majora's Mask (U), Ocarina of Time (U) 1.0, from the core's built-in list.
        assertEquals(SaveTypes.Pick(SaveTypes.EEPROM_16K, SaveTypes.How.List), table.pick("40E98FAA24AC3EBE1D25CB5E5DDF49E4", null, "NB7E", 0))
        assertEquals(SaveTypes.EEPROM_4K, table.pick("20b854b239203baf6c961b850a4a51a2", null, "NSME", 0)?.type)
        assertEquals(SaveTypes.FLASH, table.pick("2a0a8acb61538235bc1094d297fb6556", null, "NZSE", 0)?.type)
        assertEquals(SaveTypes.SRAM, table.pick("5bd1fe107bf8106b2ab6650abecd54d6", null, "CZLE", 0)?.type)
    }

    @Test fun unknownRomByGameId() {
        // A hack keeps its game's ID: Automatic says which game.
        val p = table.pick("00000000000000000000000000000000", "12345678-9ABCDEF0-45", "NSME", 0)!!
        assertEquals(SaveTypes.How.GameId, p.how)
        assertEquals(SaveTypes.EEPROM_4K, p.type)
        assertEquals("Super Mario 64", p.idName)
        assertEquals(SaveTypes.EEPROM_16K, table.pick("00000000000000000000000000000000", null, "NB7E", 0)?.type)
        assertEquals(SaveTypes.FLASH, table.pick("00000000000000000000000000000000", null, "NZSP", 0)?.type)
        // An ID no list names, and no ID at all: the default.
        assertEquals(SaveTypes.Pick(SaveTypes.EEPROM_4K, SaveTypes.How.Default), table.pick("00000000000000000000000000000000", null, "ZZZE", 0))
        assertEquals(SaveTypes.Pick(SaveTypes.EEPROM_4K, SaveTypes.How.Default), table.pick("00000000000000000000000000000000", null, null, null))
    }

    @Test fun coreRules() {
        // rom.c's per-region cases: Kirby 64 early Japanese revisions SRAM, Dracula J 16 Kbit, Nippon Olympics J SRAM.
        assertEquals(SaveTypes.SRAM, table.pick("00000000000000000000000000000000", null, "NK4J", 1)?.type)
        assertEquals(SaveTypes.EEPROM_16K, table.pick("00000000000000000000000000000000", null, "NK4J", 2)?.type)
        assertEquals(SaveTypes.EEPROM_16K, table.pick("00000000000000000000000000000000", null, "NK4E", 0)?.type)
        assertEquals(SaveTypes.EEPROM_16K, table.pick("00000000000000000000000000000000", null, "ND3J", 0)?.type)
        assertEquals(SaveTypes.EEPROM_4K, table.pick("00000000000000000000000000000000", null, "ND4E", 0)?.type)
        assertEquals(SaveTypes.SRAM, table.pick("00000000000000000000000000000000", null, "N3HJ", 0)?.type)
        assertEquals(SaveTypes.EEPROM_4K, table.pick("00000000000000000000000000000000", null, "N3HE", 0)?.type)
    }

    @Test fun homebrewHeader() {
        // Cartridge ID "ED": the save type is the version byte's high nibble.
        assertEquals(SaveTypes.Pick(SaveTypes.FLASH, SaveTypes.How.Header), table.pick("00000000000000000000000000000000", null, "NEDE", 0x50))
        assertEquals(SaveTypes.SRAM, table.pick("00000000000000000000000000000000", null, "NEDE", 0x40)?.type)
        assertEquals(SaveTypes.NONE, table.pick("00000000000000000000000000000000", null, "NEDE", 0x00)?.type)
    }

    @Test fun crcPairWhenMd5Unknown() {
        val t = SaveTypes.parse(sequenceOf("m\tabc\t4k", "c\t0000ABCD-12345678\tsram", "i\tNB7\t16k\tBanjo-Tooie"))
        assertEquals(SaveTypes.Pick(SaveTypes.SRAM, SaveTypes.How.List), t.pick("ffff", "0000abcd-12345678-45", "NB7E", 0))
        assertNull(t.pick(null, null, "NB7E", 0))
    }

    @Test fun tableIsWhole() {
        assertTrue(table.md5.size > 3000)
        assertTrue(table.crc.size > 1500)
        assertTrue(table.ids.size > 150)
    }

    @Test fun pickGoesToTheCore() {
        assertEquals("1", EmuApply.of(EmuSettings(mapOf(EmuKey.SaveType to SaveTypes.EEPROM_16K)), false).env["N64_SAVE_TYPE"])
        assertEquals("2", EmuApply.of(EmuSettings(mapOf(EmuKey.SaveType to SaveTypes.SRAM)), false, hardcore = true).env["N64_SAVE_TYPE"])
        assertNull(EmuApply.of(EmuSettings(mapOf(EmuKey.SaveType to "auto")), false).env["N64_SAVE_TYPE"])
        // One game only: All games never carries it.
        assertEquals("auto", EmuSettings.resolve(mapOf(EmuKey.SaveType to SaveTypes.SRAM), null)[EmuKey.SaveType])
    }
}
