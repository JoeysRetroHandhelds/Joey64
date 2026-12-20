package com.joeysretro.joey64.launcher.boxart

import java.net.HttpURLConnection
import java.io.FileNotFoundException
import java.io.IOException
import java.net.URL
import org.junit.Assert.*
import org.junit.Test

class CoverResponseTest {
    private fun response(status: Int, what: String): ByteArray {
        val connection = object : HttpURLConnection(URL("https://example.invalid/?test=private")) {
            override fun connect() = error("No network")
            override fun disconnect() = Unit
            override fun usingProxy() = false
            override fun getResponseCode() = status
            override fun getInputStream() = byteArrayOf(1, 2, 3).inputStream()
        }
        return ScreenScraper.readResponse(connection, what)
    }

    @Test fun missingMediaAllowsAnotherRegion() {
        val attempts = mutableListOf<Int>()
        val bytes = listOf(404, 200, 500).firstNotNullOfOrNull { code ->
            attempts += code
            try { response(code, "cover") }
            catch (_: NotAnImage) { null }
        }
        assertEquals(listOf(404, 200), attempts)
        assertArrayEquals(byteArrayOf(1, 2, 3), bytes)
    }

    @Test fun noMediaBodyStillReachesTheImageDecoder() {
        assertArrayEquals(byteArrayOf(1, 2, 3), response(200, "cover"))
    }

    @Test fun missingLookupAndBadRequestKeepTheirMeaning() {
        for (code in listOf(400, 404)) {
            assertThrows(FileNotFoundException::class.java) { response(code, "jeuInfos.php") }
        }
        assertThrows(FileNotFoundException::class.java) { response(400, "cover") }
    }

    @Test fun busyAndTemporaryFailuresDoNotMarkArtMissing() {
        for (code in listOf(401, 403, 423, 426, 429, 430, 431)) {
            val ex = assertThrows(ScreenScraper.Busy::class.java) { response(code, "cover") }
            assertEquals(code, ex.code)
        }
        val error = assertThrows(IOException::class.java) { response(503, "cover") }
        assertFalse(error is NotAnImage)
        assertFalse(error.message.orEmpty().contains("private"))
    }
}
