package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.TextureDestination

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A PNG pack waiting to be converted, with the library game it's for. */
data class TexJob(val pack: TexPack, val romName: String, val save: String?, val title: String)

/**
 * What the conversion is doing, as TexConvertService writes it to `status.json` for the screens in Joey64's own
 * process. [cur] is the pack on now (null: none); it's only current while [at] is recent (the service writes at least
 * every few seconds, waiting included), so a killed service doesn't leave a bar standing.
 */
data class TexConvStatus(
    val cur: Cur?,
    /** Packs after [cur] in this run. */
    val after: Int,
    /** Packs waiting for room, by id: needed and free bytes. */
    val room: Map<String, Pair<Long, Long>>,
    /** Packs that couldn't be converted this run, by id: why (saved as reason codes). */
    val failed: Map<String, TexFail>,
    val at: Long,
) {
    /**
     * [step] 1 copies (bytes), 2 makes the pack file (textures), 3 makes the pack file from a .htc (its one step, bytes
     * read), 4 takes a pack out of a .zip or .7z (bytes; queue 5t), 5 copies a .hts in (bytes; queue 5ad); [playing] is
     * the game being played while it waits.
     */
    data class Cur(val id: String, val shown: String, val step: Int, val done: Long, val total: Long, val playing: String?) {
        val percent get() = if (total <= 0) 0 else ((done * 100) / total).toInt().coerceIn(0, 99)
    }

    /** Still being written (the service is alive). */
    val fresh get() = System.currentTimeMillis() - at < STALE_MS

    fun toJson(): JSONObject = JSONObject().put("at", at).put("after", after)
        .put("cur", cur?.let { JSONObject().put("id", it.id).put("shown", it.shown).put("step", it.step).put("done", it.done).put("total", it.total).put("playing", it.playing) })
        .put("room", JSONObject().also { o -> room.forEach { (k, v) -> o.put(k, JSONArray().put(v.first).put(v.second)) } })
        .put("failed", JSONObject(failed.mapValues { it.value.encode() } as Map<*, *>))

    companion object {
        const val STALE_MS = 15_000L

        fun of(o: JSONObject): TexConvStatus = TexConvStatus(
            o.optJSONObject("cur")?.let { c -> Cur(c.getString("id"), c.optString("shown"), c.optInt("step", 1), c.optLong("done"), c.optLong("total"),
                c.optString("playing").takeIf { it.isNotEmpty() && !c.isNull("playing") }) },
            o.optInt("after"),
            o.optJSONObject("room")?.let { r -> r.keys().asSequence().associateWith { k -> r.getJSONArray(k).let { it.getLong(0) to it.getLong(1) } } } ?: emptyMap(),
            o.optJSONObject("failed")?.let { f -> f.keys().asSequence().mapNotNull { k -> TexFail.read(f.getString(k))?.let { k to it } }.toMap() } ?: emptyMap(),
            o.optLong("at"))

        fun read(store: TexPackStore): TexConvStatus? = StoreFiles.readJson(store.statusFile)?.let { try { of(it) } catch (e: Exception) { null } }
    }
}

/**
 * Converts PNG packs in the background (2026-11-15, mockup texpacks4): copies a pack's PNGs into Joey64's
 * storage (picking up where it left off), then has the core make the .hts from them (TexBuild), one pack at a time,
 * outside play. A foreground service in its own process (:texconv), so it goes on after the user leaves Joey64 and a
 * crash in it never takes a game down; its notification shows how far it is. While a game is played (the game screen
 * writes TexPackStore.playingFile) it waits where it is. A pack with no room waits for room (tried again when Joey64
 * next opens) instead of failing. Started by TexConvert.kick from Joey64's screens.
 */
class TexConvertService : Service() {
    // Its notification's words: English plurals and digits where there's no translation (AppLanguage, issue #10).
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(com.joeysretro.joey64.launcher.text.AppLanguage.wrap(base))
    }

    private var worker: Thread? = null
    private lateinit var store: TexPackStore
    private lateinit var nm: NotificationManager
    private var wake: PowerManager.WakeLock? = null

    @Volatile private var status = TexConvStatus(null, 0, emptyMap(), emptyMap(), 0)
    private var lastWrite = 0L
    private var lastNote = 0L
    private var lastPlayCheck = 0L
    private var playingTitle: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    /** Android's time limit for this kind of service ran out (release audit 2026-11-17): the worker stops at its next step. */
    private class TimedOut : RuntimeException()
    /** The pack being converted was removed (audit 0.2.9): it stops at its next step; TexPackStore.tidy deletes what it wrote. */
    private class Removed : RuntimeException()
    /** The pack on now, for the notifications (audit 0.2.9: they looked it up in the library database every second). */
    @Volatile private var curJob: TexJob? = null
    /** The newest start command, and the one the worker had seen when it last read the list (audit 0.2.9 [runAll]). */
    private var lastStart = 0
    @Volatile private var startSeen = 0
    /** Failures tried again at the next run (the file or storage, not the pack); the rest are kept ([TexPackStore.noteFailure]). */
    @Volatile private var timedOut = false

    /**
     * Android 15+: a dataSync foreground service has 6 hours a day, and one still running a few seconds after this call
     * ends the app with an error (the converter waits while a game is played, so a long session could reach it). It stops
     * here: the copy picks up where it left off and Joey64's screens start it again when there's time (TexConvert.kick;
     * startForeground's refusal, out of time, is already caught).
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        JLog.w(TAG, "texture packs: Android's background time for today ran out, stopping (goes on later)")
        timedOut = true
        wake?.let { if (it.isHeld) it.release() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        // The core's build (step 2) can't be stopped from inside: it ignores its callback's answer. This process
        // (:texconv) holds nothing else, so it ends here; the unfinished .hts isn't whole, so the next run makes it again
        // from the PNG copy (GLideNHQ clears a cache it can't load when the PNG folder is there).
        if (building) {
            JLog.w(TAG, "texture packs: the pack file was being made; this process ends so it stops")
            JLog.flush()
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
    @Volatile private var building = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        store = TexPackStore(applicationContext) { TextureDestination.current(noBackupFilesDir) }
        nm = getSystemService(NotificationManager::class.java)
        channel()
        val first = note(getString(R.string.texpack_model_note_converting), getString(R.string.texpack_model_note_getting_ready), null, ongoing = true)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(RUNNING_ID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(RUNNING_ID, first)
        } catch (e: Exception) {
            JLog.e(TAG, "texture packs: can't run in the background: $e"); stopSelf(); return START_NOT_STICKY
        }
        synchronized(this) {
            lastStart = startId
            if (worker == null) worker = Thread({ runAll() }, "texconv").apply { priority = Thread.MIN_PRIORITY; start() }
        }
        return START_NOT_STICKY
    }

    private fun runAll() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        val done = HashSet<String>()
        val room = HashMap<String, Pair<Long, Long>>()
        val failed = HashMap<String, TexFail>()
        val ready = ArrayList<TexJob>()
        try {
            while (!timedOut) {
                synchronized(this) { startSeen = lastStart }
                val jobs = TexConvert.pending(applicationContext, store).filter { it.pack.id !in done }
                val job = jobs.firstOrNull() ?: break
                done.add(job.pack.id)
                store.lastingFailure(job.pack)?.let { why ->
                    failed[job.pack.id] = why
                    JLog.i(TAG, "texture packs: ${job.pack.shown} not tried again: $why (Remove and Add it to try again)")
                    continue
                }
                val (need, free) = store.room(job.pack)
                // A pack that plays already doesn't wait for room for its LZ4 pass: it's skipped until there is room.
                if (free < need && store.needsRepack(job.pack)) {
                    JLog.i(TAG, "texture packs: ${job.pack.shown} LZ4 pass skipped: needs ${TexPacks.sizeLabel(need)}, ${TexPacks.sizeLabel(free)} free")
                    continue
                }
                if (free < need) {
                    JLog.w(TAG, "texture packs: ${job.pack.shown} waits for room: needs ${TexPacks.sizeLabel(need)}, ${TexPacks.sizeLabel(free)} free")
                    room[job.pack.id] = need to free
                    publish(status.copy(cur = null, room = room.toMap()), force = true)
                    continue
                }
                failed.remove(job.pack.id)
                // One pack's crash (an out-of-memory error unpacking a .7z) ends only that pack (audit 0.2.9): it ended the
                // run before, unrecorded, and came first again next time, so the packs after it never went.
                // A pack made before the LZ4 pass gets only that pass, and no "is ready" note after it.
                val onlyLz4 = store.isConverted(job.pack)
                curJob = job
                val why = try { convert(job, jobs.size - 1, room, failed) } catch (e: TimedOut) { throw e } catch (e: Removed) {
                    JLog.i(TAG, "texture packs: ${job.pack.shown} was removed, stopped"); store.tidy(); continue
                } catch (e: Throwable) {
                    JLog.e(TAG, "texture packs: ${job.pack.shown} stopped: $e"); TexFail.crashed(e)
                } finally { curJob = null }
                // Removed meanwhile (a step that swallows [hold]'s Removed comes back with a reason): nothing is noted.
                if (!stillListed(job)) { JLog.i(TAG, "texture packs: ${job.pack.shown} was removed, stopped"); store.tidy(); continue }
                // Its grant is given back by Joey64's own process (TexConvert.kick), which reads the settings fresh.
                if (why == null) { if (!onlyLz4) ready.add(job); store.noteFailure(job.pack, null) }
                else {
                    failed[job.pack.id] = why
                    // What was made so far goes: it holds the storage full, and the next try needs the whole pack's room again.
                    if (why.reason == TexFail.Reason.NoRoom && !store.isConverted(job.pack)) store.convDir(job.pack).deleteRecursively()
                    if (!why.reason.retried) store.noteFailure(job.pack, why)
                    JLog.w(TAG, "texture packs: ${job.pack.shown} not converted: $why")
                }
            }
        } catch (e: TimedOut) {
            JLog.i(TAG, "texture packs: stopped for Android's time limit")
        } catch (e: Throwable) {
            JLog.e(TAG, "texture packs: conversion stopped: $e")
        } finally {
            publish(TexConvStatus(null, 0, room.toMap(), failed.toMap(), System.currentTimeMillis()), force = true)
            wake?.let { if (it.isHeld) it.release() }
            stopForeground(STOP_FOREGROUND_REMOVE)
            for (j in ready) nm.notify(resultId(j.pack.id), note(getString(R.string.texpack_model_note_ready, j.pack.shown), getString(R.string.texpack_model_note_ready_text), null, ongoing = false, job = j))
            for ((id, r) in room) TexConvert.jobFor(applicationContext, id)?.let { j ->
                nm.notify(resultId(id), note(getString(R.string.texpack_model_note_room, j.pack.shown),
                    getString(R.string.texpack_model_note_room_text, TexPacks.sizeLabel(r.first), TexPacks.sizeLabel(r.second)), null, ongoing = false, job = j))
            }
            // A start that came after the list was last read (a pack added as this run ended) gets a run of its own
            // (audit 0.2.9: it was taken by this run and lost).
            synchronized(this) {
                if (lastStart != startSeen && !timedOut) {
                    JLog.i(TAG, "texture packs: asked again as the run ended, going on")
                    try {
                        val n = note(getString(R.string.texpack_model_note_converting), getString(R.string.texpack_model_note_getting_ready), null, ongoing = true)
                        if (Build.VERSION.SDK_INT >= 29) startForeground(RUNNING_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                        else startForeground(RUNNING_ID, n)
                        worker = Thread({ runAll() }, "texconv").apply { priority = Thread.MIN_PRIORITY; start() }
                    } catch (e: Exception) { JLog.e(TAG, "texture packs: can't go on: $e"); worker = null; stopSelfResult(lastStart) }
                // With the last start's id: a start Android has issued but not yet delivered keeps the service (audit
                // 0.2.10 Low 3: a plain stopSelf() could stop it under that start's new worker).
                } else { worker = null; stopSelfResult(lastStart) }
            }
        }
    }

    /** [job]'s pack is still on the list (not removed while it was converted). */
    private fun stillListed(job: TexJob) = store.index()?.any { it.id == job.pack.id } != false

    /**
     * One pack: made ([make]: copy, then build), then moved to the picked data folder's textures/ ([keep], 2026-12-07).
     * Null when it's ready, else why not.
     */
    private fun convert(job: TexJob, after: Int, room: Map<String, Pair<Long, Long>>, failed: Map<String, TexFail>): TexFail? {
        // A move back to app storage can drop the destination between pending() and
        // this job. An already finished conversion stays playable without another build.
        if (!store.isConverted(job.pack) || (store.needsRepack(job.pack) && !store.needsKeep(job.pack)))
            make(job, after, room, failed)?.let { return it }
        if (!store.needsKeep(job.pack)) return null
        val lease = TextureDestination.acquire(noBackupFilesDir) ?: return TexFail(TexFail.Reason.NotCopied)
        return lease.use { keep(job, after, room, failed) }
    }

    /**
     * [job]'s made .hts copied from conv/ to the data folder's textures/ (checked as it's written: FileCopy), waiting while
     * a game is played; then the list plays it from there and the conv/ copy goes. Step 5's words ("Copying"). A copy that
     * fails (the folder full or gone) leaves the pack playing from conv/, tried again next run.
     */
    private fun keep(job: TexJob, after: Int, room: Map<String, Pair<Long, Long>>, failed: Map<String, TexFail>): TexFail? {
        val p = job.pack
        val hts = store.converted(p) ?: return null
        val tree = TextureDestination.current(noBackupFilesDir) ?: return null
        val folder = com.joeysretro.joey64.launcher.storage.DataFolder.of(applicationContext, tree)
        if (folder.isInternal) return null
        val total = hts.length()
        fun cur(done: Long) = TexConvStatus.Cur(p.id, p.shown, 5, done, total, playingTitle)
        publish(TexConvStatus(cur(0), after, room, failed, 0), force = true)
        awake(true)
        hold(job, after)
        if (timedOut) throw TimedOut()
        val space = folder.space
        com.joeysretro.joey64.launcher.storage.DataFolderRules.hideFromGallery(space, listOf(com.joeysretro.joey64.launcher.storage.DataKind.Textures))
        val dir = com.joeysretro.joey64.launcher.storage.DataKind.Textures.dir
        val local = com.joeysretro.joey64.launcher.storage.DirSpace(hts.parentFile!!)
        val name = try {
            store.keptName(space, p, total) { n -> com.joeysretro.joey64.launcher.storage.FileCopy.sameContent(local, listOf(hts.name), space, listOf(dir, n)) }
        } catch (e: Exception) { JLog.w(TAG, "texture packs: can't read the data folder's textures/: $e"); return TexFail(TexFail.Reason.NotCopied) }
        val t0 = System.currentTimeMillis()
        if (!space.exists(listOf(dir, name))) {
            var done = 0L
            val ok = try {
                java.io.FileInputStream(hts).use { raw ->
                    val counted = object : java.io.FilterInputStream(raw) {
                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            val n = super.read(b, off, len)
                            if (n > 0) {
                                val before = done shr 24
                                done += n
                                if (done shr 24 != before) { publish(status.copy(cur = cur(done))); hold(job, after); if (timedOut) throw TimedOut() }
                            }
                            return n
                        }
                    }
                    com.joeysretro.joey64.launcher.storage.FileCopy.createChecked(counted, space, listOf(dir, name))
                }
            } catch (e: TimedOut) { throw e } catch (e: Removed) { throw e } catch (e: Exception) {
                JLog.w(TAG, "texture packs: moving ${p.shown} to the data folder: $e"); false }
            if (!ok) { JLog.w(TAG, "texture packs: ${p.shown} couldn't be copied to the data folder, it plays from Joey64's storage meanwhile"); return TexFail(TexFail.Reason.NotCopied) }
        }
        // A game started meanwhile keeps the file it opened (deleted under it, it stays readable until it's closed).
        hold(job, after)
        // Listing and publication may disagree. A competing file must never count as our pack.
        if (!keptPackMatches(hts, total, space, name)) return TexFail(TexFail.Reason.NotCopied)
        hold(job, after)
        if (timedOut) throw TimedOut()
        if (!store.markKept(p, name, total, space)) return TexFail(TexFail.Reason.NotCopied)
        JLog.i(TAG, "texture packs: ${p.shown} in the data folder (${TexPacks.sizeLabel(total)}) in ${(System.currentTimeMillis() - t0) / 1000} s")
        return null
    }

    /** One pack: copy, then build. Null when it's made, else why not. */
    private fun make(job: TexJob, after: Int, room: Map<String, Pair<Long, Long>>, failed: Map<String, TexFail>): TexFail? {
        val p = job.pack
        fun cur(step: Int, done: Long, total: Long) = TexConvStatus.Cur(p.id, p.shown, step, done, total, playingTitle)
        if (store.needsRepack(p)) return repackOnly(job, after, room, failed)
        nm.cancel(resultId(p.id)) // a note from an earlier conversion of this pack ("is ready") no longer holds
        if (p.copies) return copyIn(job, after, room, failed)
        if (p.takenOut) return takeOut(job, after, room, failed)
        if (p.htc) return convertHtc(job, after, room, failed)
        publish(TexConvStatus(cur(1, 0, p.size), after, room, failed, 0), force = true)
        awake(true)
        val copied = if (p.archiveUri != null) pngsFromArchive(job, after) { d, t -> publish(status.copy(cur = cur(1, d, t))) }
            else store.copyPngs(p, job.romName, { d, t -> publish(status.copy(cur = cur(1, d, t))) }, { hold(job, after); if (timedOut) throw TimedOut() })
        if (timedOut) throw TimedOut()
        if (copied.why != null) return copied.why
        // Step 2: the core makes the .hts, outside play.
        val core = TexBuild.corePath(applicationContext)
        if (!TexBuild.supported(core)) {
            // An older core: the game makes it at its next start, as before.
            JLog.w(TAG, "texture packs: this core can't make packs outside play; ${p.shown} is made at the game's next start")
            store.markCopied(p)
            return null
        }
        hold(job, after)
        if (timedOut) throw TimedOut()
        publish(status.copy(cur = cur(2, 0, copied.pngs.toLong())), force = true)
        val t0 = System.currentTimeMillis()
        building = true
        var short = false // the storage ran out on the way: tried again when there is room
        val n = try {
            TexBuild.build(core, store.convDir(p).path, job.romName) { k ->
                if (store.freeSpace() < TexArchives.MIN_ROOM) short = true
                publish(status.copy(cur = cur(2, k.toLong(), copied.pngs.toLong())))
                hold(job, after)
            }
        } finally { building = false }
        if (timedOut) throw TimedOut()
        val hts = store.converted(p)
        if (short && (n <= 0 || hts == null || !TexPacks.htsLoads(hts))) return TexArchives.NO_ROOM
        if (n <= 0 || hts == null || !TexPacks.htsLoads(hts)) return TexFail(TexFail.Reason.NotMade)
        store.dropPngs(p)
        JLog.i(TAG, "texture packs: ${p.shown} made into ${hts.name} (${TexPacks.sizeLabel(hts.length())}, $n textures) in ${(System.currentTimeMillis() - t0) / 1000} s")
        repack(job, after, hts)
        return null
    }

    /** A pack made before the LZ4 pass: only that pass (it plays meanwhile, from the copy as it was). */
    private fun repackOnly(job: TexJob, after: Int, room: Map<String, Pair<Long, Long>>, failed: Map<String, TexFail>): TexFail? {
        val p = job.pack
        val hts = store.converted(p) ?: return null
        publish(TexConvStatus(TexConvStatus.Cur(p.id, p.shown, 3, 0, hts.length(), playingTitle), after, room, failed, 0), force = true)
        awake(true)
        repack(job, after, hts)
        return null
    }

    /**
     * Research idea 2 (2026-12-07): [hts]'s entries written again with LZ4 by the core's joey64_texpack_repack (zlib took
     * 2-5x as long to unpack in play: Odin 3 Portal 1,224 against 5,974 MB/s, worst entry 9.3 against 1.7 ms), into
     * `<name>.lz4tmp` beside it, checked, then renamed over it. A pass cut short goes on from its last save point
     * (`<name>.lz4note`, the core's; it checks both). Any failure keeps [hts] as it was. Marked `lz4` either way
     * (with how it went), so each pack gets the pass once, or again when it was cut short ([TexRepack]).
     * A game playing it meanwhile keeps the file it opened.
     */
    private fun repack(job: TexJob, after: Int, hts: File) {
        val p = job.pack
        val total = hts.length()
        // Copy-in may have consumed the remaining headroom. Leave a
        // playable copy without a failed-attempt marker and retry later.
        val tmp = TexRepack.copyOf(hts)
        val note = TexRepack.noteOf(hts)
        if (!LegacyHts.room(TexRepack.room(total, tmp.length()), hts.parentFile?.usableSpace ?: 0L)) return
        store.dropRepackParts(p, listOf(tmp, note)) // a pass of the pack under another name
        fun cur(done: Long) = TexConvStatus.Cur(p.id, p.shown, 3, done, total, playingTitle)
        publish(status.copy(cur = cur(0)), force = true)
        hold(job, after)
        if (timedOut) throw TimedOut()
        val core = TexBuild.corePath(applicationContext)
        val t0 = System.currentTimeMillis()
        // "trying" until it comes back; one that doesn't is looked at at the next start (endStoppedRepack).
        val before = store.repackMarker(p)
        store.markRepacked(p, TexRepack.trying(before, android.os.Process.myPid(), TexRepack.savedBytes(note)))
        val stats = LongArray(5)
        building = true
        val n = try {
            TexBuild.repack(core, hts.path, tmp.path, note.path, stats) { kb ->
                publish(status.copy(cur = cur(kb.toLong() shl 10)))
                hold(job, after)
            }
        } finally { building = false }
        // Android's time limit: the pass goes on next time.
        if (timedOut) {
            if (before == null) File(store.convDir(p), "lz4").delete() else store.markRepacked(p, before)
            throw TimedOut()
        }
        val s = (System.currentTimeMillis() - t0) / 1000
        val how = when {
            n == -1 -> "no call in this core"
            n == -2 -> "core not opened"
            n <= 0 -> "not made"
            !TexPacks.htsLoads(tmp) -> "doesn't load"
            !tmp.renameTo(hts) -> "not renamed"
            else -> null
        }
        store.dropRepackParts(p)
        if (how != null) {
            JLog.w(TAG, "texture packs: ${p.shown} kept as it was, LZ4 pass: $how ($s s)")
            store.markRepacked(p, "kept: $how")
            return
        }
        JLog.i(TAG, "texture packs: ${p.shown} LZ4 pass: ${TexPacks.sizeLabel(total)} -> ${TexPacks.sizeLabel(hts.length())}, $n textures, $s s" +
            (if (stats[0] > 0) "; went on from ${stats[0]} textures (${TexPacks.sizeLabel(stats[1])}, checked in ${stats[2]} ms)" else "") +
            "; ${stats[3]} save points, ${stats[4]} ms")
        store.markRepacked(p, "lz4 $n")
    }

    /**
     * A .htc (queue 5ab): the core reads it through the folder's grant (/proc/self/fd) and writes
     * `conv/<key>/<romName>_HIRESTEXTURES.hts` entry by entry; one step, waiting while a game is played. One in a .zip or
     * .7z (queue 5t) is taken out first (`conv/<key>/source.htc`) and that copy deleted after.
     */
    private fun convertHtc(job: TexJob, after: Int, room: Map<String, Pair<Long, Long>>, failed: Map<String, TexFail>): TexFail? {
        val p = job.pack
        fun cur(done: Long) = TexConvStatus.Cur(p.id, p.shown, 3, done, p.size, playingTitle)
        val core = TexBuild.corePath(applicationContext)
        val dir = store.convDir(p)
        val source = File(dir, "source.htc")
        if (p.archiveUri != null) {
            takeOutEntry(job, after, room, failed, source)?.let { return it }
        } else dir.deleteRecursively()
        publish(TexConvStatus(cur(0), after, room, failed, 0), force = true)
        awake(true)
        hold(job, after)
        if (timedOut) throw TimedOut()
        dir.mkdirs()
        dir.listFiles()?.forEach { if (it != source) it.deleteRecursively() }
        val out = File(dir, job.romName + TexPacks.SUFFIX)
        val pfd = try {
            if (p.archiveUri != null) android.os.ParcelFileDescriptor.open(source, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            else contentResolver.openFileDescriptor(android.net.Uri.parse(p.id), "r")
        } catch (e: Exception) { null } ?: return TexFail(TexFail.Reason.Unreadable)
        val t0 = System.currentTimeMillis()
        building = true
        var short = false
        val n = try {
            pfd.use { fd ->
                TexBuild.htc(core, "/proc/self/fd/${fd.fd}", out.path) { kb ->
                    if (store.freeSpace() < TexArchives.MIN_ROOM) short = true
                    publish(status.copy(cur = cur(kb.toLong() shl 10)))
                    hold(job, after)
                }
            }
        } finally { building = false }
        if (timedOut) throw TimedOut()
        source.delete()
        if (n == -1) return TexFail(TexFail.Reason.NoHtc)
        if (short && (n <= 0 || !out.isFile || !TexPacks.htsLoads(out))) return TexArchives.NO_ROOM
        if (n <= 0 || !out.isFile || !TexPacks.htsLoads(out)) { dir.deleteRecursively(); return TexFail(TexFail.Reason.NotMade) }
        JLog.i(TAG, "texture packs: ${p.shown} (${p.file}) made into ${out.name} (${TexPacks.sizeLabel(out.length())}, $n textures) in ${(System.currentTimeMillis() - t0) / 1000} s")
        repack(job, after, out)
        return null
    }

    /** A .hts in a .zip or .7z (queue 5t): taken out once as `conv/<key>/<romName>_HIRESTEXTURES.hts`; one step. */
    private fun takeOut(job: TexJob, after: Int, room: Map<String, Pair<Long, Long>>, failed: Map<String, TexFail>): TexFail? {
        val p = job.pack
        val out = File(store.convDir(p), job.romName + TexPacks.SUFFIX)
        val t0 = System.currentTimeMillis()
        takeOutEntry(job, after, room, failed, out)?.let { return it }
        // Loads whole, not only a header (audit 0.2.9): a file cut after its header passed, and its pick was given back.
        if (!TexPacks.htsLoads(out)) { store.convDir(p).deleteRecursively(); return TexFail(TexFail.Reason.NotWhole) }
        JLog.i(TAG, "texture packs: ${p.shown} taken out of ${p.archive} (${TexPacks.sizeLabel(out.length())}) in ${(System.currentTimeMillis() - t0) / 1000} s")
        repack(job, after, out)
        return null
    }

    /**
     * A plain .hts (queue 5ad): copied into `conv/<key>/<romName>_HIRESTEXTURES.hts` through `.part`, picking up where it
     * left off (Joey64 closed, Android's time limit), waiting while a game is played; step 5.
     */
    private fun copyIn(job: TexJob, after: Int, room: Map<String, Pair<Long, Long>>, failed: Map<String, TexFail>): TexFail? {
        val p = job.pack
        fun cur(done: Long) = TexConvStatus.Cur(p.id, p.shown, 5, done, p.size, playingTitle)
        publish(TexConvStatus(cur(0), after, room, failed, 0), force = true)
        awake(true)
        hold(job, after)
        if (timedOut) throw TimedOut()
        val dir = store.convDir(p)
        dir.mkdirs()
        val out = File(dir, job.romName + TexPacks.SUFFIX)
        val part = dir.listFiles { f -> f.name.endsWith(".part") }?.firstOrNull() ?: File(out.path + ".part")
        dir.listFiles()?.forEach { if (it != part) it.deleteRecursively() }
        val t0 = System.currentTimeMillis()
        val pfd = try { contentResolver.openFileDescriptor(android.net.Uri.parse(p.id), "r") } catch (e: Exception) { null }
            ?: return TexFail(TexFail.Reason.Unreadable)
        try {
            pfd.use { fd ->
                java.io.FileInputStream(fd.fileDescriptor).channel.use { src ->
                    java.io.FileOutputStream(part, true).channel.use { dst ->
                        val total = src.size()
                        var pos = dst.size()
                        if (pos > total) { dst.truncate(0); pos = 0 }
                        if (pos > 0) JLog.i(TAG, "texture packs: going on with ${p.shown} at ${TexPacks.sizeLabel(pos)}")
                        while (pos < total) {
                            // Never the storage's last 64 MB, as in TexArchives (something else filled it meanwhile).
                            if (store.freeSpace() < TexArchives.MIN_ROOM) return TexArchives.NO_ROOM
                            val n = src.transferTo(pos, minOf(16L shl 20, total - pos), dst)
                            if (n <= 0) break
                            pos += n
                            publish(status.copy(cur = cur(pos)))
                            hold(job, after)
                            if (timedOut) throw TimedOut()
                        }
                        if (pos < total) return TexFail(TexFail.Reason.Unreadable)
                    }
                }
            }
        } catch (e: TimedOut) { throw e } catch (e: Exception) {
            JLog.w(TAG, "texture packs: copying ${p.shown}: $e")
            return if (com.joeysretro.joey64.patch.RomPatches.noRoom(e)) TexArchives.NO_ROOM else TexFail(TexFail.Reason.Unreadable)
        }
        if (!part.renameTo(out)) { dir.deleteRecursively(); return TexFail(TexFail.Reason.NotCopied) }
        if (!TexPacks.htsLoads(out)) { dir.deleteRecursively(); return TexFail(TexFail.Reason.NotWhole) }
        JLog.i(TAG, "texture packs: ${p.shown} copied in (${TexPacks.sizeLabel(out.length())}) in ${(System.currentTimeMillis() - t0) / 1000} s")
        repack(job, after, out)
        return null
    }

    /** Takes [job]'s entry out of its archive to [to] (step 4), through `.part`. Null when it's out, else why not. */
    private fun takeOutEntry(job: TexJob, after: Int, room: Map<String, Pair<Long, Long>>, failed: Map<String, TexFail>, to: File): TexFail? {
        val p = job.pack
        fun cur(done: Long) = TexConvStatus.Cur(p.id, p.shown, 4, done, p.size, playingTitle)
        publish(TexConvStatus(cur(0), after, room, failed, 0), force = true)
        awake(true)
        hold(job, after)
        if (timedOut) throw TimedOut()
        val dir = store.convDir(p)
        dir.deleteRecursively(); dir.mkdirs()
        val why = TexArchives.extract(applicationContext, android.net.Uri.parse(p.archiveUri), p.archive ?: "", p.size,
            want = { name -> if (name.replace('\\', '/') == p.entry) to else null },
            progress = { d, _ -> publish(status.copy(cur = cur(d))) },
            hold = { hold(job, after); if (timedOut) throw TimedOut() })
        if (timedOut) throw TimedOut()
        if (why != null) { dir.deleteRecursively(); return why }
        if (!to.isFile) { dir.deleteRecursively(); return TexArchives.NO_PACK }
        return null
    }

    /**
     * Step 1 for a PNG pack in a .zip or .7z (queue 5t): its PNGs are taken out into the conversion folder as
     * `<romName>/<path below the pack's folder>`, picking up where it left off as the folder copy does.
     */
    private fun pngsFromArchive(job: TexJob, after: Int, progress: (Long, Long) -> Unit): TexPackStore.Copied {
        val p = job.pack
        val out = File(store.convDir(p), job.romName)
        var n = 0
        val why = TexArchives.extract(applicationContext, android.net.Uri.parse(p.archiveUri), p.archive ?: "", p.size.coerceAtLeast(1),
            want = { name -> if (TexPacks.pngsOf(p, name)) { n++; File(out, name.replace('\\', '/').removePrefix(p.entry ?: "")) } else null },
            progress = progress,
            hold = { hold(job, after); if (timedOut) throw TimedOut() })
        if (timedOut) throw TimedOut()
        if (why != null) return TexPackStore.Copied(n, why)
        if (n == 0) return TexPackStore.Copied(0, TexFail(TexFail.Reason.NoPngs))
        JLog.i(TAG, "texture packs: $n PNGs of ${p.shown} taken out of ${p.archive} for converting")
        return TexPackStore.Copied(n, null)
    }

    /** Waits here while a game is played (the game screen's process is alive and its file is there); no CPU held meanwhile. */
    private fun hold(job: TexJob, after: Int) {
        val now = System.currentTimeMillis()
        if (now - lastPlayCheck < 1000) return
        lastPlayCheck = now
        // Removed: stop at once, whatever the status says (audit 0.2.9: TexConvert.stopFor ends this process only when a
        // fresh status names the pack, so a removed pack could finish copying).
        if (!stillListed(job)) {
            // The core's build calls this from native code, where an exception can't stop it: this process (:texconv,
            // holding nothing else) ends, as for Android's time limit.
            if (building) { JLog.i(TAG, "texture packs: ${job.pack.shown} was removed while being made, this process ends"); JLog.flush(); android.os.Process.killProcess(android.os.Process.myPid()) }
            throw Removed()
        }
        var waited = false
        while (!timedOut) {
            val game = playing() ?: break
            if (!waited) { waited = true; awake(false); JLog.i(TAG, "texture packs: waiting while $game is played") }
            playingTitle = game
            status.cur?.let { publish(status.copy(cur = it.copy(playing = game), after = after), force = true) }
            Thread.sleep(2000)
        }
        if (waited) {
            playingTitle = null
            status.cur?.let { publish(status.copy(cur = it.copy(playing = null)), force = true) }
            awake(true)
            JLog.i(TAG, "texture packs: going on with ${job.pack.shown}")
        }
    }

    /** The game being played, or null (no file, or its process is gone). The file is the game screen's and the library's to delete: by now it can be a new game's. */
    private fun playing(): String? {
        val f = store.playingFile
        val lines = try { if (f.isFile) f.readLines() else return null } catch (e: Exception) { return null }
        val pid = lines.firstOrNull()?.trim()?.toIntOrNull() ?: return null
        if (pid == android.os.Process.myPid() || !com.joeysretro.joey64.OwnProcess.named(this, pid, "")) return null // never itself
        return lines.getOrNull(1)?.takeIf { it.isNotBlank() } ?: getString(R.string.texpack_playing_a_game)
    }

    private fun awake(on: Boolean) {
        if (on) {
            val w = wake ?: getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "joey64:texconv").also { wake = it }
            if (!w.isHeld) w.acquire(30 * 60_000L)
        } else wake?.let { if (it.isHeld) it.release() }
    }

    /** Writes the status (at most twice a second unless [force]) and updates the running notification (once a second). */
    private fun publish(s: TexConvStatus, force: Boolean = false) {
        val now = System.currentTimeMillis()
        status = s.copy(at = now)
        if (force || now - lastWrite >= 500) { lastWrite = now; StoreFiles.writeJson(store.statusFile, status.toJson(), TAG) }
        val c = status.cur ?: return
        if (!force && now - lastNote < 1000) return
        lastNote = now
        val stepText = getString(when (c.step) { 1 -> R.string.texpack_model_step_copying_pngs; 2 -> R.string.texpack_model_step_making_file
            4 -> R.string.texpack_model_step_taking_out; 5 -> R.string.texpack_model_step_copying_pack; else -> R.string.texpack_model_step_making_file_alone })
        val more = if (status.after > 0) getString(R.string.texpack_model_note_more_after, status.after) else ""
        val n = if (c.playing != null) note(getString(R.string.texpack_model_note_waits_play, c.shown),
                (if (c.step >= 3) "" else getString(R.string.texpack_model_note_step_of_2, c.step)) + getString(R.string.texpack_model_note_goes_on, c.percent, more), c.percent, ongoing = true)
            else note(getString(when (c.step) { 4 -> R.string.texpack_model_note_taking_out; 5 -> R.string.texpack_model_note_copying; else -> R.string.texpack_model_note_converting_pack }, c.shown),
                getString(R.string.texpack_model_note_progress, stepText, c.percent, more), c.percent, ongoing = true)
        nm.notify(RUNNING_ID, n)
    }

    private fun channel() {
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.texpack_model_channel), NotificationManager.IMPORTANCE_LOW).apply {
                description = getString(R.string.texpack_model_channel_text)
            })
    }

    /** A notification; tapping it opens the game's Texture pack panel (Settings › Video with the game's chip), when [job] is known. */
    private fun note(title: String, text: String, percent: Int?, ongoing: Boolean, job: TexJob? = null): Notification {
        val j = job ?: status.cur?.id?.let { id -> curJob?.takeIf { it.pack.id == id } ?: TexConvert.jobFor(applicationContext, id) }
        val open = Intent().setClassName(this, "com.joeysretro.joey64.launcher.LauncherActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (j?.save != null) open.putExtra(TexConvert.EXTRA_SAVE, j.save).putExtra(TexConvert.EXTRA_TITLE, j.title)
        val pi = PendingIntent.getActivity(this, j?.pack?.id?.hashCode() ?: 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_joey64)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .apply { if (percent != null) setProgress(100, percent, false) }
            .build()
    }

    companion object {
        private const val TAG = "Joey64TexPacks"
        const val CHANNEL = "texpacks"
        private const val RUNNING_ID = 6401
        private const val RESULT_ID = 6500

        /** The id of a pack's result note ("is ready", "waits for room"). */
        fun resultId(packId: String) = RESULT_ID + packId.hashCode()
    }
}
