package com.joeysretro.joey64.achievements

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Badge downloads against a stand-in server on this computer. */
class BadgeSaverTest {
    @get:Rule val folder = TemporaryFolder()
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
    private val asked = CopyOnWriteArrayList<String>()
    private var status: (String) -> Int = { 200 }
    private var body = png
    private var retryAfter: String? = null
    private var hold: CountDownLatch? = null
    private val now = java.util.concurrent.atomic.AtomicLong(1_000_000)
    private val busy = AtomicInteger(); private val most = AtomicInteger()
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val threads = Executors.newCachedThreadPool()
    @Volatile private var online = true
    @Volatile private var free = Long.MAX_VALUE

    @Before fun start() {
        threads.execute { try { while (true) { val c = server.accept(); threads.execute { c.use(::answer) } } } catch (e: java.io.IOException) { /* stopped */ } }
    }
    @After fun stop() { server.close(); threads.shutdownNow() }

    private fun answer(c: Socket) {
        val lines = c.getInputStream().bufferedReader()
        val name = (lines.readLine() ?: return).split(' ')[1].substringAfterLast('/')
        while (!lines.readLine().isNullOrEmpty()) Unit
        most.accumulateAndGet(busy.incrementAndGet(), ::maxOf)
        val s = try {
            asked += name
            hold?.await(5, TimeUnit.SECONDS)
            Thread.sleep(3)
            status(name)
        } finally { busy.decrementAndGet() }
        val sent = if (s == 200) body else ByteArray(0)
        val wait = retryAfter?.takeIf { s == 429 }?.let { "Retry-After: $it\r\n" }.orEmpty()
        c.getOutputStream().run { write("HTTP/1.1 $s X\r\nContent-Length: ${sent.size}\r\n${wait}Connection: close\r\n\r\n".toByteArray()); write(sent); flush() }
    }

    private fun url(n: Any) = "http://127.0.0.1:${server.localPort}/Badge/$n.png"
    private val dir get() = File(folder.root, "badges")
    private fun files(n: Int = 3) = BadgeFiles(dir, { online }, now = { now.get() }, space = { free }, threads = n)
    private fun saver(files: BadgeFiles, games: Map<Long, List<Int>>, stamp: Long = 1, may: () -> Boolean = { true }) =
        BadgeSaver(File(folder.root, "saved.txt"), files, { games.keys.map { it to stamp } }, { id -> games.getValue(id).map { url(it) } }, may)
    private fun BadgeFiles.now(u: String, r: BadgeFiles.Rank = BadgeFiles.Rank.Shown) = get(u, r).get(5, TimeUnit.SECONDS)

    @Test fun everyGamesBadgesOnceTwoAtATimeAndSharedOnesNotAgain() {
        val f = files()
        val games = (1L..20L).associateWith { g -> (0 until 10).map { (g * 100 + it).toInt() } + 7 }
        val r = saver(f, games).run()
        assertEquals(BadgeSaver.Result(201, 20, 20, false, 0), r)
        assertEquals(201, asked.size)
        assertEquals(201, asked.toSet().size)
        assertTrue(most.get() <= 2)
        // A new start of the app: nothing is asked for, nor looked at.
        val again = BadgeSaver(File(folder.root, "saved.txt"), files(), { games.keys.map { it to 1L } }, { error("looked at") }, { true }).run()
        assertEquals(BadgeSaver.Result(0, 20, 20, false, 0), again)
        // Its set changed: only what's new.
        assertEquals(1, saver(files(), mapOf(1L to games.getValue(1L) + 999), stamp = 2).run().fetched)
    }

    @Test fun stopsForAGameAndGoesOnWhereItLeftOff() {
        var play = false
        val f = files()
        val games = (1L..5L).associateWith { g -> (0 until 6).map { (g * 100 + it).toInt() } }
        val s = saver(f, games) { if (asked.size >= 10) play = true; !play }
        val r = s.run()
        assertTrue(r.stopped)
        assertEquals(0L, r.againMs)
        assertTrue(asked.size in 10..11)
        assertEquals(30, r.fetched + saver(files(), games).run().fetched)
        assertEquals(30, asked.size)
    }

    @Test fun anOpenedGameGoesFirst() {
        val f = files()
        val s = saver(f, (1L..4L).associateWith { listOf(it.toInt() * 10) })
        s.first(3)
        s.run()
        assertEquals(listOf("30.png", "10.png", "20.png", "40.png"), asked.toList())
    }

    @Test fun waitsAsTheServerAsksAndLongerEachTime() {
        status = { 429 }; retryAfter = "120"
        val f = files()
        val s = saver(f, mapOf(1L to listOf(1, 2, 3, 4)))
        val r = s.run()
        assertTrue(r.stopped)
        assertTrue(r.againMs >= 119_000)
        val n = asked.size
        assertTrue(n <= 2)
        assertNull(f.now(url(9)))
        assertTrue(s.run().againMs > 0)
        assertEquals(n, asked.size)
        now.addAndGet(121_000); retryAfter = null
        assertTrue(s.run().againMs >= 60_000)
        now.addAndGet(3_600_000); status = { 200 }
        assertEquals(4, s.run().fetched)
    }

    @Test fun aBadgeTheServerDoesntHaveIsntAskedForAgain() {
        status = { if (it == "2.png") 404 else 200 }
        val f = files()
        assertEquals(BadgeSaver.Result(2, 1, 1, false, 0), saver(f, mapOf(1L to listOf(1, 2, 3))).run())
        assertNull(f.now(url(2)))
        assertEquals(3, asked.size)
    }

    @Test fun withoutAConnectionNothingIsTried() {
        online = false
        val f = files()
        for (r in BadgeFiles.Rank.entries) assertNull(f.now(url(1), r))
        assertTrue(asked.isEmpty())
        online = true
        assertTrue(f.now(url(1))!!.isFile)
    }

    @Test fun theLastFreeSpaceIsLeftAlone() {
        free = BadgeFiles.SPARE_BYTES - 1
        val f = files()
        assertEquals(0, saver(f, mapOf(1L to listOf(1))).run().fetched)
        assertNull(f.now(url(1), BadgeFiles.Rank.Set))
        assertTrue(asked.isEmpty())
        assertTrue(f.now(url(1))!!.isFile) // on screen
    }

    @Test fun whatsOnScreenGoesBeforeTheRest() {
        val gate = CountDownLatch(1); hold = gate
        val f = files(1)
        f.get(url("first"), BadgeFiles.Rank.Set)
        while (asked.isEmpty()) Thread.sleep(2)
        val rest = listOf(f.get(url("back"), BadgeFiles.Rank.Background), f.get(url("set1"), BadgeFiles.Rank.Set), f.get(url("set2"), BadgeFiles.Rank.Set))
        f.get(url("row"), BadgeFiles.Rank.Shown)
        f.get(url("set2"), BadgeFiles.Rank.Shown) // scrolled to
        gate.countDown()
        rest.forEach { it.get(5, TimeUnit.SECONDS) }
        assertEquals(listOf("first", "set2", "row", "set1", "back"), asked.map { it.removeSuffix(".png") })
    }

    @Test fun aSignInPageIsNotKeptAsABadge() {
        body = "<html>Welcome to our Wi-Fi</html>".toByteArray()
        val f = files()
        assertNull(f.now(url(1)))
        assertTrue(dir.list().orEmpty().isEmpty())
        body = png
        assertArrayEquals(png, f.now(url(1))!!.readBytes())
    }

    @Test fun mainSetEarnedVersionsAndTheIcon() {
        val game = """{"badge":"https://x/Images/i.png","sets":[{"id":14},{"id":20}]}"""
        val list = """[{"id":1,"set":14,"badge":"https://x/Badge/1.png","badgeLocked":"https://x/Badge/1_lock.png","sectionType":1},
            {"id":2,"set":20,"badge":"https://x/Badge/2.png","sectionType":1},{"id":3,"set":14,"badge":"https://x/Badge/3.png","sectionType":4},
            {"id":${RaAchievement.WARNING_ID},"set":14,"badge":"https://x/Badge/0.png","sectionType":1}]"""
        assertEquals(listOf("https://x/Images/i.png", "https://x/Badge/1.png"), BadgeSaver.urls(game, list))
        assertTrue(BadgeSaver.urls("{", "[").isEmpty())
    }

    @Test fun greyIsFlatWhereTheBadgeIsAndKeepsItsClearPixels() {
        val px = IntArray(9) { 0xFF808080.toInt() }.also { it[4] = 0x00FFFFFF }
        val g = BadgeFiles.grey(px, 3)
        assertEquals(0, g[4] ushr 24)
        val white = BadgeFiles.grey(IntArray(9) { -1 }, 3)
        assertTrue(white.all { it and 255 in 208..210 && it ushr 24 == 255 })
        assertTrue(BadgeFiles.grey(IntArray(9) { 0xFF000000.toInt() }, 3).all { it and 255 == 45 })
        assertFalse(BadgeFiles.isPicture("<html>".toByteArray()))
    }
}
