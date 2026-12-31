package com.joeysretro.joey64.companion

import com.joeysretro.joey64.companion.FieldCase.Marker
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class ObjectiveLabelTest {
    @Test fun tagsStayVisibleAtEdgesAndWhenObjectivesCoincide() {
        val locations = listOf(206f,278f,350f,620f,943f,1015f).flatMap { x ->
            listOf(39f,95f,103f,104f,450f,792f,793f,864f).map { Marker(x,it) }
        }
        fun distance(a: Marker,b: Marker) = hypot(a.x-b.x,a.y-b.y)
        for (a in locations) for (b in locations) for (p in locations) {
            val first = a.label(p,b)
            val second = b.label(p,a,first)
            assertTrue(distance(first,second) >= 88)
            for (tag in listOf(first,second)) {
                assertTrue(tag.x in 40f..1200f && tag.y in 40f..856f)
                assertTrue(distance(tag,p) >= 72)
                assertTrue(distance(tag,a) >= 60 && distance(tag,b) >= 60)
            }
        }
    }
}
