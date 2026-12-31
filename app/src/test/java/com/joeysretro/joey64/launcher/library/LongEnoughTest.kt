package com.joeysretro.joey64.launcher.library

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LongEnoughTest {
    @Test fun onlyALongReadShows() = runBlocking {
        assertEquals(listOf(false), flow { emit(false); delay(50); emit(true); delay(20); emit(false); delay(400) }.lasting(300).toList())
        assertEquals(listOf(false, true, false), flow { emit(false); delay(50); emit(true); delay(200); emit(true); delay(600); emit(false); delay(50) }.lasting(300).toList())
    }
}
