package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.withChannel
import com.joeysretro.joey64.launcher.storage.openChannel
import com.joeysretro.joey64.JLog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.joeysretro.joey64.GameRead
import com.joeysretro.joey64.MainActivity
import com.joeysretro.joey64.ZipNames
import com.joeysretro.joey64.launcher.data.GameFile
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.data.LibraryGame
import com.joeysretro.joey64.launcher.storage.FileCopy.readNBytesCompat
import com.joeysretro.joey64.launcher.storage.RomFolders
import java.io.File
import java.io.IOException

/**
 * Starts a game from the library (plan, Phase 1: Launch). The game screen ([MainActivity]) takes a
 * ROM the way a frontend hands one over, as a VIEW intent, so the library and ES-DE-style
 * frontends start games the same way. A `.z64`/`.v64`/`.n64` goes as its document in the picked
 * folder. A `.zip` or `.7z` is unpacked to the cache first (the core reads no archives), named after the
 * zip as RetroArch does, so its save gets the same name; the last [KEEP] unpacked games stay, so
 * playing one again starts at once.
 */
class GameLauncher(private val context: Context, private val db: LibraryDb,
                   /** Before a file plays: true when the library has it as another game now ([LibraryScanner.checkBeforePlay]). */
                   private val check: (String, GameRead?) -> Boolean = { _, _ -> false },
                   /** The library told this archive's game without reading it whole ([LibraryScanner.unchecked]). */
                   private val unchecked: (String) -> Boolean = { false },
                   /** What such an archive held, now that it is unpacked: true when it is another game ([LibraryScanner.checkedAs]). */
                   private val checkedAs: (String, RomInfo?) -> Boolean = { _, _ -> false }) {

    /** The last [intentFor] gave null because there was no room for the unpacked or patched game. */
    @Volatile var full = false; private set

    /**
     * The intent that starts [picked], or null when none of its files could be opened. Runs off the
     * main thread (unpacking reads the whole zip); the screen starts it from its activity. [read]: how far it is, for the
     * loading screen; given up there, this throws [GameRead.Cancelled]. [saveName]: only the copy whose save and states go by
     * that name (the same ROM can be there under two): the state to load is that one's.
     */
    fun intentFor(picked: LibraryGame, loadState: String? = null, read: GameRead? = null, saveName: String? = null): Intent? {
        full = false
        val files = copiesNamed(readableFiles(picked), saveName)
        for (f in files) {
            // A file taken for this game that turns out to be another ROM plays as itself ([EXTRA_MD5] says which)
            var game = picked
            val uri = try {
                val k = kindOf(f)
                when {
                    com.joeysretro.joey64.patch.RomPatch.kindOf(f.name) != null -> patched(game, f, read)
                    k == ArchiveReader.Kind.PLAIN -> { if (check(f.uri, read)) game = db.gameOfFile(f.uri) ?: picked; f.uri.toUri() }
                    unchecked(f.uri) -> firstUnpack(picked, f, k, read)?.let { (g, uri) -> game = g; uri }
                    else -> unpacked(game, f, k, read)
                }
            } catch (e: IOException) {
                read?.check()
                if (com.joeysretro.joey64.patch.RomPatches.noRoom(e)) full = true
                JLog.w(TAG, "can't open ${f.name}" + "\n" + Log.getStackTraceString(e)); null
            } catch (e: SecurityException) {
                JLog.w(TAG, "can't open ${f.name}" + "\n" + Log.getStackTraceString(e)); null
            }.also { read?.check() } ?: continue
            val intent = MainActivity.gameStart(context)
                .setAction(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/octet-stream")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            loadState?.let { intent.putExtra(MainActivity.EXTRA_LOAD_STATE, it) }
            if (isDisk(f, uri)) {
                intent.putExtra(EXTRA_IS_DISK, true)
                cartCode(game)?.let { code ->
                    val cart = cartFor(game, code)
                    if (cart != null) intent.putExtra(MainActivity.EXTRA_DD_CART, cart.toString()) else intent.putExtra(EXTRA_NEEDS_CART, code)
                }
            }
            // For recently played (JoeyOS reads it): the file in the ROMs folder, not the unpacked copy, and the title.
            intent.putExtra(MainActivity.EXTRA_SOURCE_URI, f.uri).putExtra(MainActivity.EXTRA_SOURCE_NAME, f.name)
                .putExtra(MainActivity.EXTRA_TITLE, game.title).putExtra(MainActivity.EXTRA_OWN_NAME, game.ownName).putExtra(MainActivity.EXTRA_MD5, game.md5)
            game.headerId?.let { intent.putExtra(MainActivity.EXTRA_GAME_CODE, it) }
            game.headerKey?.let { intent.putExtra(MainActivity.EXTRA_HEADER_KEY, it) }
            // A game we'd ask players for a state of keeps the host's ring of recent states (state requests).
            if (com.joeysretro.joey64.staterequest.StateRequests.ringFor(context, game.md5))
                intent.putExtra(com.joeysretro.joey64.staterequest.StateRequests.EXTRA_STATE_RING, true)
            JLog.i(TAG, "playing ${game.title} from ${f.name}" + (loadState?.let { ", loading the $it state" } ?: ""))
            return intent
        }
        return null
    }

    /** [f] (or the file unpacked from it, [uri]) is a 64DD disk. */
    private fun isDisk(f: GameFile, uri: Uri) =
        RomReader.isDiskName(f.name) || RomReader.isDiskName(uri.lastPathSegment ?: "")

    /**
     * The cartridge [disk] plays with, [code] from [cartCode]: the newest-played game in the library with that header
     * game code, as a content URI (unpacked when it's in an archive). Null: it isn't in the library (the intent then
     * carries [EXTRA_NEEDS_CART] and the library asks for it, 2026-11-07).
     */
    private fun cartFor(disk: LibraryGame, code: String): Uri? {
        for (cart in db.gamesWithCode(code)) {
            for (f in readableFiles(cart)) {
                val uri = try {
                    if (com.joeysretro.joey64.patch.RomPatch.kindOf(f.name) != null) patched(cart, f, null)
                    else kindOf(f).let { k -> if (k != ArchiveReader.Kind.PLAIN) unpacked(cart, f, k) else f.uri.toUri() }
                } catch (e: Exception) { JLog.w(TAG, "can't open ${f.name}: $e"); null } ?: continue
                JLog.i(TAG, "64DD: ${disk.title} plays with ${cart.title}")
                return uri
            }
        }
        JLog.w(TAG, "64DD: ${disk.title} needs the $code cartridge, which isn't in the library")
        return null
    }

    /** Zip, 7z or plain, by name or, failing that, by the first bytes (a zip renamed .z64, report 278, 2026-11-30). */
    private fun kindOf(f: GameFile) = ArchiveReader.kindOf(f.name) { context.contentResolver.openInputStream(f.uri.toUri()) }

    private fun readableFiles(game: LibraryGame) =
        db.filesOf(game.id).filter { RomFolders.stillReadable(context, it.treeUri.toUri()) }

    /**
     * The name [game]'s save and states go by when [intentFor] starts it: the file it would start,
     * without extension (a zip's own name, as RetroArch names them). Null when none can be opened.
     */
    fun saveNameFor(game: LibraryGame): String? =
        readableFiles(game).firstOrNull()?.let { com.joeysretro.joey64.states.GameStates.saveNameOf(it.name) }

    /**
     * The first unpack of an archive whose game was told from its directory: the ROM is hashed from the unpacked copy, so
     * the archive is read and inflated once. One that holds another ROM moves to that game's own folder.
     */
    private fun firstUnpack(picked: LibraryGame, f: GameFile, kind: ArchiveReader.Kind, read: GameRead?): Pair<LibraryGame, Uri>? {
        val root = File(context.cacheDir, LAUNCH_DIR)
        val name = ScanPlanner.titleOf(f.name)
        // A copy from an earlier play, of the archive as it was then
        File(root, picked.md5).listFiles()?.filter { it.nameWithoutExtension == name }?.forEach { it.delete() }
        val uri = unpacked(picked, f, kind, read) ?: return null
        val file = File(root, picked.md5).listFiles()?.firstOrNull { it.isFile && it.nameWithoutExtension == name } ?: return picked to uri
        val info = file.inputStream().buffered(256 * 1024).use { RomReader.read(file.name, it) }
        if (!checkedAs(f.uri, info)) return picked to uri
        val game = db.gameOfFile(f.uri) ?: return picked to uri
        val to = File(File(root, game.md5).apply { mkdirs() }, file.name)
        return game to if (file.renameTo(to)) uriOf(to) else uri
    }

    /**
     * The ROM the patch [f] makes, in `cache/launch/<md5>/` under the patch's name, as an unpacked archive's. Null when it
     * can't be made, or isn't the game the library has (its ROM was replaced by another): the next scan looks again.
     */
    private fun patched(game: LibraryGame, f: GameFile, read: GameRead?): Uri? {
        val root = File(context.cacheDir, LAUNCH_DIR)
        val dir = File(root, game.md5).apply { mkdirs() }
        val target = File(dir, ScanPlanner.titleOf(f.name) + ".z64")
        if (target.isFile) { dir.setLastModified(System.currentTimeMillis()); return uriOf(target) }
        val part = File(dir, target.name + PART)
        try {
            if (!com.joeysretro.joey64.patch.RomPatches(context).make(f.uri, f.name, part, game.md5, read)) return null
            if (!part.renameTo(target)) throw IOException("can't write ${target.name}")
        } finally { part.delete(); dir.delete() }   // the folder only goes when it is empty
        trim(root)
        return uriOf(target)
    }

    /** The ROM inside [f] (a zip or 7z), unpacked to `cache/launch/<md5>/` under the archive's name: reused only for the same ROM under the same name. */
    private fun unpacked(game: LibraryGame, f: GameFile, kind: ArchiveReader.Kind, read: GameRead? = null): Uri? {
        val root = File(context.cacheDir, LAUNCH_DIR)
        val dir = File(root, game.md5)
        // Reused only under this archive's name: the same ROM in two archives named apart has two saves.
        val title = ScanPlanner.titleOf(f.name)
        dir.listFiles()?.firstOrNull { it.isFile && !it.name.endsWith(PART) && it.nameWithoutExtension == title }?.let { done ->
            dir.setLastModified(System.currentTimeMillis())
            return uriOf(done)
        }
        // The first entry that starts like an N64 ROM, as the scan's ArchiveReader picks it.
        read?.begin(GameRead.sizeOf(context.contentResolver, f.uri.toUri()), timed = kind != ArchiveReader.Kind.SEVEN_Z)
        val local = if (kind == ArchiveReader.Kind.SEVEN_Z && read != null) copyOfSlow(f, root, read) else null
        val done: File = (if (local != null) {
            try { local.inputStream().use { i -> ArchiveReader.firstIn7z(i.channel) { name, input -> unpackEntry(name, input, dir, f) } } }
            finally { local.delete() }
        } else if (kind == ArchiveReader.Kind.SEVEN_Z) {
            context.contentResolver.withChannel(f.uri.toUri()) { ch ->
                ArchiveReader.firstIn7z(ch) { name, input -> unpackEntry(name, input, dir, f) }
            }
        } else {
            val input = (context.contentResolver.openInputStream(f.uri.toUri()) ?: return null).let { read?.counted(it) ?: it }
            var out: File? = null
            try {
                input.buffered(256 * 1024).use { source ->
                    ZipNames.romZip(source).use { zip ->
                        while (out == null) {
                            val e = ZipNames.nextEntry(zip) ?: break
                            if (e.isDirectory || ArchiveReader.skip(e.name)) continue
                            ArchiveReader.checkStored(e)
                            out = unpackEntry(e.name, zip, dir, f)
                        }
                    }
                }
            } catch (e: java.util.zip.ZipException) {
                // Deflate64 and the like (the scan reads them the same way, LibraryScanner.zipOrCompat): open it again
                JLog.w(TAG, "${f.name}: java.util.zip can't read it ($e), unpacking with Commons Compress")
                dir.listFiles()?.filter { it.name.endsWith(PART) }?.forEach { it.delete() }   // a cut-off unpack
                // Through the file's descriptor when it has one: nothing held in memory (0.2.13 audit S1)
                val uri = f.uri.toUri()
                out = ArchiveReader.firstInZipCompat({ context.contentResolver.openChannel(uri) }, { context.contentResolver.openInputStream(uri) }) { name, input ->
                    unpackEntry(name, input, dir, f)
                }
            }
            out
        }) ?: return null
        trim(root)
        return uriOf(done)
    }

    /**
     * A 7z is read out of order inside the reader, which says nothing of how far it is and can't be stopped. From slow
     * storage it's copied to the cache first, so the loading screen can show that. Null: the storage is fast (the first
     * [PROBE] bytes came at 20 MB/s or more) or there's no room, and it is read where it is.
     */
    private fun copyOfSlow(f: GameFile, root: File, read: GameRead): File? {
        root.mkdirs()
        val copy = File(root, "slow.7z$PART")
        var whole = false
        try {
            val t0 = android.os.SystemClock.elapsedRealtime()
            read.counted(context.contentResolver.openInputStream(f.uri.toUri()) ?: return null).use { i ->
                copy.outputStream().use { o ->
                    val buf = ByteArray(256 * 1024)
                    var n = 0L
                    var probed = false
                    while (true) {
                        val r = i.read(buf)
                        if (r < 0) break
                        o.write(buf, 0, r); n += r
                        if (!probed && n >= PROBE) {
                            probed = true
                            if (android.os.SystemClock.elapsedRealtime() - t0 < PROBE / (20 * 1024 * 1024 / 1000)) { read.begin(0, timed = false); return null }
                        }
                    }
                }
            }
            whole = true
            return copy
        } catch (e: GameRead.Cancelled) {
            throw e
        } catch (e: IOException) {
            JLog.w(TAG, "${f.name}: not copied to the cache first ($e)")
            read.begin(0, timed = false)
            return null
        } finally { if (!whole) copy.delete() }
    }

    /**
     * Writes [input] to [dir] when it starts like an N64 ROM, named after the archive [f] (so its save
     * is named as RetroArch names it) with the entry's extension. Null when it isn't a ROM.
     */
    private fun unpackEntry(entry: String, input: java.io.InputStream, dir: File, f: GameFile): File? {
        val head = ByteArray(4)
        val n = input.readNBytesCompat(head)
        // A 64DD disk by its name (disks have no common first word); a ROM by its first word.
        if (!RomReader.isDiskName(entry.substringAfterLast('/')) && (n < 4 || RomByteOrder.of(head) == null)) return null
        dir.mkdirs()
        val ext = entry.substringAfterLast('.', "z64").lowercase()
        val target = File(dir, ScanPlanner.titleOf(f.name) + "." + ext)
        val part = File(dir, target.name + PART)
        try { part.outputStream().use { o -> o.write(head, 0, n.coerceAtLeast(0)); input.copyTo(o, 256 * 1024) } }
        catch (e: GameRead.Cancelled) { part.delete(); throw e }
        if (!part.renameTo(target)) { part.delete(); throw IOException("can't unpack ${f.name}") }
        return target
    }

    /** Keeps the [KEEP] most recently played unpacked games. */
    private fun trim(root: File) {
        val dirs = root.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.lastModified() } ?: return
        for (old in dirs.drop(KEEP)) old.deleteRecursively()
    }

    private fun uriOf(file: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".launch", file)

    companion object {
        const val LAUNCH_DIR = "launch"
        const val KEEP = 3
        /** On the intent: the game is a 64DD disk (the library checks for the BIOS before starting it). */
        const val EXTRA_IS_DISK = "com.joeysretro.joey64.launcher.IS_DISK"
        /** On the intent: the disk plays with the cartridge of this header game code, which isn't in the library (not started then). */
        const val EXTRA_NEEDS_CART = "com.joeysretro.joey64.launcher.NEEDS_CART"
        /**
         * 64DD disks that play with a cartridge in (the cartridge boots and reads the disk), by the disk's MD5: the
         * cartridge's header game code. F-Zero X - Expansion Kit (Japan): F-Zero X (Japan); Dezaemon DD (Japan)
         * (Proto): Dezaemon 3D (Japan).
         */
        val DD_CARTS = mapOf(
            "cb2fb00c3921245ae04bb38ba01abe92" to "CFZJ",
            "40aa8ec52c5e025d6c6ad94cebc2218f" to "CDZJ",
        )
        /** The same by title, for other dumps of those disks. */
        val DD_CART_TITLES = mapOf("F-Zero X - Expansion Kit" to "CFZJ", "Dezaemon DD" to "CDZJ")
        /** The cartridge a disk needs, by header game code, and the disk, as the missing-cartridge popup names them. */
        val CART_NAMES = mapOf("CFZJ" to "F-Zero X (Japan)", "CDZJ" to "Dezaemon 3D (Japan)")
        val DISK_NAMES = mapOf("CFZJ" to "F-Zero X Expansion Kit", "CDZJ" to "Dezaemon DD")

        /** The header game code of the cartridge [disk] plays with ([DD_CARTS], else by title), or null when it needs none. */
        fun cartCode(disk: LibraryGame): String? =
            DD_CARTS[disk.md5] ?: DD_CART_TITLES.entries.firstOrNull { disk.title.startsWith(it.key) }?.value
        private const val PART = ".part"
        private const val PROBE = 4L * 1024 * 1024
        private const val TAG = "Joey64Launch"
    }
}

/** [files] whose save goes by [saveName], all of them when that is null. */
internal fun copiesNamed(files: List<GameFile>, saveName: String?): List<GameFile> =
    if (saveName == null) files else files.filter { com.joeysretro.joey64.states.GameStates.saveNameOf(it.name) == saveName }

/**
 * The file name a start's save and states go by: [shown], as its provider names it now. Continue from a recovery state goes by
 * [source], the name in the library the state was found under, also when the file was renamed since or can't be asked its name.
 */
internal fun startFileName(loadState: String?, source: String?, shown: String?): String? =
    if (loadState == MainActivity.STATE_RECOVERY && source != null) source else shown
