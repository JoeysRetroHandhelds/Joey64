package com.joeysretro.joey64.video

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** RetroArch's shader pack: what is taken, what is refused, and that a stop at any point leaves the pack before. */
class SlangPackTest {
    @get:Rule val temp = TemporaryFolder()

    private data class E(val name: String, val text: String, val mode: Int = 0)

    /** A small pack; its tree hash is git's own (git write-tree on these files, run.sh executable). */
    private val good = listOf(
        E("plain.slangp", "shaders = 1\nshader0 = \"crt/shaders/a.slang\"\n"),
        E("crt/ref.slangp", "#reference \"../PLAIN.slangp\"\n"),
        E("crt/shaders/a.slang", "void main(){}\n"),
        E("crt.txt", "x"), E("crt-b", "x"), E("crt/empty.h", ""),
        E("run.sh", "#!/bin/sh\n", 0x81ED),
    )
    private val v = SlangPack.Version("0123456789abcdef0123456789abcdef01234567", TREE, 2026, 1, 2, presets = 2, zip = 2000, files = 7,
        unpacked = good.sumOf { it.text.length }.toLong(), onDisk = 7 * 4096, folders = 3)

    private fun zip(entries: List<E>, top: String = "pack-x/", raw: Boolean = false): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        ZipArchiveOutputStream(out).use { z ->
            for (e in entries) {
                val a = ZipArchiveEntry(if (raw) e.name else top + e.name)
                if (e.mode != 0) a.unixMode = e.mode
                val b = e.text.toByteArray()
                a.size = b.size.toLong()
                z.putArchiveEntry(a); z.write(b); z.closeArchiveEntry()
            }
        }
        return out.toByteArray()
    }

    private fun unpack(bytes: ByteArray, version: SlangPack.Version = v): File {
        val f = temp.newFile().apply { writeBytes(bytes) }
        val dir = temp.newFolder()
        SlangPackZip.unpack(f, dir, version, { true })
        return dir
    }

    private fun refused(entries: List<E>, raw: Boolean = false, version: SlangPack.Version = v): String {
        val f = temp.newFile().apply { writeBytes(zip(entries, raw = raw)) }
        val around = temp.newFolder()
        val dir = File(around, "in").apply { mkdir() }
        try { SlangPackZip.unpack(f, dir, version, { true }) } catch (e: PackDamaged) {
            assertEquals("nothing beside the folder", listOf("in"), around.list()!!.toList())
            return e.message!!
        }
        fail("taken"); return ""
    }

    @Test fun theWholePackIsTakenAndItsHashIsGits() {
        val dir = unpack(zip(good))
        for (e in good) assertEquals(e.text, File(dir, e.name).readText())
    }

    @Test fun bytesAreOrderedAsGitHasThem() {
        fun b(vararg n: Int) = ByteArray(n.size) { n[it].toByte() }
        // In order: every one is before all that follow.
        val inOrder = listOf(b(), b(0), b(0, 0), b(0, 255), b(1), b(127), b(127, 255), b(128), b(128, 0), b(200), b(255), b(255, 0), b(255, 255))
        for (i in inOrder.indices) for (j in inOrder.indices)
            assertEquals("$i $j", Integer.signum(i.compareTo(j)), Integer.signum(SlangPackZip.compareBytes(inOrder[i], inOrder[j])))
    }

    /** git write-tree on these files: names past ASCII, and files beside a folder whose name starts the same. */
    @Test fun aTreeWithOtherLettersHasGitsHash() {
        fun blob(sha: String) = SlangPackZip.Blob("100644", ByteArray(20) { sha.substring(it * 2, it * 2 + 2).toInt(16).toByte() })
        assertEquals("cc98258469f3e16601595de73574a07a68acc083", SlangPackZip.treeHash(mapOf(
            "\u00e9/y" to blob("35e4f7e725d6c12189008eb5df597ed03b0cbd3a"), "\u00e9.slang" to blob("80801841c4d9a82546ed686f0d0df3a62338bd40"),
            "z" to blob("0f137124110a2cc080e70794f98f7c8e5fd87e75"), "ab/x" to blob("b3f752281b2377b6893c55e3906617f46a2f94da"),
            "ab.c" to blob("9251be201da7b7184cffb47c17560201584edb7f"), "a.slang" to blob("b4a2f2d66c412cf4f9da68abb2c77d4eb681f7bd"),
            "a" to blob("2e65efe2a145dda7ee51d1741299f848e5bf752e"))))
    }

    @Test fun anythingElseThanThatPackIsRefused() {
        assertTrue(refused(good.map { if (it.name == "crt.txt") it.copy(text = "y") else it }).startsWith("tree"))
        assertTrue(refused(good.map { if (it.name == "run.sh") it.copy(mode = 0) else it }).startsWith("tree"))
        assertTrue(refused(good.map { if (it.name == "crt-b") it.copy(name = "crt-c") else it }).startsWith("tree"))
        refused(good.dropLast(1))
        assertEquals("too many files", refused(good + E("more", "")))
        assertEquals("too big", refused(listOf(E("big", "x".repeat(500)))))
        assertEquals("a name twice", refused(good.take(3) + E("PLAIN.slangp", "")))
    }

    @Test fun noNameLeavesTheFolder() {
        for (n in listOf("pack-x/../../out", "pack-x/a/../../../out", "../out", "pack-x//out", "pack-x/./out", "pack-x\\..\\..\\out", "pack-x/c:/out", "/pack-x/out", "pack-x/a\u0000b"))
            refused(listOf(E("pack-x/first", ""), E(n, "")), raw = true)
        assertEquals("more than one top folder", refused(listOf(E("pack-x/first", ""), E("other/second", "")), raw = true))
        assertEquals("a file beside the top folder", refused(listOf(E("first", "")), raw = true))
    }

    @Test fun linksAndNamesThatAreFileAndFolderAreRefused() {
        assertEquals("not a plain file", refused(listOf(E("link", "/data", 0xA1FF))))
        assertEquals("not a plain file", refused(listOf(E("pipe", "", 0x11A4))))
        assertEquals("a file and a folder of one name", refused(listOf(E("a", "x"), E("a/b", "x"))))
        assertEquals("a file and a folder of one name", refused(listOf(E("a", "x"), E("A/b/c", "x"))))
        assertEquals("a file and a folder of one name", refused(listOf(E("a/b", "x"), E("a", "x"))))
    }

    @Test fun aZipThatIsCutOffOrNoZipIsRefused() {
        val whole = zip(good)
        for (n in listOf(0, 10, whole.size / 2, whole.size - 1)) try { unpack(whole.copyOf(n)); fail("$n bytes taken") } catch (e: PackDamaged) { }
        // A flipped byte in what a file holds.
        val at = String(whole, Charsets.ISO_8859_1).indexOf("pack-x/crt/shaders/a.slang") + "pack-x/crt/shaders/a.slang".length + 3
        try { unpack(whole.clone().also { it[at] = (it[at] + 1).toByte() }); fail("taken") } catch (e: PackDamaged) { }
    }

    @Test fun presetsAreListedWithTheirPassesThroughReferences() {
        val list = SlangPackStore.index(unpack(zip(good)))
        assertEquals(listOf(SlangPack.Preset("plain.slangp", 1), SlangPack.Preset("crt/ref.slangp", 1)), list)
        assertEquals(listOf("crt/ref.slangp"), SlangPack.search(list, " RE ").map { it.rel })
        assertEquals(emptyList<SlangPack.Preset>(), SlangPack.search(list, "crt"))
        assertEquals(emptyList<SlangPack.Preset>(), SlangPack.search(list, " "))
    }

    @Test fun aPackPresetsPathsAreFoundInAnyCaseAndNeverOutside() {
        val files = PackFiles(unpack(zip(good)))
        assertTrue(files.exists("CRT/shaders/A.slang"))
        assertFalse(files.exists("crt"))
        assertFalse(files.exists("../in/crt.txt"))
        assertNull(files.readText("nothing"))
        val out = File(temp.newFolder(), "x/A.slang")
        assertTrue(files.copy("CRT/shaders/A.slang", out))
        assertEquals("void main(){}\n", out.readText())
    }

    // ---- Kept packs

    private fun ready(store: SlangPackStore, text: String): File =
        File(store.workDir(), "ready").apply { File(this, "files").mkdirs(); File(this, "files/a.slangp").writeText(text); File(this, "presets.tsv").writeText("a.slangp\t3\n") }

    @Test fun aNewPackReplacesTheOneBeforeInOneStep() {
        val root = temp.newFolder()
        val store = SlangPackStore(root)
        assertNull(store.installed())
        store.take(ready(store, "one"), v)
        val one = store.installed()!!
        assertEquals("one", File(one.files, "a.slangp").readText())
        assertEquals(listOf(SlangPack.Preset("a.slangp", 3)), store.presets(one))
        assertEquals("slang:RetroArch pack 01234567/a.slangp", one.value("a.slangp"))
        assertEquals("a.slangp", one.relOf(one.value("a.slangp")))
        store.take(ready(store, "two"), v.copy(commit = "fedcba98" + v.commit.drop(8)))
        val two = store.installed()!!
        assertEquals("two", File(two.files, "a.slangp").readText())
        assertNull("another version's value", two.relOf(one.value("a.slangp")))
        store.sweep()
        assertFalse(one.dir.exists())
        assertEquals(listOf("current.json", two.dir.name).sorted(), root.list()!!.sorted())
        assertTrue(store.remove())
        assertNull(store.installed())
        store.sweep()
        assertEquals(0, root.list()!!.size)
    }

    @Test fun whatAnEndedDownloadLeftGoesAndThePackStays() {
        val root = temp.newFolder()
        val store = SlangPackStore(root)
        store.take(ready(store, "one"), v)
        // Cut off while downloading, after the rename, and while current.json was written.
        File(store.workDir(), "pack.zip").writeText("half")
        File(root, "pack-fedcba98-00000000/files").mkdirs()
        File(root, "current.part").writeText("{")
        store.sweep()
        assertEquals("one", File(store.installed()!!.files, "a.slangp").readText())
        assertEquals(2, root.list()!!.size)
    }

    /** `current.json` cut off, unreadable for a moment, or its folder away: nothing is removed, and the pack is there again after. */
    @Test fun nothingGoesWhileThePackInUseCantBeTold() {
        val root = temp.newFolder()
        val store = SlangPackStore(root)
        store.take(ready(store, "one"), v)
        val current = File(root, "current.json"); val good = current.readBytes()
        val dir = store.installed()!!.dir
        File(store.workDir(), "pack.zip").writeText("half")
        fun all() = root.walkTopDown().map { it.relativeTo(root).path }.toSet()
        val before = all()
        for (bad in listOf(ByteArray(0), good.copyOf(good.size / 2), "[]".toByteArray(), "{}".toByteArray())) {
            current.writeBytes(bad)
            assertEquals(0, store.sweep())
            assertEquals(before, all())
        }
        // Opening it fails: a folder in its place.
        assertTrue(current.delete()); assertTrue(current.mkdir())
        assertEquals(0, store.sweep())
        assertTrue(File(dir, "files/a.slangp").isFile)
        assertTrue(current.delete()); current.writeBytes(good)
        val away = File(root.parentFile, root.name + "-away")
        assertTrue(dir.renameTo(away))
        assertEquals(0, store.sweep())
        assertTrue(away.renameTo(dir))
        assertEquals("one", File(store.installed()!!.files, "a.slangp").readText())
        store.sweep()
        assertEquals(setOf("current.json", dir.name), root.list()!!.toSet())
    }

    @Test fun aSettingsFileThatNamesAnotherFolderIsNoPack() {
        val root = temp.newFolder()
        File(root, "x/files").mkdirs()
        for (n in listOf("../x", "x", "", "pack-01234567-0000000/../x")) {
            File(root, "current.json").writeText(org.json.JSONObject().put("dir", n).put("commit", v.commit).toString())
            assertNull(SlangPackStore(root).installed())
        }
    }

    // ---- One download

    private var server: java.net.ServerSocket? = null
    @After fun stopServer() { server?.close() }

    /** Serves [body] once or more; [holdAt]: that many bytes, then nothing until [go]. [cut]: ends the connection there instead. */
    private fun serve(body: ByteArray, code: Int = 200, holdAt: Int = -1, cut: Boolean = false, go: CountDownLatch = CountDownLatch(0), sent: CountDownLatch = CountDownLatch(1)): String {
        val s = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1")).also { server = it }
        Thread {
            while (true) {
                val c = try { s.accept() } catch (e: java.io.IOException) { return@Thread }
                Thread {
                    try { c.use {
                        val lines = it.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        while (!lines.readLine().isNullOrEmpty()) { }
                        val o = it.getOutputStream()
                        fun chunk(from: Int, n: Int) { if (n > 0) { o.write("${n.toString(16)}\r\n".toByteArray()); o.write(body, from, n); o.write("\r\n".toByteArray()); o.flush() } }
                        // In chunks with no length, as GitHub sends it.
                        o.write("HTTP/1.1 $code X\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n".toByteArray())
                        val n = if (holdAt >= 0) holdAt else body.size
                        chunk(0, n); o.flush(); sent.countDown()
                        if (!cut) { go.await(10, TimeUnit.SECONDS); chunk(n, body.size - n); o.write("0\r\n\r\n".toByteArray()); o.flush() }
                    } } catch (e: java.io.IOException) { }
                }.start()
            }
        }.start()
        return "http://127.0.0.1:${s.localPort}/x"
    }

    private fun run(store: SlangPackStore, url: String, version: SlangPack.Version = v, free: Long = Long.MAX_VALUE, online: Boolean = true, states: MutableList<PackState> = ArrayList()) =
        SlangPackRun(store, version, url, { free }, { online }, { "none\tcrt/shaders/a.slang\n".byteInputStream() }) { synchronized(states) { states.add(it) } }

    private fun why(s: PackState?) = (s as? PackState.Failed)?.why

    @Test fun aDownloadEndsWithThePackInUse() {
        val root = temp.newFolder()
        val store = SlangPackStore(root)
        val states = ArrayList<PackState>()
        assertNull(run(store, serve(zip(good)), states = states).run())
        val at = store.installed()!!
        assertEquals(v.commit, at.commit)
        assertEquals(2, store.presets(at).size)
        assertEquals(mapOf("none" to listOf("crt/shaders/a.slang")), store.licences(at))
        assertTrue(states.first() is PackState.Getting && states.last() is PackState.Checking)
        assertEquals(2, root.list()!!.size)
    }

    @Test fun whatGoesWrongKeepsThePackBeforeAndNothingElse() {
        val root = temp.newFolder()
        val store = SlangPackStore(root)
        store.take(ready(store, "one"), v)
        store.sweep()
        val before = store.installed()
        val whole = zip(good)
        fun check(want: PackState.Why, end: PackState?) {
            server?.close()
            assertEquals(want, why(end))
            assertEquals(before, store.installed())
            assertEquals(2, root.list()!!.size)
        }
        check(PackState.Why.Offline, run(store, "http://127.0.0.1:1/x", online = false).run())
        check(PackState.Why.NoSpace, run(store, "http://127.0.0.1:1/x", free = v.room - 1).run())
        check(PackState.Why.Gone, run(store, "http://127.0.0.1:1/x").run())
        check(PackState.Why.Gone, run(store, serve(ByteArray(0), code = 404)).run())
        check(PackState.Why.Gone, run(store, serve(ByteArray(0), code = 503)).run())
        check(PackState.Why.BrokeOff, run(store, serve(whole, holdAt = whole.size / 2, cut = true)).run())
        check(PackState.Why.Damaged, run(store, serve(whole.copyOf(whole.size / 2))).run())
        check(PackState.Why.Damaged, run(store, serve(zip(good.dropLast(1)))).run())
        check(PackState.Why.Damaged, run(store, serve(ByteArray(v.zipMax.toInt() + 1))).run())
    }

    @Test fun theRoomAskedForHoldsTheBiggestDownloadBesideThePack() {
        for (x in listOf(v, SlangPack.CURRENT)) {
            assertTrue(x.zipMax > x.zip)
            // The zip at its biggest, every file and folder, the two lists.
            assertTrue(x.room >= x.zipMax + x.onDisk + x.folders * 4096L + 500_000)
        }
    }

    @Test fun aRedirectKeepsHttpsAndThePackIsStillChecked() {
        fun u(s: String) = java.net.URL(s)
        assertTrue(SlangPack.HOST.startsWith("https://"))
        assertTrue(SlangPack.keepsHttps(u("https://a.example/x"), u("https://b.example/y")))
        assertFalse(SlangPack.keepsHttps(u("https://a.example/x"), u("http://a.example/x")))
        /** Answers /x with a redirect to [to], anything else with [body]. */
        fun moved(to: String, body: ByteArray): String {
            val s = java.net.ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1")).also { server = it }
            Thread {
                while (true) try { s.accept().use { c ->
                    val lines = c.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    val asked = lines.readLine().orEmpty()
                    while (!lines.readLine().isNullOrEmpty()) { }
                    val o = c.getOutputStream()
                    if (" /x " in asked) o.write("HTTP/1.1 302 X\r\nLocation: $to\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    else { o.write("HTTP/1.1 200 X\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); o.write(body) }
                    o.flush()
                } } catch (e: java.io.IOException) { if (s.isClosed) return@Thread }
            }.start()
            return "http://127.0.0.1:${s.localPort}/x"
        }
        val store = SlangPackStore(temp.newFolder())
        // Another file than the pack at the end of the redirect.
        assertEquals(PackState.Why.Damaged, why(run(store, moved("/y", zip(good.dropLast(1)))).run()))
        assertNull(store.installed()); server?.close()
        // To the other protocol: not followed, so there is no pack to get.
        assertEquals(PackState.Why.Gone, why(run(store, moved("https://127.0.0.1:1/y", zip(good))).run()))
        assertNull(store.installed()); server?.close()
        assertNull(run(store, moved("/y", zip(good))).run())
        assertEquals(v.commit, store.installed()!!.commit)
    }

    @Test fun aStopWhileItWaitsEndsItAtOnceAndASecondStartsBesideIt() {
        val store = SlangPackStore(temp.newFolder())
        val sent = CountDownLatch(1); val go = CountDownLatch(1)
        val whole = zip(good)
        val first = run(store, serve(whole, holdAt = 100, go = go, sent = sent))
        var end: PackState? = PackState.Failed(PackState.Why.Gone)
        val t = Thread { end = first.run() }.apply { start() }
        assertTrue(sent.await(10, TimeUnit.SECONDS))
        assertTrue(first.stop())
        server!!.close()
        assertNull(run(store, serve(whole)).run())
        go.countDown()
        t.join(10_000)
        assertFalse(t.isAlive)
        assertEquals(PackState.Idle, end)
        assertEquals(v.commit, store.installed()!!.commit)
    }

    @Test fun aStopAtAnyStepLeavesNothingAndAfterTheLastStepIsTooLate() {
        val whole = zip(good)
        val url = serve(whole)
        // Stopped at each state it shows: the bytes, then the files.
        for (n in 0..2) {
            val root = temp.newFolder()
            val store = SlangPackStore(root)
            var seen = 0
            lateinit var r: SlangPackRun
            r = SlangPackRun(store, v, url, { Long.MAX_VALUE }, { true }, { null }) { if (seen++ == n) assertTrue(r.stop()) }
            assertEquals("state $n", PackState.Idle, r.run())
            assertNull(store.installed())
            assertEquals(0, root.list()!!.size)
        }
        val store = SlangPackStore(temp.newFolder())
        val r = run(store, url)
        assertNull(r.run())
        assertFalse(r.stop())
        assertNotNull(store.installed())
    }

    // ---- The pack itself, when SLANGPACK_ZIP names GitHub's zip of SlangPack.CURRENT

    @Test fun theRealPackIsTheVersionInTheApp() {
        val zip = System.getenv("SLANGPACK_ZIP")?.let(::File)
        assumeTrue(zip?.isFile == true)
        val now = SlangPack.CURRENT
        val dir = temp.newFolder()
        SlangPackZip.unpack(zip!!, dir, now, { true })
        val sizes = dir.walkTopDown().filter { it.isFile }.map { it.length() }.toList()
        assertEquals(now.onDisk, sizes.sumOf { (it + 4095) / 4096 * 4096 })
        assertEquals(now.folders, dir.walkTopDown().count { it.isDirectory })
        assertEquals(now.zip, zip.length())
        val list = SlangPackStore.index(dir)
        assertEquals(now.presets, list.size)
        val licences = SlangPackStore.licences(File("src/main/assets/slangpack-licences.tsv").readLines())
        assertEquals(now.noLicence, licences["none"]!!.size)
        assertEquals(now.notCommercial, licences["Creative Commons, not for commercial use"]!!.size)
        for (f in licences.values.flatten()) assertTrue(f, File(dir, f).isFile)
        println("PACK no passes: ${list.filter { it.passes == 0 }.map { it.rel }}")
        println("PACK passes: ${list.groupingBy { it.passes }.eachCount().toSortedMap()}")
        val pack = PackFiles(dir)
        var bytes = 0L
        val used = HashSet<String>()
        for (p in list) {
            val d = Slang.deps(p.rel, { pack.readText(it) }, { pack.exists(it) })
            if (d.missing.isNotEmpty()) println("PACK missing ${p.rel}: ${d.missing}")
            // Whatever a copied file builds on or includes is copied too, unless the pack itself hasn't got it.
            val have = d.files.toSet()
            for (f in d.files) if (!f.substringAfterLast('.').lowercase().let { it in setOf("png", "jpg", "jpeg", "bmp", "tga") }) for (l in pack.readText(f).orEmpty().lines().map { it.trim() }) {
                if (!l.startsWith("#reference") && !l.startsWith("#include")) continue
                val named = l.substringAfter(' ').trim().removePrefix("\"").substringBefore('"').trim()
                val at = Slang.resolve(Slang.folder(f), named) ?: continue
                if (pack.exists(at)) assertTrue("${p.rel}: $f names $at", at in have)
            }
            used += d.files
            bytes = maxOf(bytes, d.files.sumOf { pack.find(it)?.length() ?: 0L })
        }
        // Every one of them can be copied, the empty ones too.
        val out = File(dir.parentFile, "copied")
        for (f in used) assertTrue("copy $f", pack.copy(f, File(out, "one")))
        println("PACK files used by presets: ${used.size}")
        println("PACK biggest preset: $bytes bytes")
    }

    private companion object { const val TREE = "6bf21f4e29834eb5f680a8fc3d1279596ea1801d" }
}
