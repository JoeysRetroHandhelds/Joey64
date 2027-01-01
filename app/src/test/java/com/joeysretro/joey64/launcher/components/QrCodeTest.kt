package com.joeysretro.joey64.launcher.components

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

/** The same squares as another program's (qrcode-terminal, which npm comes with), for all eight masks. */
class QrCodeTest {
    private fun all(text: String) = (0..7).joinToString("\n") { m -> QrCode.of(text, m)!!.let { q -> (0 until q.size).joinToString("") { y -> (0 until q.size).joinToString("") { x -> if (q.at(x, y)) "1" else "0" } } } }

    @Test fun sameAsAnotherProgram() {
        for ((text, size, sha) in listOf(
            Triple("https://www.microsoft.com/link", 29, "abb444a5349fc7630eb4f28aeee18f80155d95c4e9a6ce2d792b5b9f1586d9f9"),
            Triple("https://www.google.com/device", 29, "e514ae3ab92a3c8068787d63412e6c0c85e3ababe2d06f9a332a80eb06f13b09"),
            Triple("A", 21, "e4120ef453ef27a7b478f575d4e7c905116eb43eef3e319cbe685864fa6dfa8a"),
            Triple("https://www.dropbox.com/oauth2/authorize?" + "abcdefghij".repeat(6), 41, "e6301ce08d88dc45d6757c76fc9765eee694ffeccc36c9cb86509f661cce185f"),
            Triple("https://example.com/" + "0123456789".repeat(13), 49, "4e3c2edf51fc0292103598b39d1762180705cb6b62e0f9c805869db570c1fb5d"),
            Triple("https://example.com/" + "0123456789".repeat(18), 57, "033c2a1795a8753f7766b590b5dec111be872e7c22aebca7504a53bac7819860"))) {
            assertEquals(text, size, QrCode.of(text)!!.size)
            assertEquals(text, sha, MessageDigest.getInstance("SHA-256").digest(all(text).toByteArray()).joinToString("") { "%02x".format(it) })
        }
    }

    @Test fun tooLong() { assertNotNull(QrCode.of("x".repeat(213))); assertNull(QrCode.of("x".repeat(214))) }
}
