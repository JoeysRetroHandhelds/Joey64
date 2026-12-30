package com.joeysretro.joey64.touch

import com.joeysretro.joey64.saves.AppBackup
import com.joeysretro.joey64.video.PortraitLayout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PortraitSizeTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun pageCanChangeWithoutMovingAnyButton() {
        for ((w,h) in listOf(1080 to 2400, 1080 to 1920, 480 to 800, 960 to 1280, 1080 to 1080)) {
            val width = w.toFloat()
            val height = h.toFloat()
            val defaults = TouchSettings()
            val controls = defaults.resolved(true, width, height)
            val faces = controls.map { TouchLayouts.place(it, width, height, true) }
            val top = faces.minOf { it.cy - it.h/2 }
            assertTrue(faces.all { it.cy + it.h/2 <= h - w*.02f })
            val swipe = TouchLayouts.backSwipeRects(controls, width, height, true, TouchStick.Fixed)
            assertTrue(swipe.any { it[0] == 0f })
            assertTrue(swipe.any { it[2] == width })
            assertTrue(swipe.all { it[1] > 0 && it[3] <= height })
            // A top camera strip changes the published edge. The navigation inset applies only once.
            for (cut in listOf(0, w/30)) {
                val edge = (((w*3/4 + cut)*1000000L+h-1)/h).toInt()
                val area = requireNotNull(PortraitLayout.below(w,h,edge,0,0,h/40))
                fun page(s: PortraitSize): PortraitLayout.Box {
                    val t = defaults.copy(pageSize = s)
                    assertEquals(controls, t.resolved(true, width, height))
                    return PortraitLayout.fitPage(area,w,h,t)
                }
                val small = page(PortraitSize.Scaled)
                val sizes = PortraitLayout.sizes(defaults, w, h)
                assertEquals(sizes, PortraitLayout.sizes(defaults, h, w))
                assertEquals(h == 2400, PortraitSize.Scaled in sizes)
                if (h == 2400) {
                    assertTrue(small.width * 3 >= w)
                    assertTrue(small.height in 1 until area.height)
                    assertTrue(small.top + small.height <= top)
                } else assertEquals(area, small)
                assertEquals(area, page(PortraitSize.Full))
                assertEquals(if (w == 1080 && h >= 1920) small else area, page(PortraitSize.Automatic))
                assertEquals(area, PortraitLayout.fitPage(area,w,h,defaults.copy(show = TouchShow.Never)))
                assertEquals(area, PortraitLayout.fitPage(area,w,h,null))
                assertEquals(small, page(PortraitSize.Scaled))
            }
        }
    }

    @Test fun touchFilesCarryBothDefaultsAndOverrides() {
        val source = tmp.newFolder()
        val target = tmp.newFolder()
        val old = TouchSettings.fromJson(JSONObject())
        assertEquals(PortraitSize.Automatic, old.pageSize)
        val store = TouchStore(File(source, "controls/touch"))
        store.saveAll(old.copy(pageSize = PortraitSize.Full))
        store.saveGame("Demo", old.copy(pageSize = PortraitSize.Scaled))
        for (file in source.walkTopDown().filter { it.isFile }) {
            val path = file.relativeTo(source).invariantSeparatorsPath
            assertTrue(AppBackup.settingsFile(path))
            file.inputStream().use { AppBackup.restoreSetting(File(target, path), it) }
        }
        val restored = TouchStore(File(target, "controls/touch"))
        assertEquals(PortraitSize.Full, restored.all().pageSize)
        assertEquals(PortraitSize.Scaled, restored.forGame("Demo").pageSize)
        assertEquals(setOf(TouchSettings.ROW_PAGE), restored.ownRows("Demo"))
        assertEquals(restored.all(), restored.forGame("Demo").rowFrom(TouchSettings.ROW_PAGE, restored.all()))
    }
}
