package com.joeysretro.joey64.launcher.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/** The picked data folder's copies of a game's saves: save RAM and a 64DD disk save (2026-11-07). */
class SrmSyncTest {
    private fun diskAtPublish(fault: String, unknown: Boolean) {
        val work = tmp.newFolder()
        val folder = DirSpace(tmp.newFolder())
        val local = File(work, name).apply { writeBytes(disk) }
        val remote = File(folder.root, "saves/$name")
        val st = MapStamps()
        assertTrue(SrmSync.pushFile(folder, work, name, st))
        val before = st.m.toMap()
        val texts = st.texts.toMap()
        val mine = disk.copyOf().apply { this[0] = 71 }
        local.writeBytes(mine)
        assertTrue(local.setLastModified(st.get(name) + 5000))
        val competing = if (fault == "prefix" || fault == "onClose") disk + 44.toByte()
            else disk.copyOf().apply { this[lastIndex] = 33 }
        var published = false
        var seen = 0
        var closed = 0
        val target = SrmSync.savePath(name)
        val view = object : FileSpace by folder {
            private var cached: SpaceEntry? = null
            override fun invalidateListing(dir: List<String>) {
                assertEquals(target.dropLast(1), dir)
                cached = null
            }
            override fun entry(path: List<String>): SpaceEntry? {
                if (path == target && fault == "onClose") {
                    return cached ?: folder.entry(path)?.also { cached = it }
                }
                return folder.entry(path)?.let { if (path == target && unknown) it.copy(size = 0L) else it }
            }
            override fun openFd(path: List<String>, mode: String): android.os.ParcelFileDescriptor? {
                assertEquals("r", mode)
                return null
            }
            override fun rename(path: List<String>, newName: String): Boolean {
                if (path == target || newName == name) published = true
                return folder.rename(path, newName)
            }
            override fun openRead(path: List<String>): java.io.InputStream? {
                if (path != target || ++seen != 2) return folder.openRead(path)
                assertTrue(File(remote.path + FileCopy.PART_SUFFIX).isFile)
                val at = remote.lastModified()
                if (fault != "onClose") remote.writeBytes(competing)
                assertTrue(remote.setLastModified(at))
                if (fault == "null") return null
                return object : java.io.FilterInputStream(remote.inputStream()) {
                    var left = if (fault == "prefix" || fault == "onClose") disk.size else 65536
                    override fun read(b: ByteArray) = read(b, 0, b.size)
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (left == 0) {
                            if (fault == "throw") throw java.io.IOException("provider failed")
                            return -1
                        }
                        return super.read(b, off, minOf(left, len)).also { left -= it }
                    }
                    override fun close() {
                        closed++
                        super.close()
                        if (fault == "onClose") remote.writeBytes(competing)
                    }
                }
            }
        }
        assertFalse(SrmSync.pushFile(view, work, name, st))
        assertEquals(2, seen)
        assertEquals(if (fault == "null") 0 else 1, closed)
        assertFalse(published)
        assertEquals(before, st.m)
        assertEquals(texts, st.texts)
        assertArrayEquals(mine, local.readBytes())
        assertArrayEquals(competing, remote.readBytes())
        assertEquals(listOf(name), remote.parentFile!!.list()!!.toList())
        SrmSync.pullFile(folder, work, name, st)
        assertArrayEquals(competing, local.readBytes())
        assertArrayEquals(competing, remote.readBytes())
        val zip = File(folder.root, "backups").listFiles { x -> x.name.endsWith(".disk_save.zip") }!!.single()
        java.util.zip.ZipFile(zip).use { z ->
            z.getInputStream(z.getEntry(name)).use { assertArrayEquals(mine, it.readBytes()) }
        }
    }

    @Test fun knownDiskShortAtPublish() = diskAtPublish("short", false)
    @Test fun unknownDiskShortAtPublish() = diskAtPublish("short", true)
    @Test fun unknownDiskThrowsAtPublish() = diskAtPublish("throw", true)
    @Test fun unknownDiskRefusedAtPublish() = diskAtPublish("null", true)
    @Test fun unknownDiskPrefixAtPublish() = diskAtPublish("prefix", true)
    @Test fun diskGrowsWhenComparisonCloses() = diskAtPublish("onClose", false)
    @Test fun knownDiskGrowsBetweenStatAndOpen() = diskAtPublish("prefix", false)

    @Test fun opaqueOversizedDiskIsNeverPublished() {
        val space = DirSpace(tmp.newFolder())
        val work = tmp.newFolder()
        val st = MapStamps()
        val max = 80L shl 20
        var count = 0L
        var closed = false
        val provider = object : FileSpace by space {
            override fun entry(path: List<String>) = null
            override fun openRead(path: List<String>) = object : java.io.InputStream() {
                override fun read(): Int = error("bulk read expected")
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (count >= max + 65536) return -1
                    count += len
                    return len
                }
                override fun close() { closed = true }
            }
        }
        SrmSync.pullFile(provider, work, name, st)
        assertTrue(closed)
        assertEquals(max + 1, count)
        assertTrue(work.list()!!.isEmpty())
        assertEquals(-1L, st.get(name))
    }

    @Test fun diskEditWithSameLocalTimestampIsPublished() {
        val space = DirSpace(tmp.newFolder())
        val work = tmp.newFolder()
        val st = MapStamps()
        val local = File(work, name).apply { writeBytes(disk) }
        assertTrue(SrmSync.pushFile(space, work, name, st))
        val at = local.lastModified()
        val changed = disk.copyOf().apply { this[lastIndex] = (last() + 1).toByte() }
        local.writeBytes(changed)
        assertTrue(local.setLastModified(at))
        assertTrue(SrmSync.pushFile(space, work, name, st))
        assertArrayEquals(changed, File(space.root, "saves/$name").readBytes())
    }

    @Test fun diskEditWithSameFolderTimestampIsPulled() {
        val space = DirSpace(tmp.newFolder())
        val work = tmp.newFolder()
        val st = MapStamps()
        val local = File(work, name).apply { writeBytes(disk) }
        assertTrue(SrmSync.pushFile(space, work, name, st))
        val remote = File(space.root, "saves/$name")
        val at = remote.lastModified()
        val changed = disk.copyOf().apply { this[lastIndex] = (last() + 1).toByte() }
        remote.writeBytes(changed)
        assertTrue(remote.setLastModified(at))
        SrmSync.pullFile(space, work, name, st)
        assertArrayEquals(changed, local.readBytes())
    }

    @Test fun shortPositiveReadsAreStillComplete() {
        val work = tmp.newFolder()
        val folder = DirSpace(tmp.newFolder())
        val bytes = Random(19).nextBytes(65539)
        val local = File(work, "Sample.srm")
        val remote = File(folder.root, "saves/Sample.srm")
        remote.parentFile!!.mkdirs()
        remote.writeBytes(bytes)
        val fragmented = object : FileSpace by folder {
            override fun openRead(path: List<String>) = object : java.io.ByteArrayInputStream(bytes) {
                override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, minOf(len, 37))
            }
        }
        SrmSync.pullFile(fragmented, work, local.name, MapStamps())
        assertArrayEquals(bytes, local.readBytes())
        assertTrue(SrmSync.pushFile(fragmented, work, local.name, MapStamps()))
    }

    private fun stalledProvider(compare: Boolean) {
        val work = tmp.newFolder()
        val folder = DirSpace(tmp.newFolder())
        val local = File(work, "Sample.srm")
        val remote = File(folder.root, "saves/Sample.srm")
        remote.parentFile!!.mkdirs()
        remote.writeText("newer")
        val st = MapStamps()
        if (compare) local.writeText("newer") else {
            local.writeText("older")
            st.put("Sample", local.lastModified())
        }
        val before = st.m.toMap()
        var calls = 0
        var closed = false
        val stalled = object : FileSpace by folder {
            override fun openRead(path: List<String>) = object : java.io.ByteArrayInputStream(remote.readBytes()) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (++calls == 1) return super.read(b, off, 2)
                    if (calls > 5) throw java.io.IOException("test loop cutoff")
                    return 0
                }
                override fun close() { closed = true; super.close() }
            }
        }
        if (compare) assertFalse(SrmSync.pushFile(stalled, work, local.name, st))
        else SrmSync.pullFile(stalled, work, local.name, st)
        assertEquals(2, calls)
        assertTrue(closed)
        assertEquals(before, st.m)
        assertEquals(if (compare) "newer" else "older", local.readText())
        assertEquals("newer", remote.readText())
        assertEquals(listOf(local.name), work.list()!!.toList())
        if (compare) assertTrue(SrmSync.pushFile(folder, work, local.name, st))
        else SrmSync.pullFile(folder, work, local.name, st)
        assertEquals("newer", local.readText())
        assertEquals(local.lastModified(), st.get("Sample"))
    }

    @Test fun stalledComparisonStopsAndRetries() = stalledProvider(true)
    @Test fun stalledPullStopsAndRetries() = stalledProvider(false)

    @Test fun localRewriteDuringPublicationIsStillPendingAtSameTimeAndSize() {
        val work = tmp.newFolder()
        val local = File(work, "Sample.srm").apply { writeText("first") }
        val at = local.lastModified()
        val folder = DirSpace(tmp.newFolder())
        val st = MapStamps()
        val race = object : FileSpace by folder {
            override fun rename(path: List<String>, newName: String): Boolean {
                val done = folder.rename(path, newName)
                if (done && newName == local.name) {
                    local.writeText("later")
                    assertTrue(local.setLastModified(at))
                }
                return done
            }
        }
        assertFalse(SrmSync.pushFile(race, work, local.name, st))
        assertTrue(SrmSync.pushFile(folder, work, local.name, st))
        assertEquals("later", File(folder.root, "saves/Sample.srm").readText())
    }

    @get:Rule val tmp = TemporaryFolder()

    private class MapStamps : SrmSync.Stamps {
        val m = HashMap<String, Long>()
        override fun get(key: String) = m[key] ?: -1L
        override fun put(key: String, at: Long) { m[key] = at }
        val texts = HashMap<String, String?>()
        override fun text(key: String) = texts[key]
        override fun putText(key: String, value: String?) { texts[key] = value }
    }

    /** A folder whose reads can be turned off, as a picked folder Android can't read at a start. */
    private class Blinkable(val d: DirSpace) : FileSpace by d {
        var unreadable = false
        override fun openRead(path: List<String>) = if (unreadable) null else d.openRead(path)
    }

    private val name = "SimCity 64 (Japan).ndd.disk_save"
    // Big enough to need streaming in pieces; a real disk save is 64.9 MB.
    private val disk = Random(7).nextBytes(5 * 1024 * 1024 + 123)

    @Test fun aRetiredOldNameIsGoneFromTheFolderAndNeverPulledBack() {
        val picked = tmp.newFolder("picked"); val work = tmp.newFolder("work")
        File(picked, "saves").mkdirs()
        File(picked, "saves/PokemonStadium.gb.sav").writeText("OLD PROGRESS")
        SrmSync.retireIn(DirSpace(picked), "PokemonStadium.gb.sav")
        assertFalse(File(picked, "saves/PokemonStadium.gb.sav").exists())
        SrmSync.pullFile(DirSpace(picked), work, "PokemonStadium.gb.sav", MapStamps())
        assertFalse(File(work, "PokemonStadium.gb.sav").exists())
    }

    @Test fun aCutOffReplacesOldCopyIsPutBackAndPulled() {
        val picked = tmp.newFolder("picked"); val work = tmp.newFolder("work")
        File(picked, "saves/transferpak").mkdirs()
        File(picked, "saves/transferpak/Pokemon Blue.srm.joey64-old").writeText("BLUE")
        SrmSync.pullFile(DirSpace(picked), work, "transferpak/Pokemon Blue.srm", MapStamps())
        assertEquals("BLUE", File(work, "transferpak/Pokemon Blue.srm").readText())
        assertEquals("BLUE", File(picked, "saves/transferpak/Pokemon Blue.srm").readText())
        assertFalse(File(picked, "saves/transferpak/Pokemon Blue.srm.joey64-old").exists())
    }

    @Test fun shortOrEmptyFolderReadKeepsTheLastWholeWorkingCopyAndStamp() {
        val real = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val remote = File(real.root,"saves/$name").apply { parentFile!!.mkdirs(); writeText("safe") }
        SrmSync.pullFile(real,work,name,st)
        val before = st.m.toMap()
        val local = File(work,name)
        remote.writeText("whole remote save")
        for (bytes in listOf("short","")) {
            val partial = object : FileSpace by real {
                override fun openRead(path: List<String>) = bytes.byteInputStream()
                override fun entry(path: List<String>) = real.entry(path)?.copy(modified = 0)
            }
            SrmSync.pullFile(partial,work,name,st)
            assertEquals("safe",local.readText())
            assertEquals(before,st.m)
            assertEquals(listOf(name),work.list()!!.toList())
        }
        SrmSync.pullFile(real,work,name,st)
        assertEquals("whole remote save",local.readText())
    }

    @Test fun unknownSizeCannotShrinkAWorkingSaveOrCreateAnEmptyOne() {
        val name = "Mario.srm"
        val real = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val remote = File(real.root,"saves/$name").apply { parentFile!!.mkdirs(); writeText("") }
        val unknown = object : FileSpace by real {
            override fun entry(path: List<String>) = null
        }
        val whole = ByteArray(296960) { 1 }
        val local = File(work,name)
        SrmSync.pullFile(unknown,work,name,st)
        assertFalse(local.exists())
        // Without a size, only a length a save can have (SaveCheck).
        remote.writeText("cut")
        SrmSync.pullFile(unknown,work,name,st)
        assertFalse(local.exists())
        remote.writeBytes(whole)
        SrmSync.pullFile(unknown,work,name,st)
        assertArrayEquals(whole,local.readBytes())
        // Nor does the working save go for a shorter one no save can be, whatever the folder says its size is.
        remote.writeText("cut")
        for (space in listOf(unknown, real)) {
            SrmSync.pullFile(space,work,name,st)
            assertArrayEquals(whole,local.readBytes())
        }
    }

    @Test fun failedSavePublishCannotDeleteAnExistingDestination() {
        val real = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val destination = File(work,name).apply { mkdirs() }
        File(real.root,"saves/$name").apply { parentFile!!.mkdirs(); writeText("remote") }
        val st = MapStamps()
        SrmSync.pullFile(real,work,name,st)
        assertTrue(destination.isDirectory)
        assertEquals(-1L,st.get(name))
        assertEquals(listOf(name),work.list()!!.toList())
    }

    @Test fun aWorkingSaveWrittenDuringPullWins() {
        val real = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val local = File(work,name)
        val remote = File(real.root,"saves/$name").apply { parentFile!!.mkdirs(); writeText("old") }
        SrmSync.pullFile(real,work,name,st)
        val before = st.m.toMap()
        remote.writeText("new remote")
        val racing = object : FileSpace by real {
            override fun openRead(path: List<String>) = real.openRead(path).also { local.writeText("local progress") }
        }
        SrmSync.pullFile(racing,work,name,st)
        assertEquals("local progress",local.readText())
        assertEquals(before,st.m)
        assertEquals(listOf(name),work.list()!!.toList())
    }

    @Test fun failedReadCannotLeaveAPartialSaveBehind() {
        val real = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val broken = object : FileSpace by real {
            override fun openRead(path: List<String>) = object : java.io.InputStream() {
                var first = true
                override fun read(): Int {
                    if (!first) throw java.io.IOException("disconnected")
                    first = false
                    return 1
                }
            }
        }
        SrmSync.pullFile(broken,work,name,MapStamps())
        assertTrue(work.list()!!.isEmpty())
    }

    @Test fun aPulledCopyKeepsTheFolderCopysTime() {
        val picked = tmp.newFolder("picked"); val work = tmp.newFolder("work")
        File(picked, "saves").mkdirs()
        val f = File(picked, "saves/Pokemon Red.srm").apply { writeText("RED") }
        val at = 1_700_000_000_000L
        f.setLastModified(at)
        SrmSync.pullFile(DirSpace(picked), work, "Pokemon Red.srm", MapStamps())
        assertEquals(at, File(work, "Pokemon Red.srm").lastModified())
    }

    @Test fun aTransferPakCopyGoesOutAndComesBackInItsFolder() {
        val picked = tmp.newFolder("picked"); val work = tmp.newFolder("work")
        val n = "transferpak/Pokemon Blue.srm"
        File(work, "transferpak").mkdirs(); File(work, n).writeText("BLUE")
        val st = MapStamps()
        SrmSync.pushFile(DirSpace(picked), work, n, st)
        assertEquals("BLUE", File(picked, "saves/$n").readText())
        File(work, n).delete()
        val work2 = tmp.newFolder("work2")
        SrmSync.pullFile(DirSpace(picked), work2, n, MapStamps())
        assertEquals("BLUE", File(work2, n).readText())
    }

    @Test fun namesCoverSaveRamAndDiskSaves() {
        assertEquals(listOf("A.srm", "A.ndd.disk_save", "A.d64.disk_save"), SrmSync.names("A"))
    }

    @Test fun diskSaveGoesOutAndComesBack() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        File(work, name).writeBytes(disk)
        SrmSync.pushFile(space, work, name, st)
        assertArrayEquals(disk, File(space.root, "saves/$name").readBytes())
        assertEquals(File(work, name).lastModified(), st.get(name))

        // Another device: nothing local yet, so the folder's copy comes in.
        val work2 = tmp.newFolder("work2")
        val st2 = MapStamps()
        SrmSync.pullFile(space, work2, name, st2)
        assertArrayEquals(disk, File(work2, name).readBytes())
        assertFalse(File(work2, "$name.part").exists())
        assertTrue(st2.get(name) > 0)
    }

    @Test fun unchangedIsNotPushedAgain() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        File(work, name).writeBytes(disk)
        SrmSync.pushFile(space, work, name, st)
        File(space.root, "saves/$name").writeBytes(byteArrayOf(1, 2, 3)) // changed in the folder only
        SrmSync.pushFile(space, work, name, st)
        assertArrayEquals(byteArrayOf(1, 2, 3), File(space.root, "saves/$name").readBytes())
    }

    @Test fun newerWorkingCopyWinsOverPull() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val f = File(work, name)
        f.writeBytes(disk)
        SrmSync.pushFile(space, work, name, st)
        // The game wrote to the disk and Joey64 closed before the push.
        val newer = disk.copyOf().also { it[100] = (it[100] + 1).toByte() }
        f.writeBytes(newer)
        f.setLastModified(f.lastModified() + 5000)
        SrmSync.pullFile(space, work, name, st)
        assertArrayEquals(newer, f.readBytes())
        assertArrayEquals(newer, File(space.root, "saves/$name").readBytes())
    }

    @Test fun unchangedFolderCopyIsNotPulledAgain() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val f = File(work, name)
        f.writeBytes(disk)
        f.setLastModified(f.lastModified() - 60_000) // a copy would give it a new time
        SrmSync.pushFile(space, work, name, st)
        val at = f.lastModified()
        SrmSync.pullFile(space, work, name, st)
        assertEquals(at, f.lastModified())
        // Changed in the folder (another device): it comes in.
        val other = disk.copyOf().also { it[5] = (it[5] + 1).toByte() }
        File(space.root, "saves/$name").apply { writeBytes(other); setLastModified(lastModified() + 5000) }
        SrmSync.pullFile(space, work, name, st)
        assertArrayEquals(other, f.readBytes())
        // And then it's in step again.
        val at2 = f.lastModified()
        f.setLastModified(at2); SrmSync.pullFile(space, work, name, st)
        assertEquals(at2, f.lastModified())
    }

    /** Code audit 4, B-H1: a game started while the folder couldn't be read; its blank save never goes over the real one. */
    @Test fun neverPulledWorkingCopyDoesNotReplaceTheFolderCopy() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val real = byteArrayOf(1, 2, 3, 4)
        File(space.root, "saves").mkdirs(); File(space.root, "saves/Game.srm").writeBytes(real)
        val blank = File(work, "Game.srm").apply { writeBytes(byteArrayOf(0, 0, 0, 0)) }
        SrmSync.pushFile(space, work, "Game.srm", st)
        assertArrayEquals(real, File(space.root, "saves/Game.srm").readBytes())
        val kept = File(space.root, "backups").listFiles { f -> f.name.startsWith("Game ") && f.name.endsWith(".srm") }.orEmpty()
        assertEquals(1, kept.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), kept[0].readBytes())
        // Pushed again unchanged: no second copy.
        SrmSync.pushFile(space, work, "Game.srm", st)
        assertEquals(1, File(space.root, "backups").listFiles { f -> f.name.endsWith(".srm") }.orEmpty().size)
        // The game saves on (every push sees a new copy): still one backup, holding the newest (the peer's review of B-H1).
        for (i in 1..3) {
            blank.writeBytes(byteArrayOf(0, 0, 0, i.toByte())); blank.setLastModified(blank.lastModified() + 2000L * i)
            SrmSync.pushFile(space, work, "Game.srm", st)
        }
        val one = File(space.root, "backups").listFiles { f -> f.name.endsWith(".srm") }.orEmpty()
        assertEquals(1, one.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 3), one[0].readBytes())
        assertArrayEquals(real, File(space.root, "saves/Game.srm").readBytes())
        // A start whose pull finds nothing to read keeps its own backup: the one before stays.
        val blind = Blinkable(space).apply { unreadable = true }
        SrmSync.pullFile(blind, work, "Game.srm", st)
        blank.writeBytes(byteArrayOf(0, 0, 9, 9)); blank.setLastModified(blank.lastModified() + 10_000L)
        SrmSync.pushFile(space, work, "Game.srm", st)
        assertEquals(2, File(space.root, "backups").listFiles { f -> f.name.endsWith(".srm") }.orEmpty().size)
        // The next start brings the real save back, and then it's in step.
        SrmSync.pullFile(space, work, "Game.srm", st)
        assertArrayEquals(real, blank.readBytes())
        assertTrue(st.get("Game") > 0)
    }

    private fun missingKeepAside(mode: String) {
        val real = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val local = File(work,"Game.srm").apply { writeText("mine") }
        val remote = File(real.root,"saves/Game.srm").apply { parentFile!!.mkdirs(); writeText("peer") }
        SrmSync.pushFile(real,work,local.name,st)
        val backup = File(real.root,"backups").listFiles()!!.single { it.extension == "srm" }
        when (mode) {
            "changed" -> {
                val at = local.lastModified()
                local.writeText("more")
                assertTrue(local.setLastModified(at))
            }
            "damaged" -> backup.writeText("bad")
            else -> assertTrue(backup.delete())
        }
        val provider = object : FileSpace by real {
            override fun openWrite(path: List<String>): java.io.OutputStream {
                if (mode == "denied" && path.first() == "backups") throw java.io.IOException("denied")
                return real.openWrite(path)
            }
        }
        val progress = local.readText()
        SrmSync.pullFile(provider,work,local.name,st)
        assertEquals("peer",remote.readText())
        if (mode == "denied") {
            assertEquals(progress,local.readText())
            assertEquals(-1L,st.get("Game"))
        } else {
            assertEquals("peer",local.readText())
            assertTrue(backup.parentFile!!.listFiles()!!.any { it.extension == "srm" && it.readText() == progress })
        }
    }

    @Test fun recoveringAnOldSwapMustProtectUnsyncedLocalProgress() {
        val real = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val local = File(work,"Game.srm").apply { writeText("mine") }
        File(real.root,"saves/Game.srm" + FileCopy.OLD_SUFFIX).apply { parentFile!!.mkdirs(); writeText("peer") }
        SrmSync.pullFile(real,work,local.name,MapStamps())
        assertEquals("peer",local.readText())
        val backup = File(real.root,"backups").listFiles()!!.single { it.extension == "srm" }
        assertEquals("mine",backup.readText())
    }

    @Test fun removedKeepAsideMustBeRecreatedBeforePull() = missingKeepAside("removed")
    @Test fun damagedKeepAsideMustBeRecreatedBeforePull() = missingKeepAside("damaged")
    @Test fun sameTimeProgressAfterKeepAsideIsNotLost() = missingKeepAside("changed")
    @Test fun refusedReplacementKeepsLocalProgress() = missingKeepAside("denied")

    @Test fun neverPulledButSameBytesIsJustInStep() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        File(space.root, "saves").mkdirs(); File(space.root, "saves/Game.srm").writeBytes(byteArrayOf(5, 6))
        File(work, "Game.srm").writeBytes(byteArrayOf(5, 6))
        SrmSync.pushFile(space, work, "Game.srm", st)
        assertEquals(File(work, "Game.srm").lastModified(), st.get("Game"))
        assertFalse(File(space.root, "backups").exists())
    }

    private fun competingSave(mode: String) {
        val real = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val local = File(work,"Game.srm").apply { writeText("base") }
        val remote = File(real.root,"saves/Game.srm")
        if (mode != "arrival") SrmSync.pushFile(real,work,local.name,st)
        val at = remote.lastModified()
        fun other() {
            remote.writeText("next")
            remote.setLastModified(if (mode == "same") at else at + 5000)
        }
        if (mode != "arrival" && mode != "race") other()
        local.writeText("mine")
        local.setLastModified(local.lastModified() + 9000)
        val provider = object : FileSpace by real {
            override fun entry(path: List<String>) = real.entry(path)?.let {
                if (mode == "unknown") it.copy(modified = 0) else it
            }
            override fun openRead(path: List<String>) =
                if (mode == "denied" && path.last() == local.name) null else real.openRead(path)
            override fun openWrite(path: List<String>) = real.openWrite(path).also {
                if (mode == "arrival" || mode == "race") other()
            }
        }
        SrmSync.pushFile(provider,work,local.name,st)
        assertEquals("next",remote.readText())
        assertEquals("mine",local.readText())
        assertTrue(st.get("Game") != local.lastModified())
        assertEquals(listOf("Game.srm"),remote.parentFile!!.list()!!.toList())
    }

    private fun reusedTimes(changeLocal: Boolean, changeRemote: Boolean) {
        val real = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val local = File(work,"Game.srm").apply { writeText("base") }
        SrmSync.pushFile(real,work,local.name,st)
        val remote = File(real.root,"saves/Game.srm")
        fun saved(file: File, bytes: String) {
            val time = file.lastModified()
            file.writeText(bytes)
            check(file.setLastModified(time))
        }
        if (changeLocal) saved(local,"mine")
        if (changeRemote) saved(remote,"next")
        SrmSync.pullFile(real,work,local.name,st)
        val expected = if (changeRemote) "next" else "mine"
        assertEquals(expected,remote.readText())
        assertEquals(expected,local.readText())
        if (changeLocal && changeRemote) {
            val backup = File(real.root,"backups").listFiles()!!.single { it.extension == "srm" }
            assertEquals("mine",backup.readText())
        }
    }

    @Test fun sameTimeLocalChangeIsPushedAtStartup() = reusedTimes(true,false)
    @Test fun sameTimeRemoteChangeIsPulledAtStartup() = reusedTimes(false,true)
    @Test fun simultaneousSameTimeChangesRetainBothSaves() = reusedTimes(true,true)

    @Test fun equalStampCannotHideDifferentSaveBytes() = competingSave("same")
    @Test fun absentModificationTimeCannotDisableConflictDetection() = competingSave("unknown")
    @Test fun unreadableSaveCannotBeReplaced() = competingSave("denied")
    @Test fun competingFirstSaveDuringPushSurvives() = competingSave("arrival")
    @Test fun remoteChangeDuringPushSurvives() = competingSave("race")

    @Test fun folderThatMovedOnIsNotWrittenOver() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val f = File(work, "Game.srm").apply { writeBytes(byteArrayOf(1, 1)) }
        SrmSync.pushFile(space, work, "Game.srm", st)
        // Another device saves there; this one starts while the folder can't be read and plays its old copy.
        val theirs = byteArrayOf(2, 2, 2)
        File(space.root, "saves/Game.srm").apply { writeBytes(theirs); setLastModified(lastModified() + 5000) }
        SrmSync.pullFile(Blinkable(space).apply { unreadable = true }, work, "Game.srm", st)
        f.writeBytes(byteArrayOf(1, 1, 7)); f.setLastModified(f.lastModified() + 9000)
        SrmSync.pushFile(space, work, "Game.srm", st)
        assertArrayEquals(theirs, File(space.root, "saves/Game.srm").readBytes())
        val kept = File(space.root, "backups").listFiles { x -> x.name.endsWith(".srm") }.orEmpty()
        assertEquals(1, kept.size)
        assertArrayEquals(byteArrayOf(1, 1, 7), kept[0].readBytes())
        // The next start brings the other device's save in.
        SrmSync.pullFile(space, work, "Game.srm", st)
        assertArrayEquals(theirs, f.readBytes())
    }

    /** A sync app writing the same bytes again gives the folder's copy a new time: that's no other device's save. */
    @Test fun folderRewrittenWithTheSameBytesIsStillPushedOver() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val f = File(work, "Game.srm").apply { writeBytes(byteArrayOf(1, 1)) }
        SrmSync.pushFile(space, work, "Game.srm", st)
        File(space.root, "saves/Game.srm").apply { setLastModified(lastModified() + 5000) }
        f.writeBytes(byteArrayOf(3, 3)); f.setLastModified(f.lastModified() + 9000)
        SrmSync.pushFile(space, work, "Game.srm", st)
        assertArrayEquals(byteArrayOf(3, 3), File(space.root, "saves/Game.srm").readBytes())
        assertFalse(File(space.root, "backups").exists())
    }

    /** The working copy is newer and the folder moved on too: the newer copy is kept aside and the folder's comes in. */
    @Test fun newerWorkingCopyAndMovedFolderAtStart() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val f = File(work, "Game.srm").apply { writeBytes(byteArrayOf(1, 1)) }
        SrmSync.pushFile(space, work, "Game.srm", st)
        File(space.root, "saves/Game.srm").apply { writeBytes(byteArrayOf(2, 2, 2)); setLastModified(lastModified() + 5000) }
        f.writeBytes(byteArrayOf(1, 1, 7)); f.setLastModified(f.lastModified() + 9000)
        SrmSync.pullFile(space, work, "Game.srm", st)
        assertArrayEquals(byteArrayOf(2, 2, 2), f.readBytes())
        assertArrayEquals(byteArrayOf(1, 1, 7), File(space.root, "backups").listFiles { x -> x.name.endsWith(".srm") }!!.single().readBytes())
    }

    @Test fun sameTimestampDiskConflictPreservesBothCopies() = diskConflict(false)
    @Test fun oldDiskStampWithoutDigestPreservesBothCopies() = diskConflict(true)

    /** The folder's copy of a disk save deleted outside Joey64 goes back, played since or not; not on a listing that failed. */
    @Test fun aDiskSaveDeletedFromTheFolderGoesBack() {
        for (played in listOf(false, true)) for (listing in listOf("works", "fails", "old copy aside")) {
            val case = "$played $listing"
            val real = DirSpace(tmp.newFolder("picked $case")); val work = tmp.newFolder("work $case"); val st = MapStamps()
            val local = File(work, name).apply { writeBytes(disk) }
            assertTrue(SrmSync.pushFile(real, work, name, st))
            val remote = File(real.root, "saves/$name")
            assertTrue(remote.delete())
            val bytes = if (played) disk.copyOf().apply { this[0] = 17 } else disk
            if (played) { val at = local.lastModified() + 9000; local.writeBytes(bytes); assertTrue(local.setLastModified(at)) }
            if (listing == "old copy aside") File(remote.path + FileCopy.OLD_SUFFIX).writeText("older")
            val space = if (listing != "fails") real else object : FileSpace by real { override fun knownAbsent(path: List<String>) = false }
            val before = st.get(name)
            if (listing == "old copy aside") {
                assertEquals(case, !played, SrmSync.pushFile(space, work, name, st))
                assertFalse(case, remote.exists())
                assertEquals(case, before, st.get(name))
            } else {
                SrmSync.pullFile(space, work, name, st)
                if (listing == "works") {
                    assertArrayEquals(case, bytes, remote.readBytes())
                    assertEquals(case, local.lastModified(), st.get(name))
                } else {
                    assertFalse(case, remote.exists())
                    assertEquals(case, before, st.get(name))
                }
            }
            assertArrayEquals(case, bytes, local.readBytes())
        }
    }

    /** Save RAM deleted outside Joey64 goes back at the next start, not only once the game saves; never on a listing that failed. */
    @Test fun saveRamDeletedFromTheFolderGoesBack() {
        for (listing in listOf("works", "fails")) {
            val real = DirSpace(tmp.newFolder("srm picked $listing")); val work = tmp.newFolder("srm work $listing"); val st = MapStamps()
            val local = File(work, "Mario.srm").apply { writeText("progress") }
            File(real.root, "saves").mkdirs(); File(real.root, "saves/Other.srm").writeText("other")
            assertTrue(SrmSync.pushFile(real, work, "Mario.srm", st))
            val remote = File(real.root, "saves/Mario.srm")
            assertTrue(remote.delete())
            val space = if (listing == "works") real else object : FileSpace by real { override fun knownAbsent(path: List<String>) = false }
            SrmSync.pullFile(space, work, "Mario.srm", st)
            assertEquals(listing, listing == "works", remote.exists())
            if (listing == "works") assertEquals("progress", remote.readText())
            assertEquals("progress", local.readText())
        }
    }

    /** What [SrmSync.forget] leaves of the stamps when another folder is picked. */
    private fun MapStamps.switched(same: Map<String, SrmSync.Step>) {
        m.clear(); texts.clear()
        for ((k, s) in same) { put(k, s.at); put("$k|size", s.size); put("$k|mod", s.modified); putText("$k|sha", s.sha) }
    }

    /** A folder that couldn't be reached for days, renamed, is picked again: the play since then goes in, no old save comes back. */
    @Test fun aLostFolderPickedAgainUnderANewNameTakesTheNewerSaves() {
        val old = DirSpace(tmp.newFolder("Joey64")); val work = tmp.newFolder("work"); val st = MapStamps()
        File(work, "transferpak").mkdirs()
        val names = listOf("Mario.srm", "transferpak/Blue.srm", name)
        for (n in names) { File(work, n).writeText("day one"); assertTrue(SrmSync.pushFile(old, work, n, st)) }
        for (n in names) File(work, n).apply { writeText("day five"); setLastModified(st.get(if (n == "Mario.srm") "Mario" else if (n == name) n else "transferpak/Blue") + 60_000) }
        val to = File(tmp.root, "Joey64 renamed")
        assertTrue(old.root.renameTo(to))
        assertFalse(SrmSync.pushAllIn(object : FileSpace by old { override fun openWrite(path: List<String>): java.io.OutputStream = throw java.io.IOException("can't create") }, work, st))
        val picked = DirSpace(to)
        val same = SrmSync.lastInStepIn(picked, work, st)
        assertEquals(3, same.size)
        st.switched(same)
        assertTrue(SrmSync.pushAllIn(picked, work, st))
        for (n in names) {
            SrmSync.pullFile(picked, work, n, st)
            assertEquals(n, "day five", File(work, n).readText())
            assertEquals(n, "day five", File(to, "saves/$n").readText())
        }
        assertFalse(File(to, "backups").exists())
    }

    /** Any other folder picked instead: a save of its own is never written over, one it hasn't goes in, and both stay to be found. */
    @Test fun anotherFolderPickedForALostOneKeepsItsOwnSaves() {
        val old = DirSpace(tmp.newFolder("lost")); val work = tmp.newFolder("work"); val st = MapStamps()
        for (n in listOf("Mario.srm", "Zelda.srm", "Kirby.srm")) { File(work, n).writeText("mine"); assertTrue(SrmSync.pushFile(old, work, n, st)) }
        File(work, "Kirby.srm").apply { writeText("newer"); setLastModified(st.get("Kirby") + 60_000) }
        val picked = DirSpace(tmp.newFolder("other"))
        File(picked.root, "saves").mkdirs()
        File(picked.root, "saves/Mario.srm").writeText("theirs"); File(picked.root, "saves/Kirby.srm").writeText("theirs")
        val same = SrmSync.lastInStepIn(picked, work, st)
        assertTrue(same.isEmpty())
        st.switched(same)
        SrmSync.pushAllIn(picked, work, st)
        assertEquals("mine", File(picked.root, "saves/Zelda.srm").readText())
        for ((n, kept) in listOf("Mario" to "mine", "Kirby" to "newer")) {
            SrmSync.pullFile(picked, work, "$n.srm", st)
            assertEquals("theirs", File(picked.root, "saves/$n.srm").readText())
            assertEquals("theirs", File(work, "$n.srm").readText())
            assertEquals(kept, File(picked.root, "backups").listFiles()!!.single { it.name.startsWith(n) }.readText())
        }
    }

    /** Stamps from before they held a digest: the same size and time prove nothing, so the folder's copy is kept before the newer goes over it. */
    @Test fun anOldStampKeepsTheFoldersCopyBeforeTheNewerOneGoesIn() {
        for (sameTime in listOf(true, false)) {
            val old = DirSpace(tmp.newFolder("old $sameTime")); val work = tmp.newFolder("old work $sameTime"); val st = MapStamps()
            val local = File(work, "Mario.srm").apply { writeText("AAAA") }
            assertTrue(SrmSync.pushFile(old, work, "Mario.srm", st))
            st.putText("Mario|sha", null)
            local.writeText("NEWA"); local.setLastModified(st.get("Mario") + 60_000)
            val picked = DirSpace(tmp.newFolder("picked $sameTime")); File(picked.root, "saves").mkdirs()
            val there = File(picked.root, "saves/Mario.srm").apply { writeText("BBBB"); setLastModified(st.get("Mario|mod") + if (sameTime) 0 else 9_000) }
            val same = SrmSync.lastInStepIn(picked, work, st)
            assertEquals(if (sameTime) 1 else 0, same.size)
            st.switched(same)
            SrmSync.pushAllIn(picked, work, st)
            val kept = File(picked.root, "backups").listFiles()!!.single { it.name.endsWith(".srm") }.readText()
            assertEquals(if (sameTime) "NEWA" else "BBBB", there.readText())
            assertEquals(if (sameTime) "BBBB" else "NEWA", kept)
        }
    }

    /** A folder that leaves the save out of its answers until the copy goes in: the one that shows up stays. */
    @Test fun aSaveThatShowsUpAsTheCopyGoesInIsNotWrittenOver() {
        for (first in listOf(true, false)) {
            val real = DirSpace(tmp.newFolder("shows $first")); val work = tmp.newFolder("shows work $first"); val st = MapStamps()
            File(work, "Mario.srm").writeText("mine")
            File(real.root, "saves").mkdirs(); File(real.root, "saves/Other.srm").writeText("other")
            if (!first) assertTrue(SrmSync.pushFile(real, work, "Mario.srm", st))
            val there = File(real.root, "saves/Mario.srm").apply { writeText("theirs") }
            val path = SrmSync.savePath("Mario.srm")
            var asked = false
            val space = object : FileSpace by real {
                // Hidden until the copy beside it is written, and shown right after the look that decides the copy may go in.
                private fun hidden(p: List<String>) = p == path && !(asked && File(real.root, "saves/Mario.srm" + FileCopy.PART_SUFFIX).exists())
                override fun entry(p: List<String>) = if (hidden(p)) null else real.entry(p)
                override fun openRead(p: List<String>) = if (hidden(p)) null else real.openRead(p)
                override fun exists(p: List<String>): Boolean {
                    if (!hidden(p)) return real.exists(p)
                    if (File(real.root, "saves/Mario.srm" + FileCopy.PART_SUFFIX).exists()) looks++
                    if (looks == 1) asked = true
                    return false
                }
                var looks = 0
            }
            assertFalse(SrmSync.pushFile(space, work, "Mario.srm", st, resend = !first))
            assertEquals("theirs", there.readText())
            assertEquals("mine", File(work, "Mario.srm").readText())
            assertFalse(File(real.root, "saves/Mario.srm" + FileCopy.PART_SUFFIX).exists())
        }
    }

    @Test fun aPickedFolderThatCannotBeReadIsNotTakenForTheLostOne() {
        val old = DirSpace(tmp.newFolder("lost")); val work = tmp.newFolder("work"); val st = MapStamps()
        File(work, "Mario.srm").writeText("mine"); assertTrue(SrmSync.pushFile(old, work, "Mario.srm", st))
        val refused = object : FileSpace by old { override fun openRead(path: List<String>): java.io.InputStream? = throw SecurityException("no permission") }
        assertTrue(SrmSync.lastInStepIn(refused, work, st).isEmpty())
    }

    /** The folder deleted and made again: every save goes back, also those not played since; never on a listing that failed. */
    @Test fun aFolderMadeAgainGetsEverySaveBack() {
        for (listing in listOf("works", "fails")) {
            val real = DirSpace(tmp.newFolder("again $listing")); val work = tmp.newFolder("again work $listing"); val st = MapStamps()
            for (n in listOf("Mario.srm", "Zelda.srm")) { File(work, n).writeText(n); assertTrue(SrmSync.pushFile(real, work, n, st)) }
            assertTrue(File(real.root, "saves").deleteRecursively())
            val space = object : FileSpace by real {
                override fun knownAbsent(dir: List<String>, names: Collection<String>) = listing == "works" && names.none { real.exists(dir + it) }
            }
            SrmSync.pushAllIn(space, work, st)
            for (n in listOf("Mario.srm", "Zelda.srm")) assertEquals(listing, listing == "works", File(real.root, "saves/$n").exists())
        }
    }

    @Test fun knownAbsentNeedsAListingWithSomethingInIt() {
        val space = DirSpace(tmp.newFolder("picked"))
        assertFalse(space.knownAbsent(listOf("saves", "a.srm")))       // no folder to list
        File(space.root, "saves").mkdirs()
        assertFalse(space.knownAbsent(listOf("saves", "a.srm")))       // listed as empty
        File(space.root, "saves/b.srm").writeText("b")
        assertTrue(space.knownAbsent(listOf("saves", "a.srm")))
        assertFalse(space.knownAbsent(listOf("saves", "b.srm")))
    }

    /** A stamp from before disk saves had a digest, the folder's copy as it was then: the disk played since goes out. */
    @Test fun oldDiskStampWithTheFolderAsItWasTakesTheLocalCopy() {
        for (atStart in listOf(false, true)) {
            val space = DirSpace(tmp.newFolder("picked$atStart")); val work = tmp.newFolder("work$atStart"); val st = MapStamps()
            val local = File(work, name).apply { writeBytes(disk) }
            SrmSync.pushFile(space, work, name, st)
            st.putText("$name|sha", null)
            val played = disk.copyOf().apply { this[0] = 17 }
            val at = local.lastModified() + 9000
            local.writeBytes(played); assertTrue(local.setLastModified(at))
            if (atStart) SrmSync.pullFile(space, work, name, st) else assertTrue(SrmSync.pushFile(space, work, name, st))
            assertArrayEquals(played, File(space.root, "saves/$name").readBytes())
            assertArrayEquals(played, local.readBytes())
            assertFalse(File(space.root, "backups").exists())
            assertTrue(st.text("$name|sha") != null)
        }
    }

    /** The same old stamp, the working copy as it was: nothing says the folder's bytes are older, so they stay. */
    @Test fun oldDiskStampWithAnUnchangedWorkingCopyLeavesTheFolders() {
        val space = DirSpace(tmp.newFolder("picked")); val work = tmp.newFolder("work"); val st = MapStamps()
        File(work, name).writeBytes(disk)
        SrmSync.pushFile(space, work, name, st)
        st.putText("$name|sha", null)
        val remote = File(space.root, "saves/$name"); val at = remote.lastModified()
        val newer = disk.copyOf().apply { this[0] = 42 }
        remote.writeBytes(newer); assertTrue(remote.setLastModified(at))
        SrmSync.pushFile(space, work, name, st)
        assertArrayEquals(newer, remote.readBytes())
    }

    private fun diskConflict(legacy: Boolean) {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val local = File(work, name).apply { writeBytes(disk) }
        SrmSync.pushFile(space, work, name, st)
        if (legacy) st.putText("$name|sha", null)
        val remote = File(space.root, "saves/$name")
        val newer = disk.copyOf().apply { this[0] = 42 }
        val played = disk.copyOf().apply { this[0] = 17 }
        val oldTime = remote.lastModified()
        remote.writeBytes(newer)
        // With a digest the bytes tell; an old stamp has only the folder copy's size and time.
        assertTrue(remote.setLastModified(oldTime + if (legacy) 5000 else 0))
        local.writeBytes(played)
        assertTrue(local.setLastModified(oldTime + 9000))
        SrmSync.pushFile(space, work, name, st)
        assertArrayEquals(newer, remote.readBytes())
        val zip = File(space.root, "backups").listFiles { x -> x.name.endsWith(".disk_save.zip") }!!.single()
        java.util.zip.ZipFile(zip).use { z ->
            z.getInputStream(z.getEntry(name)).use { assertArrayEquals(played, it.readBytes()) }
        }
    }

    @Test fun changedLargeDiskPreservesBothCopies() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val local = File(work, name).apply { writeBytes(disk) }
        SrmSync.pushFile(space, work, name, st)
        val remote = File(space.root, "saves/$name")
        val newer = disk.copyOf().apply { this[0] = 42 }
        val played = disk.copyOf().apply { this[0] = 17 }
        val oldTime = remote.lastModified()
        remote.writeBytes(newer)
        assertTrue(remote.setLastModified(oldTime + 5000))
        local.writeBytes(played)
        assertTrue(local.setLastModified(oldTime + 9000))
        SrmSync.pushFile(space, work, name, st)
        assertArrayEquals(newer, remote.readBytes())
        val zip = File(space.root, "backups").listFiles { x -> x.name.endsWith(".disk_save.zip") }!!.single()
        java.util.zip.ZipFile(zip).use { z ->
            z.getInputStream(z.getEntry(name)).use { assertArrayEquals(played, it.readBytes()) }
        }
    }

    @Test fun failedKeepAsideCannotEraseLocalProgressEvenOnRetry() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val local = File(work, "Game.srm").apply { writeText("start") }
        SrmSync.pushFile(space, work, local.name, st)
        val remote = File(space.root, "saves/Game.srm").apply { writeText("another device") }
        local.writeText("progress")
        assertTrue(local.setLastModified(local.lastModified() + 5000))
        val full = object : FileSpace by space {
            override fun openWrite(path: List<String>): java.io.OutputStream {
                if (path.first() == "backups") throw java.io.IOException("full")
                return space.openWrite(path)
            }
        }
        repeat(2) {
            SrmSync.pullFile(full, work, local.name, st)
            assertEquals("progress", local.readText())
            assertEquals("another device", remote.readText())
        }
        SrmSync.pullFile(space, work, local.name, st)
        assertEquals("another device", local.readText())
        assertEquals("progress", File(space.root, "backups").listFiles { x -> x.name.endsWith(".srm") }!!.single().readText())
    }

    @Test fun emptyFolderListingStillProtectsNamedSaves() {
        val space = DirSpace(tmp.newFolder("picked"))
        val blind = object : FileSpace by space {
            override fun list(dir: List<String>) =
                if (dir == listOf("saves")) emptyList() else space.list(dir)
            override fun entry(path: List<String>) = space.entry(path)
        }
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val remote = File(space.root, "saves/Game.srm")
        requireNotNull(remote.parentFile).mkdirs()
        remote.writeText("start")
        SrmSync.pullFile(blind, work, remote.name, st)
        val local = File(work, remote.name)
        assertEquals("start", local.readText())
        remote.writeText("more recent")
        local.writeText("progress")
        assertTrue(local.setLastModified(local.lastModified() + 9000))
        SrmSync.pushFile(blind, work, remote.name, st)
        assertEquals("more recent", remote.readText())
        assertEquals("progress", File(space.root, "backups").listFiles { it.name.endsWith(".srm") }!!.single().readText())
    }

    private fun blockedTransfer(relative: String, conflict: Boolean) {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val local = File(work, relative).apply { parentFile!!.mkdirs(); writeText("recent") }
        val remote = File(space.root, "saves/$relative")
        if (conflict) { remote.parentFile!!.mkdirs(); remote.writeText("earlier") }
        val denied = object : FileSpace by space {
            override fun openWrite(path: List<String>): java.io.OutputStream = throw java.io.IOException("read only")
        }
        assertFalse(SrmSync.pushAllIn(denied, work, st))
        assertEquals("recent", local.readText())
        if (conflict) assertEquals("earlier", remote.readText()) else assertFalse(remote.exists())
        assertTrue(SrmSync.pushAllIn(space, work, st))
        if (conflict) {
            assertEquals("earlier", remote.readText())
            assertEquals("recent", File(space.root, "backups").listFiles()!!.single { it.name.endsWith(".srm") }.readText())
        } else assertEquals("recent", remote.readText())
    }

    @Test fun deletedHeldBackupIsRebuiltBeforeTransfer() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        File(work, "Sample.srm").writeText("new")
        File(space.root, "saves/Sample.srm").apply { parentFile!!.mkdirs(); writeText("old") }
        fun backup() = File(space.root, "backups").listFiles()!!.single { it.name.endsWith(".srm") }
        assertTrue(SrmSync.pushAllIn(space, work, st))
        assertTrue(backup().delete())
        assertTrue(SrmSync.pushAllIn(space, work, st))
        assertEquals("new", backup().readText())
    }

    @Test fun deniedSaveBlocksTransferUntilRetry() = blockedTransfer("Sample.srm", false)
    @Test fun deniedGameBoyCopyBlocksTransferUntilRetry() = blockedTransfer("transferpak/Blue.srm", false)
    @Test fun deniedConflictBackupBlocksTransferUntilRetry() = blockedTransfer("Sample.srm", true)

    @Test fun truncatedWorkingFileCannotEraseSyncedFolderProgress() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val local = File(work, "Sample.srm").apply { writeText("progress") }
        assertTrue(SrmSync.pushAllIn(space, work, st))
        val before = st.m.toMap()
        local.writeBytes(byteArrayOf())
        assertFalse(SrmSync.pushAllIn(space, work, st))
        assertEquals("progress", File(space.root, "saves/Sample.srm").readText())
        assertEquals(before, st.m)
        local.writeText("recovered")
        assertTrue(SrmSync.pushAllIn(space, work, st))
        assertEquals("recovered", File(space.root, "saves/Sample.srm").readText())
    }

    @Test fun emptyWorkingFilesAreNotPublishedAsNewSaves() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val paths = listOf("A.srm", "B.ndd.disk_save", "C.gb.sav", "transferpak/D.srm")
        for (path in paths) File(work, path).apply { parentFile!!.mkdirs(); createNewFile() }
        assertFalse(SrmSync.pushAllIn(space, work, st))
        for (path in paths) assertFalse(File(space.root, "saves/$path").exists())
        assertTrue(st.m.isEmpty())
    }

    /** A move, a backup and a restore: an empty working copy doesn't stop them, a save that can't go still does. */
    @Test fun anEmptyWorkingFileDoesNotStopATransfer() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        for (path in listOf("A.srm", "B.ndd.disk_save", "transferpak/D.srm")) File(work, path).apply { parentFile!!.mkdirs(); createNewFile() }
        File(work, "Real.srm").writeText("progress")
        assertTrue(SrmSync.pushAllIn(space, work, st, skipEmpty = true))
        assertEquals("progress", File(space.root, "saves/Real.srm").readText())
        assertEquals(listOf("Real.srm"), File(space.root, "saves").listFiles()!!.filter { it.isFile && it.name.endsWith("e") || it.name.endsWith(".srm") }.map { it.name })
        val denied = object : FileSpace by space { override fun openWrite(path: List<String>): java.io.OutputStream = throw java.io.IOException("read only") }
        File(work, "Other.srm").writeText("more")
        assertFalse(SrmSync.pushAllIn(denied, work, st, skipEmpty = true))
    }

    @Test fun startupRepairsEmptyWorkingFileEvenWithAnUnchangedFolderStamp() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        val local = File(work, "Sample.srm").apply { writeText("progress") }
        SrmSync.pushFile(space, work, local.name, st)
        val synced = st.get("Sample")
        local.writeBytes(byteArrayOf())
        assertTrue(local.setLastModified(synced + 4000))
        SrmSync.pullFile(space, work, local.name, st)
        assertEquals("progress", local.readText())
        assertEquals("progress", File(space.root, "saves/Sample.srm").readText())
        assertEquals(local.lastModified(), st.get("Sample"))
    }

    @Test fun emptyFileWithoutAStampDoesNotNeedAConflictBackup() {
        val picked = tmp.newFolder("picked")
        val work = tmp.newFolder("work")
        val local = File(work, "Sample.srm").apply { createNewFile() }
        File(picked, "saves/Sample.srm").apply { parentFile!!.mkdirs(); writeText("progress") }
        SrmSync.pullFile(DirSpace(picked), work, local.name, MapStamps())
        assertEquals("progress", local.readText())
        assertTrue(File(picked, "backups").listFiles().isNullOrEmpty())
    }

    @Test fun localWriteDuringRecoveryIsPreserved() {
        val picked = tmp.newFolder("picked")
        val dir = DirSpace(picked)
        val work = tmp.newFolder("work")
        val local = File(work, "Sample.srm").apply { createNewFile() }
        val remote = File(picked, "saves/Sample.srm").apply { parentFile!!.mkdirs(); writeText("progress") }
        val space = object : FileSpace by dir {
            override fun openRead(path: List<String>): java.io.InputStream? {
                if (path.last() == local.name) local.writeText("new game")
                return dir.openRead(path)
            }
        }
        val st = MapStamps()
        SrmSync.pullFile(space, work, local.name, st)
        assertEquals("new game", local.readText())
        assertEquals("progress", remote.readText())
        assertEquals(-1L, st.get("Sample"))
        assertEquals(1, work.listFiles()!!.size)
    }

    @Test fun saveRamKeepsItsOldKey() {
        val space = DirSpace(tmp.newFolder("picked"))
        val work = tmp.newFolder("work")
        val st = MapStamps()
        File(work, "Game.srm").writeBytes(byteArrayOf(9, 9))
        SrmSync.pushFile(space, work, "Game.srm", st)
        assertTrue(st.get("Game") > 0)
    }
}
