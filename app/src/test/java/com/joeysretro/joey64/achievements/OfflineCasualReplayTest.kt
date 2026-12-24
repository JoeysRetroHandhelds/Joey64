package com.joeysretro.joey64.achievements

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import com.joeysretro.joey64.achievements.OfflineCasualReplay.Result

class OfflineCasualReplayTest {
    @get:Rule val folder = TemporaryFolder()
    private fun open() = RaUnlockQueue(File(folder.root,"synthetic.json")) {}
    private fun put(i: Int, name: String = "Fixture", hard: Boolean = false) {
        assertTrue(open().add(RaUnlockQueue.Award(name,i,"a".repeat(32),0,hard), i*1000L))
    }
    private val day100 = 8640000000L

    @Test fun delayedDeliveryAndRestartAfterPartialSuccess() {
        for (i in 1..64) put(i)
        put(1,"Other")
        put(100,hard=true)
        val delivered = mutableListOf<Int>()
        fun attempt(result: (Int)->Result) = OfflineCasualReplay(open()).replay("fixture",day100,{true},{true}) { u,age ->
            assertFalse(u.hardcore)
            assertEquals("Fixture",u.user)
            assertEquals(8640000L - u.id, age)
            result(u.id).also { if (it != Result.RetryLater) delivered.add(u.id) }
        }
        assertEquals(0,attempt { throw IOException("simulated disconnection") })
        assertEquals(66,open().all().size)
        assertEquals(10,attempt { if (it==11) Result.RetryLater else Result.Accepted })
        assertEquals(56,open().all().size)
        assertEquals(54,attempt { if (it==11) Result.AlreadyEarned else Result.Accepted })
        assertEquals((1..64).toList(), delivered)
        assertEquals(0,attempt { error("unexpected retry") })
        assertEquals(1,open().count("Other"))
        assertTrue(open().all().single { it.user=="Fixture" }.hardcore)
    }

    @Test fun replaySkipsEntriesSettledOrUpgradedDuringEarlierDelivery() {
        for (id in 1..4) put(id)
        val sent = mutableListOf<Int>()
        val count = OfflineCasualReplay(open()).replay("Fixture", day100, { true }, { true }) { u, _ ->
            sent.add(u.id)
            if (u.id == 1) {
                open().remove("Fixture", 2)
                put(3, hard = true)
            }
            Result.Accepted
        }
        assertEquals(listOf(1, 4), sent)
        assertEquals(2, count)
        val kept = open().all().single()
        assertEquals(3, kept.id)
        assertTrue(kept.hardcore)
    }

    @Test fun reconnectNeedsTheOriginalIntervalEvenWhenTheSameUserReturns() {
        put(1)
        val binding = OfflineBinding<String> {}
        binding.bind("local", "Fixture", true)
        assertNull(binding.connected("Fixture"))
        binding.transition("Fixture", false)
        assertNull(binding.connected("Other"))
        val before = binding.connected("Fixture")!!
        var receipts = 0
        var calls = 0
        fun run(lease: OfflineBinding.State<String>, eligible: Boolean = true) =
            OfflineCasualReplay(open()).onReconnect(binding, lease, day100, { eligible }, {
                receipts++
                true
            }) { _, _ ->
                calls++
                if (calls == 1) {
                    binding.signedOut()
                    binding.transition("Fixture", false)
                }
                Result.Accepted
            }
        assertEquals(0, run(before))
        assertEquals(0, run(before))
        assertEquals(1, open().count("Fixture"))
        assertEquals(0, receipts)
        assertEquals(1, calls)
        val after = binding.connected("Fixture")!!
        assertEquals(0, run(after, false))
        assertEquals(1, run(after))
        assertEquals(1, receipts)
        assertEquals(2, calls)
        assertEquals(0, open().count("Fixture"))
    }

    @Test fun duplicateReconnectCannotDeliverTwiceAndFailedSendReleasesTheInterval() {
        put(2)
        val binding = OfflineBinding<String> {}
        binding.bind("local", "Fixture", false)
        val lease = binding.connected("Fixture")!!
        fun retry() = OfflineCasualReplay(open()).onReconnect(binding, lease, day100, { true }, { true }) { _, _ ->
            Result.AlreadyEarned
        }
        val count = OfflineCasualReplay(open()).onReconnect(binding, lease, day100, { true }, { true }) { _, _ ->
            assertEquals(0, retry())
            throw IOException("connection lost")
        }
        assertEquals(0, count)
        assertEquals(1, open().count("Fixture"))
        assertEquals(1, retry())
        assertEquals(0, retry())
    }

    @Test fun changedRecordSurvivesALateAcknowledgement() {
        put(42)
        assertEquals(0,OfflineCasualReplay(open()).replay("Fixture",day100,{true},{true}) { _,_ ->
            put(42,hard=true)
            Result.Accepted
        })
        assertTrue(open().all().single().hardcore)
    }

    @Test fun stopWhenSessionChangesAndWaitForClockRecovery() {
        put(1); put(2)
        var eligible=false
        fun run(now:Long) = OfflineCasualReplay(open()).replay("Fixture",now,{eligible},{true}) { _,_ ->
            eligible=false
            Result.Accepted
        }
        assertEquals(0,run(day100))
        eligible=true
        assertEquals(0,run(100))
        assertEquals(0,run(day100))
        assertEquals(listOf(1,2),open().all().map { it.id })
    }
}
