package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.LateClose
import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.states.AutoInstall
import com.joeysretro.joey64.states.QuitStage
import com.joeysretro.joey64.states.StateFormat
import com.joeysretro.joey64.states.StateSlots
import com.joeysretro.joey64.states.StateWriter
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** Drive the watcher, the serial game worker and the library retry independently, with no sleeps. */
class LateSaveJoinTest {
    @get:Rule val tmp = TemporaryFolder()
    private val game = "first"
    private val name = "$game.srm"
    private val path = SrmSync.savePath(name)
    private fun bytes(n: Int) = ByteArray(FzSaves.SRM_SIZE) { n.toByte() }

    private class Prefs : SrmSync.Stamps {
        private val longs = mutableMapOf<String, Long>()
        private val texts = mutableMapOf<String, String?>()
        override fun get(key: String) = longs[key] ?: -1L
        override fun put(key: String, at: Long) { longs[key] = at }
        override fun text(key: String) = texts[key]
        override fun putText(key: String, value: String?) { texts[key] = value }
    }

    private class Killed : Error()

    private inner class Run(formatted: Boolean = false) {
        val work = tmp.newFolder()
        val local = File(work, name)
        val disk = DirSpace(tmp.newFolder())
        val picked: FileSpace = if (formatted) SaveFormatSpace(disk, SaveFormat.RetroArch,
            { RmgIndex(RmgNames(emptySequence()), emptyList()) }) else disk
        val stamps = Prefs()
        val writes = mutableListOf<Int>()
        var away = false
        var published: () -> Unit = {}
        private fun record() {
            writes += picked.openRead(path)!!.use { it.read() }
            published()
        }
        val folder = object : FileSpace by picked {
            override fun openRead(path: List<String>) = if (away) null else picked.openRead(path)
            override fun openWrite(path: List<String>) =
                if (away) throw IOException("offline") else picked.openWrite(path)
            override fun rename(path: List<String>, newName: String): Boolean {
                if (away || !picked.rename(path, newName)) return false
                if (newName == name) record()
                return true
            }
            override fun replace(part: List<String>, name: String, may: (ByteArray?) -> Boolean): Boolean? {
                if (away) return false
                return picked.replace(part, name, may).also { if (it == true && name == this@LateSaveJoinTest.name) record() }
            }
        }
        val users = GameFolderUsers()
        val watch = ArrayDeque<() -> Unit>()
        val io = ArrayDeque<() -> Unit>()
        var left = LateClose.CLOSING
        val key = Any()
        var pushes = 0
        var restart = false
        var success = false
        val late = LateClose({ left }, { watch.addLast(it) }, { io.addLast(it) },
            rest = { error("the test must release the core before draining") },
            failed = { what, e -> throw AssertionError(what, e) })

        init {
            assertTrue(users.openGame())
            save(1)
            assertTrue(push())
            assertEquals(listOf(1), writes)
            writes.clear()
        }
        fun save(n: Int) {
            local.writeBytes(bytes(n))
            assertTrue(local.setLastModified(1700000000000L + n * 2000L))
        }
        fun push() = SrmSync.pushFile(folder, work, name, stamps)
        fun library() = SrmSync.pushAllIn(folder, work, stamps)
        fun pull() {
            FileCopy.settleSwaps(disk, path.dropLast(1))
            (picked as? SaveFormatSpace)?.settle(game)
            SrmSync.pullFile(folder, work, name, stamps)
        }
        fun checkBoth(n: Int) {
            assertArrayEquals(bytes(n), local.readBytes())
            assertArrayEquals(bytes(n), picked.openRead(path)!!.use { it.readBytes() })
        }
        fun begin() = late.begin(key, false, { save(3) }, { pushes++; success = push() },
            {}, { fail("a pending switch owns the restart") })
        fun quit() {
            assertTrue(begin())
            assertTrue(late.took(key))
            assertFalse(begin())
            late.whenClosed { users.closeGame() }
            assertFalse(users.beginMove())
        }
        fun next() {
            assertTrue(users.openGame())
            late.claim()
            late.whenClosed { assertEquals(1, pushes); restart = true }
            assertFalse(restart)
        }
        fun drain(stuck: Boolean = false) {
            left = if (stuck) LateClose.STUCK else LateClose.CLOSED
            watch.removeFirst()()
            assertFalse(restart)
            assertFalse(users.beginMove())
            io.removeFirst()()
            assertEquals(1, pushes)
            assertTrue(watch.isEmpty() && io.isEmpty())
            assertFalse(begin())
        }
    }

    @Test fun quitOfflineThenRecoverAfterRestart() = with(Run()) {
        away = true
        quit()
        save(3)
        drain()
        assertFalse(success)
        assertArrayEquals(bytes(3), local.readBytes())
        assertTrue(writes.isEmpty())
        assertTrue(users.beginMove())
        users.endMove()
        away = false
        assertEquals(setOf(game), SrmSync.lastInStepIn(folder, work, stamps).keys)
        pull()
        assertTrue(library())
        assertEquals(listOf(3), writes)
        checkBoth(3)
    }

    @Test fun folderReturnsDuringCompileAndNextGameStartsImmediately() {
        for (stuck in listOf(false, true)) with(Run()) {
            away = true
            save(2)
            quit()
            next()
            away = false
            assertTrue(library())
            if (!stuck) save(3)
            drain(stuck)
            assertTrue(success && restart)
            assertFalse(users.beginMove())
            users.closeGame()
            assertTrue(users.beginMove())
            users.endMove()
            SrmSync.pullFile(folder, work, "second.srm", stamps)
            assertFalse(File(work, "second.srm").exists())
            assertTrue(library())
            pull()
            assertEquals(listOf(2, 3), writes)
            checkBoth(3)
        }
    }

    @Test fun appEndsAfterNativeCloseBeforeQueuedPush() = with(Run()) {
        quit()
        save(3)
        left = LateClose.CLOSED
        watch.removeFirst()()
        assertEquals(1, io.size)
        // Discard the process queue. The next library sees only files and preferences.
        io.clear()
        assertTrue(library())
        pull()
        assertEquals(listOf(3), writes)
        checkBoth(3)
    }

    @Test fun retryAfterRenameWithNoNewerWorkDoesNotPublishTwice() = with(Run()) {
        quit()
        save(3)
        published = { throw Killed() }
        assertThrows(Killed::class.java) { drain() }
        published = {}
        pull()
        assertTrue(library())
        assertEquals(listOf(3), writes)
        checkBoth(3)
    }

    @Test fun finalFlushDuringLibraryRenameIsRetriedByClose() = with(Run()) {
        save(2)
        quit()
        published = { save(3) }
        assertFalse(library())
        published = {}
        drain()
        assertTrue(success)
        pull()
        assertEquals(listOf(2, 3), writes)
        checkBoth(3)
    }

    @Test fun autoHistoryResumesAfterInstallBeforeStageClear() = autoHistory("same", listOf(2, 3), listOf(3, 2, 1))

    /** The same card under another id: the one already in isn't put in twice, which pushed the oldest kept one out. */
    @Test fun aQuitSaveAlreadyInIsNotPutInAgainWhenTheFolderIsPickedAgain() = autoHistory("remounted", listOf(2, 3), listOf(3, 2, 1))

    /** A journal that is whole, but the folder picked since has another Auto: nothing there is touched for it, and the save goes in. */
    @Test fun aQuitSaveThatWentInAnotherFolderGoesInTheNewOneToo() {
        val stage = tmp.newFolder()
        val auto = StateSlots.fileName(game, StateSlots.auto(1))
        val second = StateSlots.fileName(game, StateSlots.auto(2))
        fun auto(space: FileSpace, n: String) = StateFormat.unwrap(File((space as DirSpace).root, "${DataKind.States.dir}/$n").readBytes())!!.single().toInt()
        val a = DirSpace(tmp.newFolder()); val b = DirSpace(tmp.newFolder())
        val data = StateFormat.wrap(byteArrayOf(2))
        StateWriter.write(a, "$auto.new", data)
        assertTrue(AutoInstall(a, game, stage, "a").install(3, data))
        StateWriter.write(b, auto, StateFormat.wrap(byteArrayOf(7)))
        val again = AutoInstall(b, game, stage, "b")
        assertEquals(false, again.recover(3, data))
        assertEquals(7, auto(b, auto))
        StateWriter.write(b, "$auto.new", data)
        assertTrue(again.install(3, data))
        assertEquals(listOf(2, 7), listOf(auto(b, auto), auto(b, second)))
    }

    private fun autoHistory(reopenedAs: String, expectedInstalls: List<Int>, expectedSlots: List<Int>) {
        val picked = DirSpace(tmp.newFolder())
        val dir = File(tmp.newFolder(), game)
        val older = File(tmp.newFolder(), game)
        fun slot(n: Int) = listOf(DataKind.States.dir, StateSlots.fileName(game, StateSlots.auto(n)))
        StateWriter.write(picked, slot(1).last(), StateFormat.wrap(byteArrayOf(1)))
        // Two quits without the picked folder. The next process walks the durable stages oldest first.
        for (n in 2..3) assertTrue(QuitStage.replace(dir, older, 3) {
            QuitStage.write(it, byteArrayOf(n.toByte()), null, null, n.toLong(), 3)
        })
        val installed = mutableListOf<Int>()
        fun commit(stop: Boolean) {
            for ((stage, item) in QuitStage.all(dir, older).asReversed()) {
                val auto = AutoInstall(picked, game, stage, if (stop) "same" else reopenedAs)
                val data = StateFormat.wrap(item.mem())
                if (!checkNotNull(auto.recover(item.keep, data))) {
                    StateWriter.write(picked, slot(1).last() + ".new", data)
                    assertTrue(auto.install(item.keep, data))
                    installed.add(item.mem().first().toInt())
                    if (stop) return
                }
                QuitStage.clear(stage)
            }
        }
        commit(true)
        assertEquals(2, QuitStage.all(dir, older).size)
        commit(false)
        assertTrue(QuitStage.all(dir, older).isEmpty())
        assertEquals(expectedInstalls, installed)
        fun read(file: File) = StateFormat.unwrap(file.readBytes())!!.single().toInt()
        val states = File(picked.root, DataKind.States.dir)
        assertEquals(expectedSlots, (1..3).map { read(File(states, slot(it).last())) })
        assertEquals(expectedSlots.sorted(), states.listFiles()!!.map(::read).sorted())
    }

    @Test fun aSaveMadeWhileAnInterruptedPushWentInGoesOverIt() {
        for (formatted in listOf(false, true)) with(Run(formatted)) {
            away = true
            save(2)
            quit()
            next()
            away = false
            // The provider has accepted 2. The native thread saves 3 before the JVM records 2.
            published = { save(3); throw Killed() }
            assertThrows(Killed::class.java) { library() }
            published = {}
            assertArrayEquals(bytes(3), local.readBytes())
            assertEquals(listOf(2), writes)
            pull()
            checkBoth(3)
            assertEquals(listOf(2, 3), writes)
            assertTrue(picked.list(listOf(DataKind.Backups.dir)).isEmpty())
        }
    }

    @Test fun aPushWhoseReadBackWasLostIsStillThisDevicesOwn() = with(Run()) {
        save(2)
        quit()
        next()
        published = { away = true }
        assertFalse(library())
        published = {}
        save(3)
        away = false
        drain()
        assertTrue(restart && success)
        assertArrayEquals(bytes(3), local.readBytes())
        pull()
        checkBoth(3)
        assertEquals(listOf(2, 3), writes)
        assertTrue(picked.list(listOf(DataKind.Backups.dir)).isEmpty())
    }

    /** The push of 2 ended before it was recorded, and [then] happened to the folder. */
    private fun Run.unrecorded(then: () -> Unit) {
        save(2)
        published = { throw Killed() }
        assertThrows(Killed::class.java) { push() }
        published = {}
        then()
    }

    @Test fun anotherDevicesSaveAfterAnUnrecordedPushStays() = with(Run()) {
        unrecorded { picked.openWrite(path).use { it.write(bytes(4)) } }
        save(3)
        pull()
        checkBoth(4)
        val backups = listOf(DataKind.Backups.dir)
        val saved = picked.list(backups).single { it.name.endsWith(".srm") }
        assertArrayEquals(bytes(3), picked.openRead(backups + saved.name)!!.use { it.readBytes() })
    }

    @Test fun anUnrecordedPushIsKnownWhenTheFolderIsPickedAgain() = with(Run()) {
        unrecorded { save(3) }
        val step = SrmSync.lastInStepIn(folder, work, stamps).getValue(game)
        val fresh = Prefs()
        fresh.put(game, step.at); fresh.put("$game|size", step.size); fresh.put("$game|mod", step.modified); fresh.putText("$game|sha", step.sha)
        assertTrue(SrmSync.pushAllIn(folder, work, fresh))
        checkBoth(3)
        assertTrue(picked.list(listOf(DataKind.Backups.dir)).isEmpty())
    }

    @Test fun theFirstPushOfAGameEndedBeforeItWasRecorded() = with(Run()) {
        val first = Prefs()
        picked.delete(path)
        save(2)
        published = { save(3); throw Killed() }
        assertThrows(Killed::class.java) { SrmSync.pushFile(folder, work, name, first) }
        published = {}
        SrmSync.pullFile(folder, work, name, first)
        checkBoth(3)
        assertNull(first.text("$game|sent"))
    }

    @Test fun librarySeesFinalBytesBeforeCloseWorkerOnlyOnePublication() = with(Run()) {
        quit()
        next()
        save(3)
        assertTrue(library())
        drain()
        assertTrue(success && restart)
        assertEquals(listOf(3), writes)
        checkBoth(3)
    }

    @Test fun anotherDeviceReallyDidChangeTheFolderWhileAway() = with(Run()) {
        away = true
        quit()
        save(3)
        drain()
        assertFalse(success)
        picked.openWrite(path).use { it.write(bytes(4)) }
        away = false
        assertTrue(SrmSync.lastInStepIn(folder, work, stamps).isEmpty())
        // Re-picking the changed folder carries no stamps across.
        SrmSync.pullFile(folder, work, name, Prefs())
        checkBoth(4)
        val backups = listOf(DataKind.Backups.dir)
        val saved = picked.list(backups).single { it.name.endsWith(".srm") }
        assertArrayEquals(bytes(3), picked.openRead(backups + saved.name)!!.use { it.readBytes() })
    }

    // Ordering control. With the library retry behind the close there is no intermediate publication.
    @Test fun deferredLibraryRetrySurvivesLostReadBackOfFinalSave() = with(Run()) {
        save(2)
        quit()
        var retried = false
        late.whenClosed {
            published = {}
            away = false
            retried = library()
        }
        next()
        published = { away = true }
        save(3)
        drain()
        assertFalse(success)
        assertTrue(retried && restart)
        pull()
        assertEquals(listOf(3), writes)
        checkBoth(3)
    }

    /** The unrecorded push again, with every pattern of failed looks in the first ten the next start makes: 3 is never lost. */
    @Test fun anyFailedLooksAfterAnUnrecordedPush() {
        val wrong = mutableListOf<String>()
        for (first in listOf(false, true)) for (mask in 0 until 1024) with(Run()) {
            val st = if (first) Prefs() else stamps
            if (first) picked.delete(path)
            save(2)
            published = { save(3); throw Killed() }
            assertThrows(Killed::class.java) { SrmSync.pushFile(folder, work, name, st) }
            published = {}
            var looks = 0
            fun fails(p: List<String>) = p == path && (mask shr looks++) and 1 == 1
            val flaky = object : FileSpace by picked {
                override fun openRead(path: List<String>) = if (fails(path)) null else picked.openRead(path)
                override fun exists(path: List<String>) = !fails(path) && picked.exists(path)
                override fun entry(path: List<String>) = if (fails(path)) null else picked.entry(path)
            }
            SrmSync.pullFile(flaky, work, name, st)
            SrmSync.pullFile(picked, work, name, st)
            if (local.readBytes()[0].toInt() != 3 || picked.openRead(path)!!.use { it.read() } != 3)
                wrong += "$first/${mask.toString(2)}"
        }
        assertTrue("${wrong.size}: ${wrong.take(12)}", wrong.isEmpty())
    }

    /** The first push landed unseen, then many more fail at the rename while the folder can't be looked at: the newest still wins. */
    @Test fun manyFailedPushesAfterAnUnrecordedOne() = with(Run()) {
        for (times in listOf(8, 230)) {
            val st = Prefs()
            picked.delete(path)
            fun saveNo(n: Int) { local.writeBytes(ByteArray(FzSaves.SRM_SIZE) { (if (it % 2 == 0) n else n shr 8).toByte() }); local.setLastModified(1700000000000L + n * 2000L) }
            saveNo(2)
            published = { saveNo(3); throw Killed() }
            assertThrows(Killed::class.java) { SrmSync.pushFile(folder, work, name, st) }
            published = {}
            val blind = object : FileSpace by picked {
                override fun openRead(path: List<String>) = if (path == this@with.path()) null else picked.openRead(path)
                override fun exists(path: List<String>) = path != this@with.path() && picked.exists(path)
                override fun entry(path: List<String>) = if (path == this@with.path()) null else picked.entry(path)
                override fun knownAbsent(path: List<String>) = false
                override fun rename(path: List<String>, newName: String) = newName != name && picked.rename(path, newName)
                override fun replace(part: List<String>, name: String, may: (ByteArray?) -> Boolean): Boolean? = if (may(null)) false else false
            }
            for (n in 3 until 3 + times) { saveNo(n); assertFalse(SrmSync.pushFile(blind, work, name, st)) }
            val newest = local.readBytes()
            SrmSync.pullFile(picked, work, name, st)
            assertArrayEquals(newest, local.readBytes())
            assertArrayEquals(newest, picked.openRead(path)!!.use { it.readBytes() })
        }
    }
    private fun Run.path() = this@LateSaveJoinTest.path

    // The interrupted publication is real, but the provider cannot open it on either first check.
    @Test fun folderAnswersOnlyAfterBothSentChecks() = with(Run()) {
        save(2)
        quit()
        published = { save(3); throw Killed() }
        assertThrows(Killed::class.java) { library() }
        published = {}
        var attempts = 0
        val blink = object : FileSpace by folder {
            override fun openRead(path: List<String>) =
                if (path == SrmSync.savePath(name) && ++attempts <= 2) null else folder.openRead(path)
        }
        FileCopy.settleSwaps(disk, path.dropLast(1))
        SrmSync.pullFile(blink, work, name, stamps)
        assertTrue(attempts >= 2)
        pull()
        checkBoth(3)
    }

}
