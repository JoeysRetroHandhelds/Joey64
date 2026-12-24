package com.joeysretro.joey64.achievements

import java.io.File
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineCasualSessionTest {
    @get:Rule val folder = TemporaryFolder()
    private val hash = "a".repeat(32)
    private val file get() = File(folder.root,"unsent.json")
    private fun queue() = RaUnlockQueue(file) {}
    private fun sets() = OfflineSets(folder.root) { _, id -> id == 14 }
    private fun seed() {
        val body = JSONObject("""{"Success":true,"GameId":14,"ConsoleId":2,"Sets":[
            {"Type":"core","Achievements":[{"ID":42,"Flags":3},{"ID":43,"Flags":3},
            {"ID":44,"Flags":5},{"ID":101000001,"Flags":3}]},
            {"Type":"bonus","Achievements":[{"ID":45,"Flags":3}]}]}""")
        assertTrue(sets().keep(hash,14,body))
    }

    private fun start(name: String = "Test", hard: Boolean = false, by: OfflineBy = OfflineBy.Joey64,
                      enabled: Boolean = true, disconnected: Boolean = true,
                      progress: OfflineCasualSession.Progress? = OfflineCasualSession.Progress(name,14,emptySet())) =
        OfflineCasualSession.start(sets(),queue(),name,hash,14,progress,enabled,hard,by,disconnected)

    @Test fun reconnectRequiresMatchingGameAndExistingAccountBeforeAcknowledgement() {
        seed()
        fun history() = OfflineProgressStore(File(folder.root, "history"))
        assertTrue(history().replace("Other", 14, setOf(43), emptySet(), 0))
        assertTrue(history().replace("Test", 15, emptySet(), emptySet(), 0))
        assertTrue(start()!!.record(42, 1000L))
        val binding = OfflineBinding<String> {}
        binding.bind("synthetic", "Test", false)
        fun reconnect(game: Int?) = OfflineCasualReplay(queue()).onReconnect(binding,
            binding.connected("Test")!!, 2000L, { true }, { item ->
                OfflineCasualSession.rememberReceipt(sets(), history(), queue(), item) { md5 ->
                    assertEquals(hash, md5)
                    game
                }
            }) { _, _ -> OfflineCasualReplay.Result.AlreadyEarned }
        assertEquals(0, reconnect(null))
        assertEquals(0, reconnect(15))
        assertEquals(0, reconnect(14))
        assertNull(history().read("Test", 14))
        assertEquals(1, queue().count("Test"))
        assertTrue(history().replace("Test", 14, emptySet(), emptySet(), 0))
        val item = queue().all().single()
        for (wrong in listOf(item.copy(id = 45), item.copy(hardcore = true), item.copy(hash = "b".repeat(32)))) {
            assertFalse(OfflineCasualSession.rememberReceipt(sets(), history(), queue(), wrong) { 14 })
        }
        assertEquals(emptySet<Int>(), history().read("Test", 14)!!.earned)
        assertEquals(1, reconnect(14))
        assertEquals(0, queue().count("Test"))
        assertEquals(setOf(42), start(progress = history().read("Test", 14))!!.earnedIds())
        assertEquals(emptySet<Int>(), history().read("Test", 15)!!.earned)
        assertEquals(setOf(43), history().read("Other", 14)!!.earned)
    }

    @Test fun offlineReadyCountsSurviveRepeatedColdStartsAfterCacheAges() {
        seed()
        fun history() = OfflineProgressStore(File(folder.root, "history"))
        assertTrue(history().merge("Fixture", 14, emptySet()))
        assertTrue(File(folder.root, "$hash.json").setLastModified(1000000L))
        val options = RaOptions()
        try {
            repeat(32) { visit ->
                OfflineGame.clear()
                assertNull(OfflineGame.badge.value)
                assertTrue(OfflineGame.prepare(sets(), history(), queue(), "Fixture", hash, 1, 14, options, true))
                val badge = OfflineGame.badge.value!!
                val expected = when (visit) {
                    0 -> 0
                    in 1..16 -> 1
                    else -> 2
                }
                assertEquals(2, badge.total)
                assertEquals(expected, badge.earned)
                assertEquals(expected, badge.pending)
                val session = OfflineGame.forLaunch("Fixture", options, false)!!.session
                assertEquals(visit == 0, session.record(42, 1000L))
                if (visit >= 16) assertEquals(visit == 16, session.record(43, 8640000000L))
            }
            assertEquals(listOf(42, 43), queue().all().map { it.id })
        } finally { OfflineGame.clear() }
    }

    @Test fun repeatedColdStartsThenInterruptedLateDeliveryPreserveEveryUnlock() {
        seed()
        fun history() = OfflineProgressStore(File(folder.root, "history"))
        assertTrue(history().merge("Fixture", 14, emptySet()))
        assertTrue(File(folder.root, "$hash.json").setLastModified(1000000L))
        val options = RaOptions()
        val day = 86_400_000L
        fun restart(earned: Int, pending: Int): OfflineCasualSession {
            OfflineGame.clear()
            assertTrue(OfflineGame.prepare(sets(), history(), queue(), "Fixture", hash, 1, 14, options, true))
            val badge = OfflineGame.badge.value!!
            assertEquals(earned, badge.earned)
            assertEquals(pending, badge.pending)
            return OfflineGame.forLaunch("Fixture", options, false)!!.session
        }
        val attempts = mutableListOf<Pair<Int, Long>>()
        fun reconnect(days: Long, drop: Boolean): Int {
            OfflineGame.clear()
            val binding = OfflineBinding<String> {}
            binding.bind("local", "Fixture", true)
            binding.transition("Fixture", false)
            val lease = binding.connected("Fixture")!!
            return OfflineCasualReplay(queue()).onReconnect(binding, lease, days * day, { true }, {
                history().note(it.user, 14, it.id, false)
                history().merge(it.user, 14, setOf(it.id))
            }) { unlock, seconds ->
                attempts.add(unlock.id to seconds)
                if (drop && unlock.id == 43) throw java.io.IOException("lost reply")
                if (drop) OfflineCasualReplay.Result.Accepted else OfflineCasualReplay.Result.AlreadyEarned
            }
        }
        try {
            assertTrue(restart(0, 0).record(42, day))
            for (i in 2..30) assertFalse(restart(1, 1).record(42, i * day))
            assertTrue(restart(1, 1).record(43, 31 * day))
            val began = history().mark() // an answer this old can't take back what was sent since
            assertEquals(1, reconnect(90, true))
            assertEquals(listOf(43), queue().all().map { it.id })
            assertFalse(restart(2, 1).record(42, 91 * day))
            assertEquals(1, reconnect(100, false))
            assertTrue(history().replace("Fixture", 14, emptySet(), emptySet(), began))
            val last = restart(2, 0)
            for (id in 42..43) assertFalse(last.record(id, 101 * day))
            assertEquals(0, reconnect(102, false))
            assertEquals(listOf(42 to 89 * 86400L, 43 to 59 * 86400L, 43 to 69 * 86400L), attempts)
        } finally { OfflineGame.clear() }
    }

    @Test fun oneShotUnlockSurvivesTransientQueueRefusalWithOriginalTime() {
        seed()
        var refusal = 0
        val storage = RaUnlockQueue(file) { message ->
            if (message.startsWith("offline queue unreadable")) {
                refusal++
                assertTrue(file.delete()) // Remove only the empty fixture directory.
            }
        }
        val session = OfflineCasualSession.start(sets(), storage, "Test", hash, 14,
            OfflineCasualSession.Progress("Test",14,emptySet()), true, false, OfflineBy.Joey64, true)!!
        assertTrue(file.mkdir())
        assertTrue(session.record(42,12345L))
        assertEquals(1, refusal)
        assertFalse(session.record(42,54321L))
        assertEquals(listOf(RaUnlockQueue.Unlock("Test",42,hash,12345L)),queue().all())
        assertEquals(setOf(43),start()!!.remaining())
    }

    @Test fun failedTempWriteRetriesWithoutReplacingAnotherProfile() {
        seed()
        val other = RaUnlockQueue.Award("Other",42,hash,0,hardcore=true)
        assertTrue(queue().add(other,999L))
        val blocked = folder.newFile("cannot-create-here")
        var attempts = 0
        val target = object : File(file.path) {
            // Keep reads on the real fixture. Refuse only the first two temporary files.
            override fun getAbsoluteFile(): File =
                if (++attempts < 3) File(blocked,"unsent.json") else super.getAbsoluteFile()
        }
        val storage = RaUnlockQueue(target) {}
        val session = OfflineCasualSession.start(sets(),storage,"Test",hash,14,
            OfflineCasualSession.Progress("Test",14,emptySet()),true,false,OfflineBy.Joey64,true)!!
        assertTrue(session.record(42,12345L))
        assertEquals(3, attempts)
        assertEquals(listOf(RaUnlockQueue.Unlock("Other",42,hash,999L,true),
            RaUnlockQueue.Unlock("Test",42,hash,12345L)), queue().all())
    }

    @Test fun interruptionStopsStorageRetryAndLeavesTriggerUnconfirmed() {
        seed()
        var failures=0
        val storage = RaUnlockQueue(file) { failures++; Thread.currentThread().interrupt() }
        val session = OfflineCasualSession.start(sets(),storage,"Test",hash,14,
            OfflineCasualSession.Progress("Test",14,emptySet()),true,false,OfflineBy.Joey64,true)!!
        file.writeText("unreadable fixture")
        try {
            assertFalse(session.record(42,12345L))
            assertTrue(Thread.currentThread().isInterrupted)
        } finally { Thread.interrupted() }
        assertEquals(1, failures)
        assertTrue(42 in session.remaining())
        assertEquals("unreadable fixture",file.readText())
    }

    @Test fun signOutWarningCountsOnlyThisAccountsKnownAwardsWhilePrimaryIsUnreadable() {
        file.writeText("unreadable fixture")
        val award = RaUnlockQueue.Award("Test",42,hash,0)
        assertTrue(queue().stageCasual(award,100L))
        assertTrue(queue().stageCasual(award.copy(user="Other"),200L))
        assertTrue(queue().stageCasual(award.copy(user="other",id=43),300L))
        assertEquals(1, queue().count("TEST"))
        assertEquals(2, queue().count("Other"))
        assertEquals(0, queue().count("Third"))
        assertNull(queue().snapshot())
        assertEquals("unreadable fixture", file.readText())
        file.writeText("[]")
        assertEquals(3,queue().snapshot()!!.size)
        assertEquals(1, queue().count("test"))
    }

    @Test fun pendingUnlockSurvivesRestartAfterAllThreeAttemptsFail() {
        seed()
        val session = start()!!
        file.writeText("unreadable fixture")
        assertFalse(session.record(42,12345L))
        assertEquals("unreadable fixture", file.readText())
        assertTrue(session.earnedIds().isEmpty())
        // After the primary queue becomes readable, a fresh handle must recover the one-shot trigger.
        file.writeText("[]")
        val restored = RaUnlockQueue.Unlock("Test",42,hash,12345L)
        assertEquals(listOf(restored), queue().snapshot())
        assertEquals(setOf(43), start()!!.remaining())
        assertTrue(queue().acknowledgeCasual(restored))
        assertEquals(emptyList<RaUnlockQueue.Unlock>(),queue().snapshot())
    }

    @Test fun interruptedRecoveryMergeKeepsHardcoreAndOtherAccountsSeparate() {
        val award = RaUnlockQueue.Award("Test",42,hash,0)
        assertTrue(queue().add(award.copy(hardcore=true),100L))
        // Simulate the primary already containing a row at restart, but cleanup interrupted.
        assertTrue(queue().stageCasual(award.copy(user="TEST"),200L))
        assertTrue(queue().stageCasual(award.copy(user="Other"),300L))
        assertTrue(queue().stageCasual(award.copy(user="other"),400L))
        val restored = queue().snapshot()!!
        assertEquals(listOf(
            RaUnlockQueue.Unlock("Test",42,hash,100L,true),
            RaUnlockQueue.Unlock("Other",42,hash,300L,false)
        ),restored)
        assertFalse(queue().acknowledgeCasual(restored.first()))
        assertTrue(queue().acknowledgeCasual(restored.last()))
        assertEquals(listOf(restored.first()),queue().snapshot())
    }

    @Test fun malformedRecoveryCannotReplaceExistingProgressOrBeAcknowledged() {
        val award = RaUnlockQueue.Award("Test",42,hash,0)
        assertTrue(queue().add(award,100L))
        val before = file.readText()
        val pending = queue().snapshot()!!.single()
        val backup = File(file.path+".casual")
        for (broken in listOf("[",before+"broken",before.replace(hash,"invalid"))) {
            backup.writeText(broken)
            assertEquals(1,queue().count("test"))
            assertNull(queue().snapshot())
            assertFalse(queue().acknowledgeCasual(pending))
            assertFalse(queue().stageCasual(award.copy(id=43),200L))
            assertEquals(before,file.readText())
            assertEquals(broken,backup.readText())
        }
    }

    @Test fun refuseInvalidOrHardcoreFallbackAndRetryFailedPromotion() {
        val award = RaUnlockQueue.Award("Test",42,hash,0)
        assertFalse(queue().stageCasual(award.copy(hardcore=true),100L))
        assertFalse(queue().stageCasual(award.copy(hash="bad"),100L))
        assertFalse(queue().stageCasual(award.copy(secondsAgo=1),100L))
        assertTrue(queue().stageCasual(award,100L))
        val blocked = folder.newFile("blocked")
        val target = object : File(file.path) {
            override fun getAbsoluteFile(): File = File(blocked,"unsent.json")
        }
        assertNull(RaUnlockQueue(target) {}.snapshot())
        assertTrue(File(file.path+".casual").isFile)
        assertEquals(listOf(RaUnlockQueue.Unlock("Test",42,hash,100L)),queue().snapshot())
        assertFalse(File(file.path+".casual").exists())
    }
    @Test fun repeatedQueueRefusalDoesNotPublishOrReplaceDamagedRecords() {
        seed()
        var failures = 0
        val storage = RaUnlockQueue(file) { failures++ }
        val session = OfflineCasualSession.start(sets(),storage,"Test",hash,14,
            OfflineCasualSession.Progress("Test",14,emptySet()),true,false,OfflineBy.Joey64,true)!!
        file.writeText("unreadable fixture")
        assertFalse(session.record(44,12345L))
        assertEquals(0, failures)
        assertFalse(session.record(42,12345L))
        assertEquals(3, failures)
        assertEquals("unreadable fixture",file.readText())
        assertTrue(session.earnedIds().isEmpty())
    }

    @Test fun unavailableHardcorePreferenceDoesNotDisableCasualOffline() {
        seed()
        val history = OfflineProgressStore(File(folder.root,"history"))
        assertTrue(history.merge("Test",14,setOf(42)))
        val saved = RaOptions(hardcore = true)
        try {
            assertNull(OfflineGame.localOptions(saved, true, false))
            assertNull(OfflineGame.localOptions(saved, null, false))
            for (available in listOf(true, false, null)) {
                assertNull(OfflineGame.localOptions(saved, available, true))
                assertNull(OfflineGame.localOptions(RaOptions(), available, true))
            }
            val effective = OfflineGame.localOptions(saved, false, false)
            assertEquals(RaOptions(), effective)
            assertTrue(saved.hardcore)
            assertTrue(OfflineGame.previewConnected(sets(),history,queue(),"Test",hash,1,14,effective!!) { true })
            assertEquals(1, OfflineGame.badge.value!!.earned)
            assertNull(OfflineGame.forLaunch("Test",effective,false))
            assertTrue(OfflineGame.prepare(sets(),history,queue(),"Test",hash,1,14,effective,true))
            assertNull(OfflineGame.forLaunch("Test",saved,false))
            assertNull(OfflineGame.forLaunch("Test",effective,true))
            assertNull(OfflineGame.forLaunch("Test",OfflineGame.localOptions(saved,true,false),false))
            assertNotNull(OfflineGame.forLaunch("Test",effective,false))
            for (blocked in listOf(saved.copy(offlineBy=OfflineBy.Proxy), saved.copy(spectator=true),
                    saved.copy(encore=true), saved.copy(achievements=false))) {
                val options = OfflineGame.localOptions(blocked,false,false)!!
                assertFalse(OfflineGame.prepare(sets(),history,queue(),"Test",hash,1,14,options,true))
            }
        } finally { OfflineGame.clear() }
    }

    @Test fun connectedReadinessOnlyShowsVerifiedCountsAndNeverProvidesLocalGameplay() {
        seed()
        val history = OfflineProgressStore(File(folder.root,"history"))
        val binding = OfflineBinding<String> { OfflineGame.clear() }
        fun preview(o: RaOptions = RaOptions(), current: () -> Boolean = { true }) =
            OfflineGame.previewConnected(sets(),history,queue(),"Test",hash,1,14,o,current)
        try {
            binding.bind("fixture","Test",false)
            val initial = binding.revision.value
            val lease = binding.connected("Test")!!
            assertFalse(preview())
            assertTrue(history.merge("Test",14,setOf(42)))
            assertTrue(preview { binding.connected("Test") === lease })
            val badge = OfflineGame.badge.value!!
            assertEquals(1,badge.earned)
            assertEquals(2,badge.total)
            assertNull(OfflineGame.display(badge))
            assertNull(OfflineGame.forLaunch("Test", RaOptions(), false))
            binding.transition("Test",false)
            assertEquals(initial,binding.revision.value)
            binding.transition("Test",true)
            assertEquals(initial+1,binding.revision.value)
            assertNull(OfflineGame.badge.value)
            assertFalse(preview { binding.connected("Test") === lease })
            assertTrue(OfflineGame.prepare(sets(),history,queue(),"Test",hash,1,14,RaOptions(),true))
            assertNotNull(OfflineGame.forLaunch("Test",RaOptions(),false))
            val local = OfflineGame.badge.value!!
            assertEquals(badge, local)
            assertNotNull(OfflineGame.display(local))
            binding.transition("Test",false)
            assertEquals(initial+2,binding.revision.value)
            assertTrue(preview())
            assertEquals(badge, OfflineGame.badge.value)
            assertNull(OfflineGame.display(local))
            assertNull(OfflineGame.forLaunch("Test",RaOptions(),false))
            for (o in listOf(RaOptions(hardcore=true),RaOptions(offlineBy=OfflineBy.Proxy),
                RaOptions(achievements=false),RaOptions(spectator=true),RaOptions(encore=true))) {
                assertFalse(preview(o))
                assertNull(OfflineGame.badge.value)
            }
            var calls = 0
            assertFalse(preview { ++calls==1 })
            assertNull(OfflineGame.badge.value)
            assertTrue(queue().all().isEmpty())
        } finally { OfflineGame.clear() }
    }

    @Test fun stalePreparationAndActivationAreRejected() {
        seed()
        val history=OfflineProgressStore(File(folder.root,"history"))
        assertTrue(history.merge("Fixture",14,emptySet()))
        val options=RaOptions()
        try {
            var calls=0
            assertFalse(OfflineGame.prepare(sets(),history,queue(),"Fixture",hash,1,14,options,true) { ++calls==1 })
            assertNull(OfflineGame.badge.value)
            assertTrue(OfflineGame.prepare(sets(),history,queue(),"Fixture",hash,1,14,options,true))
            val play=OfflineGame.forLaunch("Fixture",options,false)!!
            assertTrue(OfflineGame.activated(play))
            OfflineGame.clear()
            assertFalse(OfflineGame.activated(play))
            assertNull(OfflineGame.forLaunch("Fixture",options,false))
        } finally { OfflineGame.clear() }
    }

    @Test fun launchEligibilityAndPlayerSwitchAreCheckedAgainAtStart() {
        seed()
        val progress=OfflineProgressStore(File(folder.root,"history"))
        assertTrue(progress.merge("Fixture",14,setOf(42)))
        val options=RaOptions()
        fun bind(o: RaOptions, offline: Boolean=true) =
            OfflineGame.prepare(sets(),progress,queue(),"Fixture",hash,1,14,o,offline)
        try {
            assertTrue(bind(options))
            assertEquals(1,OfflineGame.badge.value!!.earned)
            assertEquals(2,OfflineGame.badge.value!!.total)
            assertNull(OfflineGame.forLaunch(null,options,false))
            assertNull(OfflineGame.forLaunch("Other",options,false))
            assertNull(OfflineGame.forLaunch("Fixture",options,true))
            assertNull(OfflineGame.forLaunch("Fixture",options.copy(offlineBy=OfflineBy.Proxy),false))
            assertNotNull(OfflineGame.forLaunch("Fixture",options,false))
            assertFalse(bind(options,false))
            for (o in listOf(options.copy(spectator=true),options.copy(encore=true),
                options.copy(achievements=false),options.copy(hardcore=true),options.copy(offlineBy=OfflineBy.Proxy))) {
                assertFalse(bind(o))
                assertNull(OfflineGame.badge.value)
            }
        } finally { OfflineGame.clear() }
    }

    @Test fun rejectsMissingCacheAndIneligibleSessions() {
        assertNull(start())
        seed()
        assertNull(start(hard=true))
        assertNull(start(by=OfflineBy.Proxy))
        assertNull(start(enabled=false))
        assertNull(start(disconnected=false))
        assertNull(start(name=""))
        assertNull(start(progress=null))
        assertNull(start(progress=OfflineCasualSession.Progress("Other",14,emptySet())))
        assertNull(start(progress=OfflineCasualSession.Progress("Test",15,emptySet())))
    }

    @Test fun restartAndPriorProgressNeverRepublish() {
        seed()
        val session = start()!!
        assertEquals(setOf(42,43),session.remaining())
        for (id in listOf(0,44,45,101000001,999)) assertFalse(session.record(id,1000))
        assertTrue(session.record(42,1000))
        assertFalse(session.record(42,2000))
        assertEquals(setOf(43),start("test")!!.remaining())
        assertEquals(setOf(42,43),start("Other")!!.remaining())
        assertTrue(start(progress=OfflineCasualSession.Progress("test",14,setOf(43)))!!.remaining().isEmpty())
        assertTrue(start()!!.record(43,8640000000L))
        assertTrue(start()!!.remaining().isEmpty())
        assertEquals(listOf(1000L,8640000000L),queue().all().map { it.atMs })
        assertTrue(queue().all().none { it.hardcore })
    }

    @Test fun confirmedButNotLocallyRecordedRemainsPendingAfterColdStart() {
        seed()
        assertTrue(start()!!.record(42,1000))
        fun history() = OfflineProgressStore(File(folder.root,"synthetic-earned"))
        assertTrue(history().merge("Test",14,emptySet()))
        val now = 8640000000L
        val retry = OfflineCasualReplay(queue()).replay("Test",now,{true},{throw java.io.IOException("full")}) { _,_ ->
            OfflineCasualReplay.Result.Accepted
        }
        assertEquals(0,retry)
        assertEquals(setOf(43),start()!!.remaining())
        assertEquals(42,queue().all().single().id)
        val finished = OfflineCasualReplay(queue()).replay("Test",now,{true},{ item ->
            history().merge(item.user,14,setOf(item.id))
        }) { item, age ->
            assertEquals(42,item.id)
            assertEquals(8639999L,age)
            OfflineCasualReplay.Result.AlreadyEarned
        }
        assertEquals(1,finished)
        assertTrue(queue().all().isEmpty())
        val progress = history().read("test",14)
        assertEquals(setOf(43),start(progress=progress)!!.remaining())
        assertEquals(setOf(42,43),start(name="Other")!!.remaining())
    }

    @Test fun profileAndGameMustMatchAcrossRestarts() {
        seed()
        val root = File(folder.root,"private")
        fun history() = OfflineProgressStore(root)
        assertNull(history().read("Fixture",14))
        assertTrue(history().merge("Fixture",14,emptySet()))
        assertTrue(history().read("fixture",14)!!.earned.isEmpty())
        assertNull(history().read("Other",14))
        assertNull(history().read("Fixture",15))
        assertTrue(history().merge("Fixture",14,setOf(42)))
        assertTrue(history().merge("FIXTURE",14,emptySet()))
        assertTrue(history().merge("Other",14,setOf(43)))
        assertTrue(history().merge("Fixture",15,setOf(43)))
        assertEquals(setOf(43),start("Fixture",progress=history().read("Fixture",14))!!.remaining())
        assertEquals(setOf(42),start("Other",progress=history().read("Other",14))!!.remaining())
        assertNull(start("Fixture",progress=history().read("Other",14)))
        assertNull(start("Fixture",progress=history().read("Fixture",15)))
        assertFalse(history().merge("Fixture",14,setOf(-1)))
        assertTrue(root.walk().filter { it.isFile }.none { it.readText().contains("Fixture",true) })
    }

    @Test fun legacyProgressCanGainModesWithoutLosingReceiptsAndBadModesFailClosed() {
        val root = File(folder.root, "legacy")
        val store = OfflineProgressStore(root)
        assertTrue(store.merge("Fixture", 14, setOf(42)))
        val file = root.walk().single { it.isFile }
        val old = JSONObject(file.readText())
        old.remove("hardcore")
        file.writeText(old.toString())
        assertEquals(setOf(42), store.read("Fixture",14)!!.earned)
        assertTrue(store.read("Fixture",14)!!.hardcore.isEmpty())
        assertTrue(store.merge("Fixture", 14, setOf(42), hardcore = setOf(42)))
        assertTrue(store.merge("Fixture", 14, setOf(43)))
        assertEquals(setOf(42,43), store.read("Fixture",14)!!.earned)
        assertEquals(setOf(42), store.read("Fixture",14)!!.hardcore)
        assertFalse(store.merge("Fixture", 14, setOf(43), hardcore = setOf(44)))
        val invalid = old.put("hardcore", org.json.JSONArray().put(44)).toString()
        file.writeText(invalid)
        assertNull(store.read("Fixture",14))
        assertFalse(store.merge("Fixture",14,setOf(43)))
        assertEquals(invalid, file.readText())
    }

    @Test fun coldRestartRefusesTwoConflictingProgressSnapshots() {
        seed()
        val root = File(folder.root, "history")
        fun store() = OfflineProgressStore(root)
        assertTrue(store().merge("Test", 14, setOf(42)))
        val saved = root.walk().single { it.isFile }
        val first = saved.readText()
        assertTrue(store().merge("Test", 14, setOf(43)))
        val latest = saved.readText()
        for (separator in listOf("\n", "\u0000")) {
            val mixed = first + separator + latest
            saved.writeText(mixed)
            assertNull(start(progress = store().read("Test", 14)))
            assertFalse(store().replace("Test", 14, setOf(45), emptySet(), 0))
            assertEquals(mixed, saved.readText())
        }
        saved.writeText(latest + " \r\n")
        assertEquals(setOf(42, 43), store().read("Test", 14)!!.earned)
    }

    @Test fun malformedGameIdentityCannotBeSilentlyRoundedOnRestart() {
        val root = File(folder.root, "history")
        val store = OfflineProgressStore(root)
        assertTrue(store.merge("Test", 14, setOf(42)))
        val saved = root.walk().single { it.isFile }
        val invalid = JSONObject(saved.readText()).put("game", 14.5).toString()
        saved.writeText(invalid)
        assertNull(OfflineProgressStore(root).read("Test", 14))
        assertFalse(store.merge("Test", 14, setOf(43)))
        assertEquals(invalid, saved.readText())
    }

    @Test fun damagedProgressNeverBecomesAnEmptyAccount() {
        val root = File(folder.root,"history")
        val store = OfflineProgressStore(root)
        assertTrue(store.merge("Fixture",14,setOf(42)))
        val file = root.walk().single { it.isFile }
        file.writeText("{")
        assertNull(store.read("Fixture",14))
        assertFalse(store.merge("Fixture",14,setOf(43)))
        assertEquals("{", file.readText())
    }

    @Test fun unreadablePendingFileNeverAcknowledgesOrOverwrites() {
        seed()
        val session = start()!!
        file.writeText("[{")
        assertFalse(session.record(42,1000))
        assertTrue(42 in session.remaining())
        assertNull(start())
        assertEquals("[{",file.readText())
        file.writeText("[]")
        assertTrue(session.record(42,2000))
    }

    @Test fun changingNotificationPreferencesDoesNotLosePreparedCasualPlay() {
        seed()
        val history = OfflineProgressStore(File(folder.root, "history"))
        assertTrue(history.merge("Fixture", 14, emptySet()))
        val options = RaOptions()
        try {
            OfflineGame.clear()
            assertTrue(OfflineGame.prepare(sets(), history, queue(), "Fixture", hash, 1, 14, options, true))
            val play = OfflineGame.forLaunch("Fixture", options, false)!!
            val quiet = options.copy(soundVolume = 0, popUnlocks = false, popSeconds = 3)
            assertSame(play, OfflineGame.forLaunch("Fixture", quiet, false))
            for (blocked in listOf(quiet.copy(spectator = true), quiet.copy(achievements = false),
                quiet.copy(hardcore = true), quiet.copy(unofficial = true), quiet.copy(encore = true),
                quiet.copy(offlineBy = OfflineBy.Proxy))) {
                assertNull(OfflineGame.forLaunch("Fixture", blocked, false))
            }
            assertNull(OfflineGame.forLaunch("Other", quiet, false))
            assertNull(OfflineGame.forLaunch("Fixture", quiet, true))
            assertNull(OfflineGame.forLaunch("Fixture", null, false))
        } finally { OfflineGame.clear() }
    }

    @Test fun pausedGameOnlyShowsActivatedProfileAndFollowsPersistedUnlocks() = kotlinx.coroutines.runBlocking {
        seed()
        val history = OfflineProgressStore(File(folder.root, "history"))
        assertTrue(history.merge("Fixture", 14, emptySet()))
        val options = RaOptions()
        fun prepare(id: Long) = OfflineGame.prepare(sets(), history, queue(), "Fixture", hash, id, 14, options, true)
        try {
            OfflineGame.clear()
            assertTrue(prepare(1))
            assertNull(OfflineGame.active.value)
            val play = OfflineGame.forLaunch("Fixture", options, false)!!
            assertTrue(OfflineGame.activated(play))
            val first = OfflineGame.active.value!!
            assertSame(first, first.forProfile("fixture"))
            assertNull(first.forProfile(null))
            assertNull(OfflineGame.pauseDisplay(first, "Other"))
            assertEquals(0, JSONObject(OfflineGame.pauseDisplay(first, "Fixture")!!.first).getInt("unlocked"))
            assertTrue(prepare(2))
            OfflineGame.earned(play.generation, 42, "Fixture")
            val updated = kotlinx.coroutines.withTimeout(3000) { OfflineGame.active.first { it?.badge?.earned == 1 }!! }
            assertEquals(1, updated.badge.pending)
            assertEquals(1L, updated.badge.libraryId)
            assertEquals(2L, OfflineGame.badge.value!!.libraryId)
            assertNull(OfflineGame.pauseDisplay(first, "Fixture"))
            val row = OfflineGame.pauseDisplay(updated, "Fixture")!!
            assertEquals(1, JSONObject(row.first).getInt("unlocked"))
            assertEquals(1, RaAchievement.parseList(row.second).single { it.id == 42 }.unlocked)
            OfflineGame.gameEnded()
            assertNull(OfflineGame.active.value)
            assertNull(OfflineGame.pauseDisplay(updated, "Fixture"))
            assertEquals(2L, OfflineGame.badge.value!!.libraryId)
            val next = OfflineGame.forLaunch("Fixture", options, false)!!
            assertTrue(OfflineGame.activated(next))
            OfflineGame.gameEnded()
            assertNull(OfflineGame.active.value)
            assertNull(OfflineGame.badge.value)
            assertNull(OfflineGame.forLaunch("Fixture", options, false))
        } finally { OfflineGame.clear() }
    }
}
