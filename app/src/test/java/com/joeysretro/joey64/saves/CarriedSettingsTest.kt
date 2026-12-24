package com.joeysretro.joey64.saves

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Settings audit 2026-12-10, L1b: Language and Netplay › Your name travel in backups and the settings copy. */
class CarriedSettingsTest {
    private fun roundTrip(c: AppBackup.Carried): AppBackup.Carried {
        val o = JSONObject(); AppBackup.putCarried(o, c)
        return AppBackup.carried(JSONObject(o.toString()))
    }

    @Test fun bothRoundTrip() {
        assertEquals(AppBackup.Carried("zh-CN", "Player"), roundTrip(AppBackup.Carried("zh-CN", "Player")))
        // Match system and no name of one's own travel too: they put this device back to them.
        assertEquals(AppBackup.Carried("", ""), roundTrip(AppBackup.Carried("", "")))
    }

    @Test fun olderCopyLeavesThemAsTheyAre() {
        val old = JSONObject().put("theme", "Dark").put("library_sort", "Name")
        val c = AppBackup.carried(old)
        assertNull(c.language)
        assertNull(c.netName)
    }
}
