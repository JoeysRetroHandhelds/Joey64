package com.joeysretro.joey64.achievements

import java.io.File
import java.util.concurrent.Executors
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineQueuePersistenceTest {
    @get:Rule val folder = TemporaryFolder()
    private val file get() = File(folder.root,"unsent.json")
    private fun open() = RaUnlockQueue(file) {}
    private fun award(i: Int) = RaUnlockQueue.Award("Test",i,"a".repeat(32),0)

    @Test fun nulCannotHidePendingAwardsAfterRestart() {
        assertTrue(open().add(award(7), 1000))
        val original = file.readText()
        val damaged = "[]\u0000" + original
        file.writeText(damaged)
        assertNull(open().snapshot())
        assertFalse(open().add(award(8), 2000))
        open().remove("Test", 7)
        open().clear("Test")
        assertEquals(damaged, file.readText())
        file.writeText(original + "\r\n")
        assertEquals(7, open().all().single().id)
    }

    @Test fun partialRecordsNeverGetOverwritten() {
        for (bad in listOf("[{", "[]trailing", "[{},{}]", "[null]", """[{"id":7,"user":"Test"}]""")) {
            file.writeText(bad)
            assertFalse(open().add(award(10), 5000))
            open().remove("Test", 7)
            open().clear("Test")
            assertEquals(bad, file.readText())
        }
    }

    @Test fun existingQueueAndStaleTemporaryFile() {
        file.writeText("""[{"user":"Test","id":3,"hash":"game","at":511}]""")
        File(folder.root,"unsent.json.tmp").writeText("[]")
        assertTrue(open().add(award(4),1000))
        assertEquals(RaUnlockQueue.Unlock("Test",3,"game",511,false), open().all().first())
        assertEquals(listOf(3,4),open().all().map { it.id })
    }

    @Test fun inaccessibleDestinationCannotReportAnUnlockAsKept() {
        file.writeText("blocked")
        val q = RaUnlockQueue(File(file,"missing/unsent.json")) {}
        assertFalse(q.add(award(1),1000))
        assertEquals("blocked",file.readText())
    }

    @Test fun manySessionsAndLateDeliveryKeepFirstTimeAndAccount() {
        for (i in 1..64) {
            open().add(award(i),i * 86400000L)
            open().add(award(i),i * 86400000L + 3600000)
        }
        open().add(award(2).copy(user="Second"),9000000000)
        assertEquals(64,open().count("TEST"))
        for (i in 1..64) {
            val u = open().all().first { it.user == "Test" && it.id == i }
            assertEquals(i * 86400000L, u.atMs)
            assertFalse(u.hardcore)
            open().remove("Test", i)
        }
        assertEquals("Second",open().all().single().user)
    }

    @Test fun separateHandlesDoNotLoseUnlocks() {
        val pool = Executors.newFixedThreadPool(4)
        try {
            val jobs = (1..32).map { i -> pool.submit { open().add(award(i),1000) } }
            jobs.forEach { it.get() }
            assertEquals((1..32).toList(),open().all().map { it.id }.sorted())
        } finally { pool.shutdownNow() }
    }
}
