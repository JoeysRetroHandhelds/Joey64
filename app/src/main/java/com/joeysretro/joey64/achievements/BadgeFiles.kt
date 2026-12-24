package com.joeysretro.joey64.achievements

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CompletableFuture
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * The badge folder and the one queue every badge download goes through: a file is fetched once at a time, what's on
 * screen goes before a game's whole set, and that before the background download. Without a connection nothing is tried.
 * Kept apart from Android for tests.
 */
internal class BadgeFiles(
    private val dir: File, private val online: () -> Boolean, private val log: (String) -> Unit = {},
    private val agent: () -> String = { "Joey64" }, private val now: () -> Long = System::currentTimeMillis,
    private val space: () -> Long = { dir.apply { mkdirs() }.usableSpace }, threads: Int = 3,
) {
    /** In the order they go. [Shown]: a row or a pop-up waits for it. */
    enum class Rank { Shown, Set, Background }

    private inner class Job(val name: String, val url: String, @Volatile var rank: Rank, val seq: Long) : Runnable, Comparable<Job> {
        val file = CompletableFuture<File?>()
        override fun compareTo(other: Job) = compareValuesBy(this, other, { it.rank }, { it.seq })
        override fun run() {
            val f = try { if (may(rank)) download(url, name) else null } catch (e: Throwable) { null }
            synchronized(jobs) { jobs.remove(name) }
            file.complete(f)
        }
    }

    private val jobs = HashMap<String, Job>()
    private val order = AtomicLong()
    private val queue = PriorityBlockingQueue<Runnable>()
    private val pool = ThreadPoolExecutor(threads, threads, 0, TimeUnit.MILLISECONDS, queue) { r -> Thread(r, "ra-badges").apply { isDaemon = true } }
        .apply { prestartAllCoreThreads() }
    /** Files the server says it doesn't have: not asked for again in this run of the app. */
    private val gone = java.util.Collections.synchronizedSet(HashSet<String>())
    @Volatile private var busyUntil = 0L
    private var busyFor = 0L

    fun kept(url: String): File? = fileName(url)?.let { File(dir, it) }?.takeIf { it.isFile && it.length() > 0 }
    fun gone(url: String): Boolean = fileName(url).let { it == null || it in gone }

    /** How long the server asked to be left alone for, in ms; 0 when it didn't. */
    fun busyMs(): Long = (busyUntil - now()).coerceAtLeast(0)
    fun hasSpace(): Boolean = space() >= SPARE_BYTES

    private fun may(rank: Rank) = busyMs() == 0L && online() && (rank == Rank.Shown || hasSpace())

    /** The kept file, or its download; null comes at once when it can't be tried now. */
    fun get(url: String, rank: Rank): java.util.concurrent.Future<File?> {
        kept(url)?.let { return CompletableFuture.completedFuture(it) }
        val name = fileName(url)
        if (name == null || name in gone || !may(rank)) return CompletableFuture.completedFuture(null)
        synchronized(jobs) {
            jobs[name]?.let { job ->
                // Waiting behind others and now on screen: it moves up.
                if (rank < job.rank && queue.remove(job)) { job.rank = rank; queue.add(job) }
                return job.file
            }
            return Job(name, url, rank, order.incrementAndGet()).also { jobs[name] = it; pool.execute(it) }.file
        }
    }

    private fun download(url: String, name: String): File? {
        kept(url)?.let { return it }
        try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", agent())
            val status = c.responseCode
            if (status != 200) {
                c.errorStream?.use { it.readBytes() }
                if (status == 404 || status == 410) gone += name
                if (status == 429 || status >= 500) busy(c.getHeaderField("Retry-After")?.trim()?.toLongOrNull())
                log("badge not fetched ($name): answered $status")
                return null
            }
            val bytes = c.inputStream.use { it.readBytes() }
            // A Wi-Fi sign-in page answers 200 too, and a kept file is taken as right for good.
            if (!isPicture(bytes)) { log("badge not fetched ($name): not a picture"); return null }
            synchronized(this) { busyFor = 0 }
            dir.mkdirs()
            val tmp = File(dir, "$name.tmp")
            val f = File(dir, name)
            try {
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) return null }
            } finally { tmp.delete() }
            return f
        } catch (e: Exception) {
            log("badge not fetched ($name): ${e.javaClass.simpleName}")
            return null
        }
    }

    /** Too many requests, or the server is in trouble: nothing is asked for a while, longer each time it says so again. */
    @Synchronized private fun busy(retryAfterSeconds: Long?) {
        if (busyMs() > 0) return // the other downloads of the same moment
        busyFor = (if (busyFor == 0L) BUSY_FIRST_MS else busyFor * 2).coerceAtMost(BUSY_MOST_MS)
        val asked = (retryAfterSeconds ?: 0).coerceIn(0, 24 * 3600) * 1000
        busyUntil = now() + maxOf(busyFor, asked)
    }

    companion object {
        /** Whole sets stop here, so badges never take the storage's last free space. */
        const val SPARE_BYTES = 500L * 1024 * 1024
        private const val BUSY_FIRST_MS = 30_000L
        private const val BUSY_MOST_MS = 30 * 60_000L

        /** "https://media.retroachievements.org/Badge/12345.png" -> "Badge_12345.png"; null for anything else. */
        fun fileName(url: String): String? {
            if (!url.startsWith("https://") && !url.startsWith("http://")) return null
            val path = url.substringAfter("://").substringAfter('/', "").substringBefore('?')
            if (path.isEmpty()) return null
            val name = path.split('/').filter { it.isNotEmpty() }.takeLast(2).joinToString("_")
            return name.takeIf { Regex("""[A-Za-z0-9_.\-]+""").matches(it) && !it.contains("..") }
        }

        fun isPicture(b: ByteArray): Boolean {
            fun starts(vararg v: Int) = b.size > v.size && v.indices.all { b[it] == v[it].toByte() }
            return starts(0x89, 0x50, 0x4E, 0x47) || starts(0xFF, 0xD8, 0xFF) || starts(0x47, 0x49, 0x46) || starts(0x52, 0x49, 0x46, 0x46)
        }

        /**
         * RetroAchievements makes a locked badge from the earned one: grey, less contrast, a light blur (measured on four
         * pairs 2026-12-23: 0.2 to 1.2 of 255 off on average). [px] is ARGB, [w] wide.
         */
        fun grey(px: IntArray, w: Int): IntArray {
            val h = px.size / w
            val y = IntArray(px.size) { val p = px[it]; (299 * (p shr 16 and 255) + 587 * (p shr 8 and 255) + 114 * (p and 255)) / 1000 }
            return IntArray(px.size) { i ->
                val cx = i % w; val cy = i / w
                var sum = 0
                for (dy in -1..1) for (dx in -1..1)
                    sum += y[(cy + dy).coerceIn(0, h - 1) * w + (cx + dx).coerceIn(0, w - 1)] * (2 - dx * dx) * (2 - dy * dy)
                val v = (sum / 16f * 0.64f + 45.9f).toInt().coerceIn(0, 255)
                (px[i] and 0xFF000000.toInt()) or (v shl 16) or (v shl 8) or v
            }
        }
    }
}
