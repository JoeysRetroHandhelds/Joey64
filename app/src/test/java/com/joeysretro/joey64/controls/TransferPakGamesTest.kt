package com.joeysretro.joey64.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Which games can use a Transfer Pak, apart from what their Game Boy list is narrowed to, and whether a game goes in it. */
class TransferPakGamesTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun asset(name: String) = listOf("src/main/assets/$name", "app/src/main/assets/$name").map { File(it) }.first { it.isFile }.readLines()
    private val games = TransferPakDb.parsePakGames(asset("tpakgames.txt").asSequence())
    private val groups = asset("tpakdb.tsv").filter { it.isNotBlank() && !it.startsWith("#") }.associate { it.substringBefore('\t') to it.substringAfter('\t') }

    @Test fun aGameThatTakesAnyGameBoyGameCanUseThePak() {
        for (md5 in listOf(ULTRAMAN, BEAST_WARS)) {
            assertTrue(TransferPakDb.takesPak(games, md5)); assertTrue(TransferPakDb.takesPak(games, md5.lowercase()))
            assertNull(TransferPakDb.groupOf(groups, md5)) // its list still shows every Game Boy game
        }
        assertTrue(TransferPakDb.takesPak(games, STADIUM)); assertEquals("pokemon1", TransferPakDb.groupOf(groups, STADIUM))
        assertFalse(TransferPakDb.takesPak(games, SMASH)); assertFalse(TransferPakDb.takesPak(games, null))
        assertTrue(games.all { Regex("[0-9a-f]{32}").matches(it) })
    }

    @Test fun aGameBoyGameThatCantBeCopiedDoesntGoIn() {
        fun zip(entry: String) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { it.putNextEntry(ZipEntry(entry)); it.write(1); it.closeEntry() } }.toByteArray()
        val files = mapOf("gb" to byteArrayOf(1), "sav" to byteArrayOf(1), "zip" to zip("Red.gb"), "other" to zip("read me.txt"))
        val none = File(tmp.root, "none.srm"); val copy = tmp.newFile("Red.srm")
        fun goes(game: String, name: String, save: String? = null, here: File = none) = GameBoyFiles.goesIn(game, name, save, here) { u ->
            if (u == "denied") throw SecurityException("no grant") else files[u]?.inputStream() }
        assertTrue(goes("gb", "Red.gb")); assertTrue(goes("gb", "Red.gb", "sav")); assertTrue(goes("zip", "Red.zip"))
        assertFalse(goes("gone", "Red.gb")); assertFalse(goes("denied", "Red.gb")); assertFalse(goes("other", "Red.zip"))
        assertFalse(goes("gb", "Red.gb", "gone")); assertTrue(goes("gb", "Red.gb", "gone", copy)) // the copy here plays on
    }

    private companion object {
        const val ULTRAMAN = "52F4F3320607F3E8DD1A16A2F1BFBDB0"
        const val BEAST_WARS = "3D22D5BD7997293612ECDD3046BEBA13"
        const val STADIUM = "ED1378BC12115F71209A77844965BA50"
        const val SMASH = "F7C52568A31AADF26E14DC2B6416B2ED"
    }
}
