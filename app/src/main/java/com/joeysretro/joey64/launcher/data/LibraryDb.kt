package com.joeysretro.joey64.launcher.data

import com.joeysretro.joey64.launcher.storage.RomFolderRules
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import com.joeysretro.joey64.launcher.library.FoundRom
import com.joeysretro.joey64.launcher.library.KnownFile
import com.joeysretro.joey64.launcher.library.RomHeader
import com.joeysretro.joey64.launcher.library.RomInfo
import com.joeysretro.joey64.launcher.library.ScanPlanner

/**
 * The library's tables (plan, Phase 0: SQLite for games, hashes, play time, collections and the
 * achievement progress cache). Kept apart from [LibraryDb] as plain SQL, checked against SQLite
 * 3.22, the oldest Joey64 runs on (Android 10): no upsert, no window functions, no STRICT tables.
 *
 * A game is the ROM itself, identified by its hash, not by where its file is: play time,
 * collections and achievements stay with the game when its folder is picked again (new URIs),
 * the file is renamed or moved, or the same ROM sits in two folders.
 */
object LibrarySchema {
    const val VERSION = 12

    val V1 = listOf(
        // md5: RetroAchievements' N64 hash, the MD5 of the ROM in big-endian (.z64) byte order.
        // crc32 of the same bytes is what No-Intro (and libretro-database) list.
        """
        CREATE TABLE games (
            id INTEGER PRIMARY KEY,
            md5 TEXT NOT NULL UNIQUE,
            crc32 TEXT NOT NULL,
            header_id TEXT,
            title TEXT NOT NULL,
            added_at INTEGER NOT NULL,
            last_played_at INTEGER,
            play_seconds INTEGER NOT NULL DEFAULT 0,
            favorite INTEGER NOT NULL DEFAULT 0
        )
        """,
        "CREATE INDEX games_crc32 ON games(crc32)",
        // Every ROM file found in a picked folder. game_id is set once the file is hashed; size and
        // modified say when it must be hashed again.
        """
        CREATE TABLE files (
            id INTEGER PRIMARY KEY,
            uri TEXT NOT NULL UNIQUE,
            tree_uri TEXT NOT NULL,
            name TEXT NOT NULL,
            size INTEGER NOT NULL,
            modified INTEGER NOT NULL,
            game_id INTEGER REFERENCES games(id) ON DELETE SET NULL,
            seen_at INTEGER NOT NULL
        )
        """,
        "CREATE INDEX files_game ON files(game_id)",
        "CREATE INDEX files_tree ON files(tree_uri)",
        // One row per time a game was played; games.play_seconds is their sum, kept in step.
        """
        CREATE TABLE play_sessions (
            id INTEGER PRIMARY KEY,
            game_id INTEGER NOT NULL REFERENCES games(id) ON DELETE CASCADE,
            started_at INTEGER NOT NULL,
            seconds INTEGER NOT NULL
        )
        """,
        "CREATE INDEX play_sessions_game ON play_sessions(game_id, started_at)",
        """
        CREATE TABLE collections (
            id INTEGER PRIMARY KEY,
            name TEXT NOT NULL UNIQUE,
            position INTEGER NOT NULL,
            created_at INTEGER NOT NULL
        )
        """,
        """
        CREATE TABLE collection_games (
            collection_id INTEGER NOT NULL REFERENCES collections(id) ON DELETE CASCADE,
            game_id INTEGER NOT NULL REFERENCES games(id) ON DELETE CASCADE,
            position INTEGER NOT NULL,
            PRIMARY KEY (collection_id, game_id)
        )
        """,
        "CREATE INDEX collection_games_game ON collection_games(game_id)",
        // Achievement progress cache for the signed-in user, so the library and a game's page show
        // progress offline. Cleared on sign-out. Softcore and hardcore kept apart.
        """
        CREATE TABLE ra_sets (
            game_id INTEGER PRIMARY KEY REFERENCES games(id) ON DELETE CASCADE,
            ra_game_id INTEGER NOT NULL,
            title TEXT,
            achievements INTEGER NOT NULL,
            points INTEGER NOT NULL,
            earned INTEGER NOT NULL,
            earned_hardcore INTEGER NOT NULL,
            fetched_at INTEGER NOT NULL
        )
        """,
        "CREATE INDEX ra_sets_ra_game ON ra_sets(ra_game_id)",
        """
        CREATE TABLE ra_achievements (
            ra_game_id INTEGER NOT NULL,
            id INTEGER NOT NULL,
            title TEXT NOT NULL,
            description TEXT NOT NULL,
            points INTEGER NOT NULL,
            badge TEXT,
            position INTEGER NOT NULL,
            earned_at INTEGER,
            earned_hardcore_at INTEGER,
            PRIMARY KEY (ra_game_id, id)
        )
        """,
    )

    /**
     * Version 2 (Phase 2, box art): what each game shows. kind: "libretro" (a downloaded cover,
     * boxart/<md5>.jpg; cover = its libretro name), "none" (no cover found in the listing of
     * checked_at; looked for again when a newer listing comes), later "custom" and "hidden"
     * (Details, Change box art). A game without a row hasn't been looked up yet.
     */
    val V2 = listOf(
        """
        CREATE TABLE box_art (
            game_id INTEGER PRIMARY KEY REFERENCES games(id) ON DELETE CASCADE,
            kind TEXT NOT NULL,
            cover TEXT,
            checked_at INTEGER NOT NULL
        )
        """,
    )

    /**
     * Version 3 (Details): what the ROM's header says and its size, for the Details popup. Set
     * by every read; for games read before, the upgrade has their files read again.
     */
    val V3 = listOf(
        "ALTER TABLE games ADD COLUMN region INTEGER",
        "ALTER TABLE games ADD COLUMN revision INTEGER",
        "ALTER TABLE games ADD COLUMN rom_size INTEGER",
    )

    /**
     * Version 4 (Phase 6, cheats): the header's checksums and country byte, "CRC1-CRC2-CC", the
     * key cheat lists are filed under (CheatLogic.keyOf). Set by every read; the upgrade has the
     * files read again, as V3's did.
     */
    val V4 = listOf(
        "ALTER TABLE games ADD COLUMN header_key TEXT",
    )

    /**
     * Version 5 (Phase 7, the progress cache, decided 2026-11-04): what rc_client said about the game
     * the last time it ran, kept whole (its game summary and its achievement list, as JSON), so
     * the Achievements pages show sets and last-session progress without the game running.
     */
    val V5 = listOf(
        "ALTER TABLE ra_sets ADD COLUMN badge TEXT",
        "ALTER TABLE ra_sets ADD COLUMN game_json TEXT",
        "ALTER TABLE ra_sets ADD COLUMN list_json TEXT",
    )

    /**
     * Version 6 (Settings › Library, mockup 2026-11-08): Hidden games. A game's options › Hide game
     * sets when; the game leaves the library, Search and the filters, and its saves stay.
     */
    val V6 = listOf(
        "ALTER TABLE games ADD COLUMN hidden_at INTEGER",
    )

    /**
     * Version 7 (Versions, mockup 3, 2026-11-11): when a copy was picked in its game's Versions. A tile that
     * stands for several copies plays the one played or picked last.
     */
    val V7 = listOf(
        "ALTER TABLE games ADD COLUMN picked_at INTEGER",
    )

    /**
     * Version 8 (texture packs, mockup 2026-11-15): the header name a pack is filed under (RomHeader.packName).
     * Set by every read; the upgrade has the files read again, as V3's did.
     */
    val V8 = listOf(
        "ALTER TABLE games ADD COLUMN header_name TEXT",
    )

    /**
     * Version 9 (queue follow-up "a lighter library migration re-read", 2026-11-17): what the next scan reads again
     * of an unchanged file. 'header' reads only the ROM header and fills the game's header columns
     * ([LibraryDb.saveHeader]); null reads nothing. V3, V4 and V8 each set every file's size to -1, so the first scan
     * after the update hashed every ROM whole for a column that comes from its first 64 bytes (a slow first scan on
     * big libraries). A later version that adds a header column sets [REREAD_HEADER] instead.
     */
    val V9 = listOf(
        "ALTER TABLE files ADD COLUMN reread TEXT",
    )

    /**
     * One upgrade step, safe to run again (0.2.11 audit low: no onDowngrade). Every step only adds (a table, an index, a
     * nullable column) or marks files to read again, so a tester going back to an older build keeps the newer database
     * as it is ([LibraryDb.onDowngrade]); when they update again the steps after the old version run a second time,
     * and what's already there is passed over instead of stopping the launcher.
     */
    fun step(db: android.database.sqlite.SQLiteDatabase, sql: String) {
        try {
            db.execSQL(sql)
        } catch (e: android.database.SQLException) {
            val m = e.message.orEmpty()
            if ("duplicate column name" !in m && "already exists" !in m) throw e
        }
    }

    /**
     * Version 10 (2026-11-30): no new columns. Files kept as not N64 ROMs are read once more, since the scan now
     * tells a zip or 7z by its first bytes too (a player's Ocarina of Time was a zip renamed .z64, report 278).
     */
    // .zip and .7z names were already read as archives, so only the others (audit 0.2.11: a mixed folder re-read every zip)
    const val REREAD_NOT_ROMS = "UPDATE files SET size = -1 WHERE game_id IS NULL AND name NOT LIKE '%.zip' AND name NOT LIKE '%.7z'"

    /**
     * Version 11 (Details: year, developer and genre under the box art): what ScreenScraper says about a game, apart
     * from its cover's row, which is replaced whole. All three null: looked up, nothing to show.
     */
    val V11 = listOf(
        """
        CREATE TABLE game_info (
            game_id INTEGER PRIMARY KEY REFERENCES games(id) ON DELETE CASCADE,
            year TEXT,
            developer TEXT,
            genre TEXT,
            checked_at INTEGER NOT NULL
        )
        """,
    )

    /**
     * Version 12 (finished-rename mockup 2026-12-26): when the user set the game Finished, and the name they gave it. Both are
     * for the game, so every copy of it has them; [title] stays the file's name, which saves, matching and reports go by.
     */
    val V12 = listOf(
        "ALTER TABLE games ADD COLUMN finished_at INTEGER",
        "ALTER TABLE games ADD COLUMN own_name TEXT",
    )

    /** The upgrade step for a version that adds a column read from the ROM header (see [V9]). */
    const val REREAD_HEADER = "UPDATE files SET reread = 'header' WHERE game_id IS NOT NULL AND (reread IS NULL OR reread NOT LIKE 'whole%')"

    /** One statement of [becomes], its arguments by letter: w the game as it was taken for, t the one already there, m and c the ROM's MD5 and CRC-32. */
    class Move(val sql: String, val args: String)

    /**
     * A game told from pieces of its file ([LibraryDb.checked]) turns out to be another ROM. Its row becomes that ROM's,
     * without what was looked up for the ROM it was taken for (what the user chose stays); [there]: the library knows
     * the ROM already, so what the user did to the row since goes to that game's.
     */
    fun becomes(there: Boolean): List<Move> = if (!there) listOf(
        Move("UPDATE games SET md5 = ?, crc32 = ? WHERE id = ?", "mcw"),
        Move("DELETE FROM box_art WHERE game_id = ? AND kind NOT IN ('custom', 'hidden')", "w"),
        Move("DELETE FROM ra_sets WHERE game_id = ?", "w"),
        Move("DELETE FROM game_info WHERE game_id = ?", "w"),
    ) else listOf(
        Move("UPDATE games SET favorite = MAX(favorite, (SELECT favorite FROM games WHERE id = ?))," +
            " hidden_at = COALESCE(hidden_at, (SELECT hidden_at FROM games WHERE id = ?))," +
            " finished_at = COALESCE(finished_at, (SELECT finished_at FROM games WHERE id = ?))," +
            " own_name = COALESCE(own_name, (SELECT own_name FROM games WHERE id = ?))," +
            " play_seconds = play_seconds + (SELECT play_seconds FROM games WHERE id = ?)," +
            " last_played_at = NULLIF(MAX(COALESCE(last_played_at, 0), COALESCE((SELECT last_played_at FROM games WHERE id = ?), 0)), 0) WHERE id = ?", "wwwwwwt"),
        Move("UPDATE play_sessions SET game_id = ? WHERE game_id = ?", "tw"),
        Move("INSERT OR IGNORE INTO collection_games (collection_id, game_id, position) SELECT collection_id, ?, position FROM collection_games WHERE game_id = ?", "tw"),
        // A picture of their own or No box art, unless the other game has a choice of its own.
        Move("UPDATE box_art SET kind = (SELECT kind FROM box_art WHERE game_id = ?) WHERE game_id = ? AND kind NOT IN ('custom', 'hidden')" +
            " AND EXISTS (SELECT 1 FROM box_art WHERE game_id = ? AND kind IN ('custom', 'hidden'))", "wtw"),
        Move("INSERT OR IGNORE INTO box_art (game_id, kind, checked_at) SELECT ?, kind, 0 FROM box_art WHERE game_id = ? AND kind IN ('custom', 'hidden')", "tw"),
        Move("DELETE FROM games WHERE id = ?", "w"),
    )

    /** Tables the cache owns; emptied on sign-out. */
    val RA_CACHE = listOf("ra_achievements", "ra_sets")
}

/**
 * A game in the library grid. [md5] is its RetroAchievements hash, and names its unpacked copy
 * and its cover. [art]: it has a cover to show (boxart/<md5>.jpg).
 */
data class LibraryGame(
    val id: Long, val title: String, val md5: String, val art: ArtKind? = null,
    /** CRC32 of the .z64 bytes, for the player-count table (filters). */
    val crc32: String = "",
    val played: Boolean = false,
    /** In Favourites (games.favorite). */
    val favourite: Boolean = false,
    /** The header's "CRC1-CRC2-CC", the cheat lists' key; null until the ROM is read again (V4). */
    val headerKey: String? = null,
    /** The header's 4-character game code ("NALE"); hacks keep the original's, so the player counts fall back to it. */
    val headerId: String? = null,
    /** Settings › Library's sorts and regions (mockup 2026-11-08). */
    val lastPlayedAt: Long? = null,
    val playSeconds: Long = 0,
    val addedAt: Long = 0,
    /** The header's destination code ('E', 'J', 'P' ...); null until the file is read again (V3), and for disks. */
    val region: Char? = null,
    val revision: Int? = null,
    /** When Hide game hid it; null = shown. */
    val hiddenAt: Long? = null,
    /** When it was picked in its game's Versions (V7); the tile plays the copy played or picked last. */
    val pickedAt: Long? = null,
    /** The header name texture packs are filed under (V8, RomHeader.packName); null until the file is read again. */
    val packName: String? = null,
    /** When the user set it Finished; null = not. */
    val finishedAt: Long? = null,
    /** The name the user gave it (Rename); null = its own. */
    val ownName: String? = null,
) {
    /** The name every screen shows. [title] is the file's name, for matching, saves, logs and reports. */
    val shown: String get() = ownName ?: title
}

/** A collection the user made (Phase 5). Favourites isn't one: it's games.favorite, always first. */
data class GameCollection(val id: Long, val name: String)

/** What a game's tile shows, from `box_art.kind` (V2). Null: no row yet, not looked up. */
enum class ArtKind(val db: String) {
    /** A downloaded cover (ScreenScraper; libretro-thumbnails before 2026-11-07, kept under the same name). */
    Downloaded("libretro"),
    /** Looked up, nothing found: a title tile. */
    None("none"),
    /** A picture the user chose (Details, Change box art). */
    Custom("custom"),
    /** No box art, by the user's choice: a title tile, never looked up again. */
    Hidden("hidden");

    val shows get() = this == Downloaded || this == Custom

    companion object {
        fun of(db: String?) = entries.firstOrNull { it.db == db }
    }
}

/** Everything the Details popup shows. [file] is the most recently seen file's name. */
data class GameDetails(
    val title: String,
    val md5: String,
    val file: String?,
    val regionCode: Char?,
    val revision: Int?,
    val romSize: Long?,
    val lastPlayedAt: Long?,
    val playSeconds: Long,
    val art: ArtKind?,
    /** The libretro cover found for it, kept when the user picks another, so Downloaded art can come back. */
    val cover: String?,
    /** The line under the box art; null when there's nothing to show. */
    val info: GameInfo? = null,
)

/** What ScreenScraper says about a game: the year it came out in its region, who made it, its main genre in English. */
data class GameInfo(val year: String?, val developer: String?, val genre: String?) {
    val empty get() = year == null && developer == null && genre == null
}

/** A game whose cover hasn't been looked up against the current listing: its first file's name, without extension. */
/** A game's box_art row as [LibraryDb.artOfGames] reads it. */
/** One of a game's files; [title]: the game's name as shown. */
data class ShownFile(val md5: String, val title: String, val uri: String, val name: String, val hidden: Boolean)

data class ArtRow(val gameId: Long, val md5: String, val kind: String?, val cover: String?)

/** A cover event for reports: [kind] "none" or "replaced" (with the [cover] it had), [title] the file name without extension. */
data class CoverReport(val md5: String, val header: String?, val kind: String, val cover: String?, val title: String)

data class ArtLookup(val gameId: Long, val md5: String, val fileName: String, val crc32: String = "", val romSize: Long = 0, val cover: String? = null)

/** One of a game's files in a picked ROM folder. */
data class GameFile(val uri: String, val treeUri: String, val name: String)

/**
 * The launcher's database. One instance per process ([get]); SQLiteOpenHelper serialises access.
 * Write-ahead logging, so the library can read while a scan writes, and foreign keys on (SQLite
 * leaves them off by default).
 */
class LibraryDb private constructor(context: Context) :
    SQLiteOpenHelper(context, NAME, null, LibrarySchema.VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        for (sql in LibrarySchema.V1 + LibrarySchema.V2 + LibrarySchema.V3 + LibrarySchema.V4 + LibrarySchema.V5 + LibrarySchema.V6 + LibrarySchema.V7 + LibrarySchema.V8 + LibrarySchema.V9 + LibrarySchema.V11 + LibrarySchema.V12) db.execSQL(sql)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the first. Each later version adds a step here; nothing is ever dropped
        // and rebuilt, since play time and collections can't be scanned back.
        if (oldVersion < 2) for (sql in LibrarySchema.V2) LibrarySchema.step(db, sql)
        if (oldVersion < 3) {
            for (sql in LibrarySchema.V3) LibrarySchema.step(db, sql)
            // Read every file again (a size no file has), so the new columns fill in. Games, play
            // time and covers stay: they're keyed by MD5.
            db.execSQL("UPDATE files SET size = -1")
        }
        if (oldVersion < 4) {
            for (sql in LibrarySchema.V4) LibrarySchema.step(db, sql)
            db.execSQL("UPDATE files SET size = -1")
        }
        if (oldVersion < 5) for (sql in LibrarySchema.V5) LibrarySchema.step(db, sql)
        if (oldVersion < 6) for (sql in LibrarySchema.V6) LibrarySchema.step(db, sql)
        if (oldVersion < 7) for (sql in LibrarySchema.V7) LibrarySchema.step(db, sql)
        if (oldVersion < 8) {
            for (sql in LibrarySchema.V8) LibrarySchema.step(db, sql)
            db.execSQL("UPDATE files SET size = -1")
        }
        if (oldVersion < 9) for (sql in LibrarySchema.V9) LibrarySchema.step(db, sql)
        if (oldVersion < 10) db.execSQL(LibrarySchema.REREAD_NOT_ROMS)
        if (oldVersion < 11) for (sql in LibrarySchema.V11) LibrarySchema.step(db, sql)
        if (oldVersion < 12) for (sql in LibrarySchema.V12) LibrarySchema.step(db, sql)
        // A later version that adds a header column: its SQL, then db.execSQL(LibrarySchema.REREAD_HEADER).
        // Every step goes through LibrarySchema.step and only adds, so a database a downgrade left can be upgraded again.
    }

    /**
     * A build older than the database (a tester going back a version): keep it. The newer versions only added nullable
     * columns, tables and indexes the older code doesn't read, and play time and collections can't be scanned back;
     * SQLiteOpenHelper's default threw and the launcher couldn't open the library (0.2.11 audit low). Updating again
     * runs the newer steps once more through [LibrarySchema.step].
     */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        com.joeysretro.joey64.JLog.i("LibraryDb", "library database $oldVersion kept for this older build ($newVersion)")
    }

    /** The library's game id for ROM MD5 [md5] (.z64 order), or null when it isn't a library game. */
    /** Stable per-copy identity for local Casual starts. Accept exactly one lookup key. */
    fun offlineIdentity(libraryId: Long?, md5: String?): Triple<Long,String,Int>? {
        if ((libraryId == null) == (md5 == null)) return null
        val match = if (libraryId != null) "g.id = ?" else "g.md5 = ?"
        return readableDatabase.rawQuery(
            "SELECT g.id,g.md5,s.ra_game_id FROM games g JOIN ra_sets s ON g.id=s.game_id WHERE $match " +
                "AND s.ra_game_id > 0 AND EXISTS (SELECT 1 FROM files f WHERE f.game_id=g.id)",
            arrayOf(libraryId?.toString() ?: md5!!.lowercase()),
        ).use { c -> if (c.moveToFirst()) Triple(c.getLong(0),c.getString(1),c.getInt(2)) else null }
    }

    fun gameIdByMd5(md5: String): Long? =
        readableDatabase.rawQuery("SELECT id FROM games WHERE md5 = ?", arrayOf(md5.lowercase())).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    /** A game's title (its file's name, never the user's own) and header code. */
    fun titleAndHeader(md5: String): Pair<String?, String?>? =
        readableDatabase.rawQuery("SELECT title, header_id FROM games WHERE md5 = ?", arrayOf(md5.lowercase())).use { c -> if (c.moveToFirst()) c.getString(0) to c.getString(1) else null }

    /** Every name in the library, for leaving out of what is sent: of [md5]'s game its own name only, of the others the title and file name too. */
    fun namesToHide(md5: String): List<String> = buildList {
        readableDatabase.rawQuery("SELECT own_name FROM games WHERE own_name IS NOT NULL", null).use { c -> while (c.moveToNext()) add(c.getString(0)) }
        readableDatabase.rawQuery("SELECT title FROM games WHERE md5 != ? AND title IS NOT NULL", arrayOf(md5.lowercase())).use { c -> while (c.moveToNext()) add(c.getString(0)) }
        readableDatabase.rawQuery("SELECT f.name FROM files f JOIN games g ON g.id = f.game_id WHERE g.md5 != ?", arrayOf(md5.lowercase()))
            .use { c -> while (c.moveToNext()) c.getString(0)?.let { add(it.substringBeforeLast('.')) } }
    }

    /** Adds a finished play session and keeps the game's total and last-played in step. */
    fun recordPlay(gameId: Long, startedAt: Long, seconds: Long) {
        if (seconds <= 0) return
        writableDatabase.transaction {
            // A game that left the library since it was started (its file turned out to be another ROM, [checked]): no play to keep, and no crash
            if (rawQuery("SELECT 1 FROM games WHERE id = ?", arrayOf(gameId.toString())).use { !it.moveToFirst() }) return@transaction
            insertOrThrow("play_sessions", null, ContentValues().apply {
                put("game_id", gameId)
                put("started_at", startedAt)
                put("seconds", seconds)
            })
            execSQL(
                "UPDATE games SET play_seconds = play_seconds + ?, last_played_at = MAX(IFNULL(last_played_at, 0), ?) WHERE id = ?",
                arrayOf<Any>(seconds, startedAt + seconds * 1000, gameId),
            )
        }
    }

    /**
     * The library's lists for Settings › Saves › Back up Joey64 (Saves mockup 2026-11-07): every
     * game by MD5 with its favourite mark and play times, and the collections by name. ROM files and box
     * art aren't in it: the scan finds them again.
     */
    fun exportLists(): org.json.JSONObject {
        val db = readableDatabase
        val games = org.json.JSONArray()
        db.rawQuery("SELECT g.md5, g.crc32, g.header_id, g.title, g.added_at, g.last_played_at, g.favorite, g.hidden_at, g.picked_at, a.kind, g.finished_at, g.own_name" +
            " FROM games g LEFT JOIN box_art a ON a.game_id = g.id", null).use { c ->
            while (c.moveToNext()) games.put(org.json.JSONObject().apply {
                put("md5", c.getString(0)); put("crc32", c.getString(1)); if (!c.isNull(2)) put("header_id", c.getString(2))
                put("title", c.getString(3)); put("added_at", c.getLong(4)); if (!c.isNull(5)) put("last_played_at", c.getLong(5))
                put("favorite", c.getInt(6) != 0); if (!c.isNull(7)) put("hidden_at", c.getLong(7))
                if (!c.isNull(8)) put("picked_at", c.getLong(8))
                // Box-art choices (2026-12-07): No box art travels here; a chosen picture
                // travels as the data folder's boxart/custom/ file (CoverStore), so only the mark is needed.
                if (c.getString(9) == ArtKind.Hidden.db) put("art", ArtKind.Hidden.db)
                if (!c.isNull(10)) put("finished_at", c.getLong(10)); if (!c.isNull(11)) put("own_name", c.getString(11))
            })
        }
        val sessions = org.json.JSONArray()
        db.rawQuery("SELECT g.md5, s.started_at, s.seconds FROM play_sessions s JOIN games g ON g.id = s.game_id", null).use { c ->
            while (c.moveToNext()) sessions.put(org.json.JSONArray().put(c.getString(0)).put(c.getLong(1)).put(c.getLong(2)))
        }
        val collections = org.json.JSONArray()
        db.rawQuery("SELECT id, name, position, created_at FROM collections ORDER BY position", null).use { c ->
            while (c.moveToNext()) {
                val list = org.json.JSONArray()
                db.rawQuery("SELECT g.md5 FROM collection_games cg JOIN games g ON g.id = cg.game_id WHERE cg.collection_id = ? ORDER BY cg.position",
                    arrayOf(c.getLong(0).toString())).use { g -> while (g.moveToNext()) list.put(g.getString(0)) }
                collections.put(org.json.JSONObject().apply { put("name", c.getString(1)); put("position", c.getInt(2)); put("created_at", c.getLong(3)); put("games", list) })
            }
        }
        return org.json.JSONObject().apply { put("games", games); put("sessions", sessions); put("collections", collections); put("art_choices", true); put("own_names", true) }
    }

    /**
     * Brings back [exportLists]' lists: games missing here are added (they show once a ROM folder has
     * them), each game's favourite mark is the backup's, play sessions not here are added (totals worked
     * out again), and a collection of the same name gets the backup's games. Games not in the backup stay.
     */
    fun importLists(o: org.json.JSONObject, now: Long = System.currentTimeMillis()) {
        writableDatabase.transaction {
            fun idOf(md5: String) = rawQuery("SELECT id FROM games WHERE md5 = ?", arrayOf(md5)).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
            val games = o.optJSONArray("games") ?: org.json.JSONArray()
            for (i in 0 until games.length()) {
                val g = games.getJSONObject(i)
                val md5 = g.optString("md5").lowercase().takeIf { it.length == 32 } ?: continue
                insertWithOnConflict("games", null, ContentValues().apply {
                    put("md5", md5); put("crc32", g.optString("crc32")); if (g.has("header_id")) put("header_id", g.optString("header_id"))
                    put("title", g.optString("title", md5)); put("added_at", g.optLong("added_at", now))
                }, SQLiteDatabase.CONFLICT_IGNORE)
                update("games", ContentValues().apply {
                    put("favorite", if (g.optBoolean("favorite")) 1 else 0)
                    if (g.has("hidden_at")) put("hidden_at", g.optLong("hidden_at")) else putNull("hidden_at")
                    // A backup from before Versions keeps the picks made here.
                    if (g.has("picked_at")) put("picked_at", g.optLong("picked_at"))
                    // One from before Finished and Rename keeps what was set here.
                    if (o.optBoolean("own_names")) {
                        if (g.has("finished_at")) put("finished_at", g.optLong("finished_at")) else putNull("finished_at")
                        val own = com.joeysretro.joey64.launcher.library.OwnNames.clean(g.optString("own_name"))
                        if (own != null) put("own_name", own) else putNull("own_name")
                    }
                }, "md5 = ?", arrayOf(md5))
                // No box art comes back; a backup that carries the choices ("art_choices") and doesn't hide this
                // game's cover takes a No box art made here away, so it is looked up again.
                val id = idOf(md5) ?: continue
                if (g.optString("art") == ArtKind.Hidden.db) {
                    val row = ContentValues().apply { put("kind", ArtKind.Hidden.db) }
                    if (update("box_art", row, "game_id = ?", arrayOf(id.toString())) == 0)
                        insertOrThrow("box_art", null, row.apply { put("game_id", id); put("checked_at", 0L) })
                } else if (o.optBoolean("art_choices")) {
                    delete("box_art", "game_id = ? AND kind = ?", arrayOf(id.toString(), ArtKind.Hidden.db))
                }
            }
            val touched = mutableSetOf<Long>()
            val sessions = o.optJSONArray("sessions") ?: org.json.JSONArray()
            for (i in 0 until sessions.length()) {
                val s = sessions.optJSONArray(i) ?: continue
                val id = idOf(s.optString(0).lowercase()) ?: continue
                val at = s.optLong(1); val sec = s.optLong(2)
                val have = rawQuery("SELECT 1 FROM play_sessions WHERE game_id = ? AND started_at = ?", arrayOf(id.toString(), at.toString())).use { it.moveToFirst() }
                if (!have && sec > 0) {
                    insertOrThrow("play_sessions", null, ContentValues().apply { put("game_id", id); put("started_at", at); put("seconds", sec) })
                    touched += id
                }
            }
            for (id in touched) execSQL(
                "UPDATE games SET play_seconds = (SELECT IFNULL(SUM(seconds), 0) FROM play_sessions WHERE game_id = ?1)," +
                    " last_played_at = MAX(IFNULL(last_played_at, 0), (SELECT IFNULL(MAX(started_at + seconds * 1000), 0) FROM play_sessions WHERE game_id = ?1)) WHERE id = ?1",
                arrayOf<Any>(id))
            val collections = o.optJSONArray("collections") ?: org.json.JSONArray()
            for (i in 0 until collections.length()) {
                val c = collections.getJSONObject(i)
                val name = c.optString("name").takeIf { it.isNotBlank() } ?: continue
                var cid = rawQuery("SELECT id FROM collections WHERE name = ?", arrayOf(name)).use { r -> if (r.moveToFirst()) r.getLong(0) else null }
                if (cid == null) {
                    val pos = rawQuery("SELECT IFNULL(MAX(position), -1) + 1 FROM collections", null).use { r -> r.moveToFirst(); r.getInt(0) }
                    cid = insertOrThrow("collections", null, ContentValues().apply { put("name", name); put("position", pos); put("created_at", c.optLong("created_at", now)) })
                }
                // Export always includes an array, even for an intentionally empty collection.
                // Reject incomplete membership so the transaction also rolls back earlier list edits.
                val list = c.optJSONArray("games")
                    ?: throw org.json.JSONException("Missing backup collection membership")
                delete("collection_games", "collection_id = ?", arrayOf(cid.toString()))
                var p = 0
                for (k in 0 until list.length()) {
                    val member = list.opt(k) as? String
                        ?: throw org.json.JSONException("Invalid backup collection member")
                    val id = idOf(member.lowercase())
                        ?: throw org.json.JSONException("Unknown game in backup collection")
                    insertWithOnConflict("collection_games", null, ContentValues().apply { put("collection_id", cid); put("game_id", id); put("position", p++) }, SQLiteDatabase.CONFLICT_IGNORE)
                }
            }
        }
    }

    /** Each game's files' names (game id, file name), for counting their saves (LibraryModel's save counts). */
    fun gameFileNames(): List<Pair<Long, String>> =
        readableDatabase.rawQuery("SELECT game_id, name FROM files WHERE game_id IS NOT NULL", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0) to c.getString(1)) }
        }

    /** The library's files with their game's title, header code and MD5, the newest seen first (OwnSettings names games by them). */
    fun ownFiles(): List<com.joeysretro.joey64.launcher.gamesettings.OwnFile> =
        readableDatabase.rawQuery("SELECT f.name, COALESCE(g.own_name, g.title), g.header_id, g.md5 FROM files f JOIN games g ON g.id = f.game_id ORDER BY f.seen_at DESC", null).use { c ->
            buildList { while (c.moveToNext()) add(com.joeysretro.joey64.launcher.gamesettings.OwnFile(c.getString(0), c.getString(1), c.getString(2), c.getString(3))) }
        }

    /** Every file the library knows, for the scan to compare against (ScanPlanner). */
    fun knownFiles(): List<KnownFile> =
        readableDatabase.rawQuery("SELECT uri, tree_uri, size, modified, game_id, reread FROM files", null).use { c ->
            buildList {
                while (c.moveToNext()) add(KnownFile(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3), if (c.isNull(4)) null else c.getLong(4),
                    headerOnly = c.getString(5) == "header"))
            }
        }

    /**
     * Fills [gameId]'s header columns from [header] (an unchanged file marked for a header re-read, [LibrarySchema.V9])
     * and clears the file's mark. A 64DD disk ([header] null: no cartridge header) only has its mark cleared.
     */
    fun saveHeader(uri: String, gameId: Long, header: RomHeader?) {
        writableDatabase.transaction {
            if (header != null) update("games", ContentValues().apply {
                put("header_id", header.gameCode)
                put("region", header.region.code.code)
                put("revision", header.revision)
                put("header_name", header.packName)
                if (header.crc1 == 0L && header.crc2 == 0L) putNull("header_key")
                else put("header_key", com.joeysretro.joey64.cheats.CheatLogic.keyOf(header))
            }, "id = ?", arrayOf(gameId.toString()))
            execSQL("UPDATE files SET reread = NULL WHERE uri = ?", arrayOf<Any>(uri))
        }
    }

    /**
     * Records a file the scan read: its game, added by MD5 when the library hasn't seen it (any
     * copy of a game, zipped or not, in any byte order, is the same game), then the file's row.
     * [info] null = not an N64 ROM: the file is still recorded, so it isn't read again until it
     * changes. Returns the game's id. (No UPSERT: Android 10 ships SQLite 3.22.)
     */
    fun saveRead(file: FoundRom, info: RomInfo?, title: String, now: Long, unchecked: Unchecked? = null): Long? {
        var gameId: Long? = null
        var added = false
        writableDatabase.transaction {
            if (info != null) {
                added = insertWithOnConflict("games", null, ContentValues().apply {
                    put("md5", info.md5)
                    put("crc32", info.crc32)
                    put("header_id", info.header.gameCode)
                    put("title", title)
                    put("added_at", now)
                }, SQLiteDatabase.CONFLICT_IGNORE) != -1L
                gameId = rawQuery("SELECT id FROM games WHERE md5 = ?", arrayOf(info.md5)).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
                update("games", ContentValues().apply {
                    put("header_id", info.header.gameCode)
                    put("region", info.header.region.code.code)
                    put("revision", info.header.revision)
                    put("rom_size", info.size)
                    put("header_name", info.header.packName)
                    // A 64DD disk has no header CRCs, so no cheat-list key (every disk would share 00000000-00000000-4A).
                    if (info.header.crc1 == 0L && info.header.crc2 == 0L) putNull("header_key")
                    else put("header_key", com.joeysretro.joey64.cheats.CheatLogic.keyOf(info.header))
                }, "md5 = ?", arrayOf(info.md5))
            }
            val row = ContentValues().apply {
                put("uri", file.uri)
                put("tree_uri", file.treeUri)
                put("name", file.name)
                put("size", file.size)
                put("modified", file.modified)
                put("game_id", gameId)
                put("seen_at", now)
                if (unchecked != null) put("reread", unchecked.mark + if (added) "-own" else "") else putNull("reread")   // a whole read fills every column
            }
            if (update("files", row, "uri = ?", arrayOf(file.uri)) == 0) insertOrThrow("files", null, row)
        }
        return gameId
    }

    /** How a file told without reading all of it ([saveRead]) is still to be read whole: [Later] by itself too, [Play] (a zip) only before its first play. */
    enum class Unchecked(val mark: String) { Later("whole"), Play("whole-play") }

    /** The files whose game was told without reading all of them, to be read later, each with that game's MD5; [uri]: that file, a zip too. */
    fun uncheckedFiles(uri: String? = null): List<Pair<FoundRom, String>> =
        readableDatabase.rawQuery("SELECT f.uri, f.tree_uri, f.name, f.size, f.modified, g.md5 FROM files f JOIN games g ON g.id = f.game_id WHERE f.reread LIKE 'whole%'" +
            (if (uri != null) " AND f.uri = ?" else " AND f.reread NOT LIKE '${Unchecked.Play.mark}%'") + " ORDER BY f.name", uri?.let { arrayOf(it) }).use { c ->
            buildList { while (c.moveToNext()) add(FoundRom(c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getLong(4)) to c.getString(5)) }
        }

    /**
     * [file], taken for the game with the MD5 [takenFor], was read whole: [info]. True when it is another ROM and has its
     * own game now, false when it is that game, null when the library has the file no more, or changed. A game that is in
     * the library only through this file becomes the ROM's own as it is, so its favourite, collections, hiding and play
     * time stay with what the user sees; a game of other files, or one known from before, keeps what it has.
     */
    fun checked(file: FoundRom, takenFor: String, info: RomInfo?, title: String, now: Long): Boolean? {
        var other: Boolean? = null
        writableDatabase.transaction {
            val row = rawQuery("SELECT game_id, reread FROM files WHERE uri = ? AND size = ? AND modified = ? AND reread LIKE 'whole%'",
                arrayOf(file.uri, file.size.toString(), file.modified.toString())).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) to c.getString(1) else null }
                ?: return@transaction
            val was = row.first
            if (info?.md5 == takenFor) {
                execSQL("UPDATE files SET reread = NULL WHERE uri = ?", arrayOf<Any>(file.uri))
                other = false
                return@transaction
            }
            val alone = rawQuery("SELECT 1 FROM files WHERE game_id = ? AND uri != ?", arrayOf(was.toString(), file.uri)).use { !it.moveToFirst() }
            if (info != null && row.second.endsWith("-own") && alone) {
                val there = rawQuery("SELECT id FROM games WHERE md5 = ?", arrayOf(info.md5)).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
                for (sql in LibrarySchema.becomes(there != null))
                    execSQL(sql.sql, sql.args.map { when (it) { 'w' -> was; 't' -> there!!; 'm' -> info.md5; else -> info.crc32 } }.toTypedArray<Any>())
            }
            saveRead(file, info, title, now)
            // The game it leaves may be named after it: that one goes by a file of its own now
            rawQuery("SELECT name FROM files WHERE game_id = ? ORDER BY name LIMIT 1", arrayOf(was.toString())).use { if (it.moveToFirst()) it.getString(0) else null }?.let {
                if (!alone) execSQL("UPDATE games SET title = ? WHERE id = ? AND title = ?", arrayOf<Any>(com.joeysretro.joey64.launcher.library.ScanPlanner.titleOf(it), was, title))
            }
            other = true
        }
        return other
    }

    /** The game of the file [uri], as [gamesWithCode] gives them. */
    fun gameOfFile(uri: String): LibraryGame? =
        readableDatabase.rawQuery("SELECT g.id, g.title, g.md5, g.header_id FROM files f JOIN games g ON g.id = f.game_id WHERE f.uri = ?", arrayOf(uri)).use { c ->
            if (c.moveToFirst()) LibraryGame(c.getLong(0), c.getString(1), c.getString(2), headerId = c.getString(3)) else null
        }

    fun markSeen(uris: Collection<String>, now: Long) {
        if (uris.isEmpty()) return
        writableDatabase.transaction {
            for (u in uris) execSQL("UPDATE files SET seen_at = ? WHERE uri = ?", arrayOf<Any>(now, u))
        }
    }

    /** Files that left their folder. Their games stay (play time and collections can't be scanned back); the library lists games with a file. */
    /** Games per ROM folder (tree URI), files not read yet or not ROMs left out. */
    fun gamesPerFolder(): Map<String, Int> =
        readableDatabase.rawQuery("SELECT tree_uri, COUNT(DISTINCT game_id) FROM files WHERE game_id IS NOT NULL GROUP BY tree_uri", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
        }

    /** Games in [treeUri] that no other folder has: the ones that leave the library with it. */
    fun gamesOnlyIn(treeUri: String): Int =
        readableDatabase.rawQuery("SELECT COUNT(DISTINCT f.game_id) FROM files f WHERE f.tree_uri = ? AND f.game_id IS NOT NULL" +
            " AND NOT EXISTS (SELECT 1 FROM files o WHERE o.game_id = f.game_id AND o.tree_uri <> ?)", arrayOf(treeUri, treeUri)).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    /** Games whose every file is in one of [trees]: greyed while those folders can't be reached (problem screens 2026-11-08). */
    fun gamesOnlyInAny(trees: Set<String>): Set<Long> {
        if (trees.isEmpty()) return emptySet()
        val marks = trees.joinToString(",") { "?" }
        return readableDatabase.rawQuery("SELECT game_id FROM files WHERE game_id IS NOT NULL GROUP BY game_id" +
            " HAVING SUM(CASE WHEN tree_uri IN ($marks) THEN 0 ELSE 1 END) = 0", trees.toTypedArray()).use { c ->
            buildSet { while (c.moveToNext()) add(c.getLong(0)) }
        }
    }

    /** A ROM folder taken off the list: its files go, its games stay (play time, favourites). */
    fun forgetFolder(treeUri: String) {
        writableDatabase.delete("files", "tree_uri = ?", arrayOf(treeUri))
    }

    /** Removes the files of every folder but [trees] (nothing when [trees] is empty); how many went. */
    fun forgetFoldersBut(trees: Set<String>): Int {
        if (trees.isEmpty()) return 0
        val known = readableDatabase.rawQuery("SELECT DISTINCT tree_uri FROM files", null).use { c ->
            buildList { while (c.moveToNext()) if (!c.isNull(0)) add(c.getString(0)) }
        }
        var n = 0
        for (t in known) if (t !in trees) n += writableDatabase.delete("files", "tree_uri = ?", arrayOf(t))
        return n
    }

    fun forgetFiles(uris: Collection<String>) {
        if (uris.isEmpty()) return
        writableDatabase.transaction {
            for (u in uris) delete("files", "uri = ?", arrayOf(u))
        }
    }

    /** The library: every game with at least one file in a ROM folder, by title; hidden ones too ([LibraryGame.hiddenAt]). */
    fun libraryGames(): List<LibraryGame> =
        readableDatabase.rawQuery(
            "SELECT g.id, g.title, g.md5, a.kind, g.crc32, g.last_played_at IS NOT NULL, g.favorite, g.header_key, g.header_id," +
                " g.last_played_at, g.play_seconds, g.added_at, g.region, g.revision, g.hidden_at, g.picked_at, g.header_name, g.finished_at, g.own_name FROM games g LEFT JOIN box_art a ON a.game_id = g.id" +
                " WHERE EXISTS (SELECT 1 FROM files f WHERE f.game_id = g.id) ORDER BY COALESCE(g.own_name, g.title) COLLATE NOCASE",
            null,
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(LibraryGame(c.getLong(0), c.getString(1), c.getString(2), ArtKind.of(c.getString(3)),
                    crc32 = c.getString(4), played = c.getInt(5) != 0, favourite = c.getInt(6) != 0, headerKey = c.getString(7),
                    headerId = c.getString(8), lastPlayedAt = if (c.isNull(9)) null else c.getLong(9), playSeconds = c.getLong(10),
                    addedAt = c.getLong(11), region = if (c.isNull(12)) null else c.getInt(12).toChar(),
                    revision = if (c.isNull(13)) null else c.getInt(13), hiddenAt = if (c.isNull(14)) null else c.getLong(14),
                    pickedAt = if (c.isNull(15)) null else c.getLong(15), packName = c.getString(16),
                    finishedAt = if (c.isNull(17)) null else c.getLong(17), ownName = c.getString(18)))
            }
        }.also { com.joeysretro.joey64.launcher.library.OwnNames.set(it) }

    // ---- Collections (Phase 5; tables from V1) -----------------------------------------------------

    /** The user's collections, oldest first (Favourites isn't one; see [setFavourite]). */
    fun collections(): List<GameCollection> =
        readableDatabase.rawQuery("SELECT id, name FROM collections ORDER BY position, id", null).use { c ->
            buildList { while (c.moveToNext()) add(GameCollection(c.getLong(0), c.getString(1))) }
        }

    /** Which games each collection holds: collection id to game ids. */
    fun collectionGames(): Map<Long, Set<Long>> =
        readableDatabase.rawQuery("SELECT collection_id, game_id FROM collection_games", null).use { c ->
            val m = HashMap<Long, MutableSet<Long>>()
            while (c.moveToNext()) m.getOrPut(c.getLong(0)) { HashSet() }.add(c.getLong(1))
            m
        }

    /** Hide game (Settings › Library › Hidden games shows it again): [at] when, null to show it. */
    fun setHidden(gameId: Long, at: Long?) {
        writableDatabase.execSQL("UPDATE games SET hidden_at = ? WHERE id = ?", arrayOf<Any?>(at, gameId))
    }

    /** Finished: [at] when, null to take it off. [ids]: every copy of the game. */
    fun setFinished(ids: Collection<Long>, at: Long?) = writableDatabase.transaction {
        for (id in ids) execSQL("UPDATE games SET finished_at = ? WHERE id = ?", arrayOf<Any?>(at, id))
    }

    /** Rename: null gives the game its own name back. [ids]: every copy of the game. */
    fun setOwnName(ids: Collection<Long>, name: String?) = writableDatabase.transaction {
        for (id in ids) execSQL("UPDATE games SET own_name = ? WHERE id = ?", arrayOf<Any?>(name, id))
    }

    /** The user's own name for the game in a file named [file], or null. */
    fun ownNameOf(file: String): String? =
        readableDatabase.rawQuery("SELECT g.own_name FROM files f JOIN games g ON g.id = f.game_id WHERE f.name = ? AND g.own_name IS NOT NULL LIMIT 1", arrayOf(file)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    /** Versions › Select: the copy its game's tile plays from now on (until another is played or picked). */
    fun setPicked(gameId: Long, at: Long) {
        writableDatabase.execSQL("UPDATE games SET picked_at = ? WHERE id = ?", arrayOf<Any?>(at, gameId))
    }

    fun setFavourite(gameId: Long, on: Boolean) {
        writableDatabase.execSQL("UPDATE games SET favorite = ? WHERE id = ?", arrayOf<Any>(if (on) 1 else 0, gameId))
    }

    /** Puts [gameId] in collection [collectionId], or takes it out. */
    fun setInCollection(collectionId: Long, gameId: Long, on: Boolean) {
        writableDatabase.transaction {
            if (on) insertWithOnConflict("collection_games", null, ContentValues().apply {
                put("collection_id", collectionId)
                put("game_id", gameId)
                put("position", System.currentTimeMillis())
            }, SQLiteDatabase.CONFLICT_IGNORE)
            else delete("collection_games", "collection_id = ? AND game_id = ?", arrayOf(collectionId.toString(), gameId.toString()))
        }
    }

    /** A name already in use, ignoring case and the spaces around it; Favourites is taken too. [except]: renaming that one. */
    fun nameTaken(name: String, except: Long? = null): Boolean {
        val n = name.trim()
        if (n.equals(FAVOURITES, ignoreCase = true)) return true
        return collections().any { it.id != except && it.name.equals(n, ignoreCase = true) }
    }

    /** A new collection named [name] (trimmed), last in the list; null when the name is taken. */
    fun newCollection(name: String, now: Long = System.currentTimeMillis()): Long? {
        if (name.isBlank() || nameTaken(name)) return null
        return writableDatabase.insertOrThrow("collections", null, ContentValues().apply {
            put("name", name.trim())
            put("position", now)
            put("created_at", now)
        })
    }

    fun renameCollection(id: Long, name: String): Boolean {
        if (name.isBlank() || nameTaken(name, except = id)) return false
        writableDatabase.update("collections", ContentValues().apply { put("name", name.trim()) }, "id = ?", arrayOf(id.toString()))
        return true
    }

    /** Deletes the collection only; its games stay in the library. */
    fun deleteCollection(id: Long) {
        writableDatabase.delete("collections", "id = ?", arrayOf(id.toString()))
    }

    /** The library game with a file whose [nameOf] (its save name) is [saveName]: whose recovery state it is. */
    /** The newest file name (of a game) whose [nameOf] is [key], or null. */
    fun fileNameWith(key: String, nameOf: (String) -> String): String? =
        readableDatabase.rawQuery("SELECT name FROM files WHERE game_id IS NOT NULL ORDER BY seen_at DESC", null).use { c ->
            var found: String? = null
            while (found == null && c.moveToNext()) c.getString(0).let { if (nameOf(it) == key) found = it }
            found
        }

    fun gameWithFile(saveName: String, nameOf: (String) -> String): LibraryGame? {
        val id = readableDatabase.rawQuery("SELECT name, game_id FROM files WHERE game_id IS NOT NULL ORDER BY seen_at DESC", null).use { c ->
            var found: Long? = null
            while (found == null && c.moveToNext()) if (nameOf(c.getString(0)) == saveName) found = c.getLong(1)
            found
        } ?: return null
        return libraryGames().firstOrNull { it.id == id }
    }

    fun details(gameId: Long): GameDetails? =
        readableDatabase.rawQuery(
            "SELECT g.title, g.md5, (SELECT f.name FROM files f WHERE f.game_id = g.id ORDER BY f.seen_at DESC LIMIT 1)," +
                " g.region, g.revision, g.rom_size, g.last_played_at, g.play_seconds, a.kind, a.cover, i.year, i.developer, i.genre" +
                " FROM games g LEFT JOIN box_art a ON a.game_id = g.id LEFT JOIN game_info i ON i.game_id = g.id WHERE g.id = ?",
            arrayOf(gameId.toString()),
        ).use { c ->
            if (!c.moveToFirst()) null
            else GameDetails(
                title = c.getString(0), md5 = c.getString(1), file = c.getString(2),
                regionCode = if (c.isNull(3)) null else c.getInt(3).toChar(), revision = if (c.isNull(4)) null else c.getInt(4), romSize = if (c.isNull(5)) null else c.getLong(5),
                lastPlayedAt = if (c.isNull(6)) null else c.getLong(6), playSeconds = c.getLong(7),
                art = ArtKind.of(c.getString(8)), cover = c.getString(9),
                info = GameInfo(c.getString(10), c.getString(11), c.getString(12)).takeIf { !it.empty },
            )
        }

    /** Library games with no [GameInfo] looked up yet, or nothing found when checked before [olderThan]. */
    fun infoToLookUp(olderThan: Long): List<ArtLookup> =
        readableDatabase.rawQuery(
            "SELECT g.id, g.md5, (SELECT f.name FROM files f WHERE f.game_id = g.id ORDER BY f.seen_at DESC LIMIT 1) n, g.crc32, g.rom_size, a.cover" +
                " FROM games g LEFT JOIN box_art a ON a.game_id = g.id LEFT JOIN game_info i ON i.game_id = g.id" +
                " WHERE n IS NOT NULL AND (i.game_id IS NULL OR (i.year IS NULL AND i.developer IS NULL AND i.genre IS NULL AND i.checked_at < ?))" +
                " ORDER BY g.last_played_at IS NULL, g.last_played_at DESC, g.title COLLATE NOCASE",
            arrayOf(olderThan.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(ArtLookup(c.getLong(0), c.getString(1), c.getString(2).substringBeforeLast('.'), c.getString(3) ?: "", if (c.isNull(4)) 0 else c.getLong(4), c.getString(5))) } }

    /** Keeps [info] for [gameId]; null: looked up, nothing to show. */
    fun setInfo(gameId: Long, info: GameInfo?, checkedAt: Long) {
        writableDatabase.insertWithOnConflict("game_info", null, ContentValues().apply {
            put("game_id", gameId)
            put("year", info?.year)
            put("developer", info?.developer)
            put("genre", info?.genre)
            put("checked_at", checkedAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** [gameId] shows a picture the user chose. */
    fun hasCustomArt(gameId: Long): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM box_art WHERE game_id = ? AND kind = ?", arrayOf(gameId.toString(), ArtKind.Custom.db)).use { it.moveToFirst() }

    /** The user's Change box art choice: [kind] Custom, Hidden, or Downloaded again; the downloaded cover's name stays. */
    fun chooseArt(gameId: Long, kind: ArtKind) {
        writableDatabase.transaction {
            val row = ContentValues().apply { put("kind", kind.db) }
            if (update("box_art", row, "game_id = ?", arrayOf(gameId.toString())) == 0) {
                insertOrThrow("box_art", null, row.apply { put("game_id", gameId); put("checked_at", 0L) })
            }
        }
    }

    /**
     * Games whose cover to look up: never looked up, or "none" when checked before [listedAt] or
     * against libretro-thumbnails (cover null; ScreenScraper's "none" rows say "screenscraper").
     * Library games only.
     */
    fun artToLookUp(listedAt: Long): List<ArtLookup> =
        readableDatabase.rawQuery(
            "SELECT g.id, g.md5, (SELECT f.name FROM files f WHERE f.game_id = g.id ORDER BY f.seen_at DESC LIMIT 1) n, g.crc32, g.rom_size" +
                " FROM games g LEFT JOIN box_art a ON a.game_id = g.id" +
                " WHERE n IS NOT NULL AND (a.kind IS NULL OR (a.kind = 'none' AND (a.checked_at < ? OR a.cover IS NULL))) ORDER BY g.title COLLATE NOCASE",
            arrayOf(listedAt.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(ArtLookup(c.getLong(0), c.getString(1), c.getString(2).substringBeforeLast('.'), c.getString(3) ?: "", if (c.isNull(4)) 0 else c.getLong(4))) } }

    /**
     * Reports: library games ScreenScraper had no cover for ("none"), and games whose downloaded cover
     * (ScreenScraper's or Joey64's own) the user replaced with their own image or No box art: chooseArt
     * changes the kind only, so the cover it had is still in the row.
     */
    fun coverReports(): List<CoverReport> =
        readableDatabase.rawQuery(
            "SELECT g.md5, g.header_id, a.kind, a.cover, (SELECT f.name FROM files f WHERE f.game_id = g.id ORDER BY f.seen_at DESC LIMIT 1) n" +
                " FROM games g JOIN box_art a ON a.game_id = g.id" +
                " WHERE n IS NOT NULL AND ((a.kind = 'none' AND a.cover = 'screenscraper')" +
                " OR (a.kind IN ('custom', 'hidden') AND (a.cover LIKE 'screenscraper:%' OR a.cover LIKE 'joey64:%')))" +
                " ORDER BY g.title COLLATE NOCASE",
            null,
        ).use { c -> buildList { while (c.moveToNext()) add(CoverReport(c.getString(0), c.getString(1), if (c.getString(2) == "none") "none" else "replaced", c.getString(3), c.getString(4).substringBeforeLast('.'))) } }

    /** The ROM header's game code ("NSME") of each game in [md5s] that has one. */
    fun headersOf(md5s: Set<String>): Map<String, String> {
        if (md5s.isEmpty()) return emptyMap()
        return md5s.chunked(500).flatMap { chunk ->
            readableDatabase.rawQuery("SELECT md5, header_id FROM games WHERE header_id IS NOT NULL AND md5 IN (" + chunk.joinToString(",") { "?" } + ")",
                chunk.toTypedArray()).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) } }
        }.toMap()
    }

    /** Library games with an MD5 in [md5s], with what their tile shows now (kind and cover null: not looked up yet). */
    fun artOfGames(md5s: Set<String>): List<ArtRow> {
        if (md5s.isEmpty()) return emptyList()
        return md5s.chunked(500).flatMap { chunk ->
            readableDatabase.rawQuery(
                "SELECT g.id, g.md5, a.kind, a.cover FROM games g LEFT JOIN box_art a ON a.game_id = g.id" +
                    " WHERE g.md5 IN (" + chunk.joinToString(",") { "?" } + ") AND EXISTS (SELECT 1 FROM files f WHERE f.game_id = g.id)",
                chunk.toTypedArray(),
            ).use { c -> buildList { while (c.moveToNext()) add(ArtRow(c.getLong(0), c.getString(1), c.getString(2), c.getString(3))) } }
        }
    }

    /** Every library game's files, the newest first: for the box art folder. */
    fun filesByGame(): List<ShownFile> =
        readableDatabase.rawQuery("SELECT g.md5, g.title, g.own_name, f.uri, f.name, g.hidden_at IS NOT NULL FROM files f JOIN games g ON g.id = f.game_id ORDER BY f.seen_at DESC, f.id", null)
            .use { c -> buildList { while (c.moveToNext()) add(ShownFile(c.getString(0), c.getString(2) ?: c.getString(1), c.getString(3), c.getString(4), c.getInt(5) != 0)) } }

    /** Game [gameId]'s cover is looked up again. */
    fun forgetArt(gameId: Long) { writableDatabase.delete("box_art", "game_id = ?", arrayOf(gameId.toString())) }

    /** Covers in no folder Joey64 can reach (the data folder was lost): those games are looked up again. [has]: by MD5 and chosen or not. */
    fun forgetLostArt(has: (md5: String, custom: Boolean) -> Boolean): Int {
        val gone = readableDatabase.rawQuery("SELECT a.game_id, g.md5, a.kind FROM box_art a JOIN games g ON g.id = a.game_id WHERE a.kind IN (?, ?)",
            arrayOf(ArtKind.Downloaded.db, ArtKind.Custom.db)).use { c ->
            buildList { while (c.moveToNext()) if (!has(c.getString(1), c.getString(2) == ArtKind.Custom.db)) add(c.getLong(0)) } }
        writableDatabase.transaction { for (id in gone) delete("box_art", "game_id = ?", arrayOf(id.toString())) }
        return gone.size
    }

    /** Debug builds only (SHOW boxart-reset): downloaded and not-found covers are looked up again; custom and hidden stay. */
    fun debugForgetArt() {
        writableDatabase.delete("box_art", "kind IN ('libretro', 'none')", null)
    }

    /** Records what [gameId] shows; see [LibrarySchema.V2]. */
    /**
     * Marks the "none" covers of games with an MD5 in [md5s], checked before [before], for a lookup at the next run
     * (checked_at 0). Returns how many.
     */
    fun retryNone(md5s: Set<String>, before: Long): Int {
        if (md5s.isEmpty() || before <= 0) return 0
        var n = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (chunk in md5s.chunked(500)) {
                db.compileStatement("UPDATE box_art SET checked_at = 0 WHERE kind = 'none' AND checked_at > 0 AND checked_at < ? " +
                    "AND game_id IN (SELECT id FROM games WHERE md5 IN (" + chunk.joinToString(",") { "?" } + "))").use { st ->
                    st.bindLong(1, before)
                    chunk.forEachIndexed { i, m -> st.bindString(i + 2, m) }
                    n += st.executeUpdateDelete()
                }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        return n
    }

    /**
     * A box-art run's result for [gameId], unless the user chose its cover meanwhile (Custom or No box art): a run lists
     * its games when it starts, and a choice made while it ran was replaced when it got there (box-art audit 2026-11-22).
     */
    fun setLookedUpArt(gameId: Long, kind: String, cover: String?, checkedAt: Long) {
        writableDatabase.transaction {
            val row = ContentValues().apply { put("kind", kind); put("cover", cover); put("checked_at", checkedAt) }
            if (update("box_art", row, "game_id = ? AND kind NOT IN (?, ?)", arrayOf(gameId.toString(), ArtKind.Custom.db, ArtKind.Hidden.db)) == 0)
                insertWithOnConflict("box_art", null, row.apply { put("game_id", gameId) }, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    fun setArt(gameId: Long, kind: String, cover: String?, checkedAt: Long) {
        writableDatabase.insertWithOnConflict("box_art", null, ContentValues().apply {
            put("game_id", gameId)
            put("kind", kind)
            put("cover", cover)
            put("checked_at", checkedAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Games in the library whose header game code is [code] ("CFZJ"), most recently played first: a 64DD disk's cartridge. */
    fun gamesWithCode(code: String): List<LibraryGame> =
        readableDatabase.rawQuery("SELECT g.id, g.title, g.md5 FROM games g WHERE g.header_id = ? " +
            "AND EXISTS (SELECT 1 FROM files f WHERE f.game_id = g.id) ORDER BY g.last_played_at DESC", arrayOf(code)).use { c ->
            buildList { while (c.moveToNext()) add(LibraryGame(c.getLong(0), c.getString(1), c.getString(2))) }
        }

    /** A game's files, most recently seen first (the same ROM can sit in two folders). */
    fun filesOf(gameId: Long): List<GameFile> =
        readableDatabase.rawQuery("SELECT uri, tree_uri, name FROM files WHERE game_id = ? ORDER BY seen_at DESC", arrayOf(gameId.toString())).use { c ->
            buildList { while (c.moveToNext()) add(GameFile(c.getString(0), c.getString(1), c.getString(2))) }
        }

    /** The CRC-32 of each ROM file's game, by the file's URI (which ROM a .bps patch is for). */
    fun crcOfFiles(): Map<String, String> =
        readableDatabase.rawQuery("SELECT f.uri, g.crc32 FROM files f JOIN games g ON g.id = f.game_id", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
        }

    /** The name and the game's MD5 of each ROM file of the library, by the file's URI. */
    fun namesOfFiles(): Map<String, Pair<String, String>> =
        readableDatabase.rawQuery("SELECT f.uri, f.name, g.md5 FROM files f JOIN games g ON g.id = f.game_id", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1) to c.getString(2)) }
        }

    /** The library's file [uri] (a patch) goes by [name] from now on, its game too when that was called after this file alone. */
    fun renameFile(uri: String, name: String) = writableDatabase.transaction {
        rawQuery("SELECT f.name, f.game_id FROM files f WHERE f.uri = ? AND f.game_id IS NOT NULL", arrayOf(uri)).use { c ->
            if (c.moveToFirst()) c.getString(0) to c.getLong(1) else null
        }?.let { (old, game) ->
            execSQL("UPDATE files SET name = ? WHERE uri = ?", arrayOf<Any>(name, uri))
            execSQL("UPDATE games SET title = ? WHERE id = ? AND title = ? AND NOT EXISTS (SELECT 1 FROM files WHERE game_id = ? AND uri <> ?)",
                arrayOf<Any>(ScanPlanner.titleOf(name), game, ScanPlanner.titleOf(old), game, uri))
        }
    }

    /** The file [uri] of a game, named as the library names it (a patch may have a name of its own there, PatchNames). */
    fun fileRow(uri: String): GameFile? =
        readableDatabase.rawQuery("SELECT uri, tree_uri, name FROM files WHERE uri = ? AND game_id IS NOT NULL", arrayOf(uri)).use { c ->
            if (c.moveToFirst()) GameFile(c.getString(0), c.getString(1), c.getString(2)) else null
        }

    /** Files in the ROM folders read and found not to be N64 ROMs (kept so they aren't read again), by name. */
    data class FileRow(val name: String, val uri: String, val size: Long, val modified: Long = 0)

    // Keep negative cache entries, but exclude other systems before the report limit and IPL lookup.
    private val reportableFile = RomFolderRules.sharedExtensions.joinToString(" AND ") { "name NOT LIKE '%.$it'" }

    fun notRomFiles(limit: Int): List<FileRow> =
        readableDatabase.rawQuery("SELECT name, uri, size FROM files WHERE game_id IS NULL AND $reportableFile ORDER BY name LIMIT ?", arrayOf(limit.toString())).use { c ->
            buildList { while (c.moveToNext()) add(FileRow(c.getString(0), c.getString(1), c.getLong(2))) }
        }

    /** The not-ROM files of exactly [size] bytes (a 64DD IPL dump is 4 MiB), every one, by name. */
    fun notRomFilesOfSize(size: Long): List<FileRow> =
        readableDatabase.rawQuery("SELECT name, uri, size, modified FROM files WHERE game_id IS NULL AND size = ? AND $reportableFile ORDER BY name", arrayOf(size.toString())).use { c ->
            buildList { while (c.moveToNext()) add(FileRow(c.getString(0), c.getString(1), c.getLong(2), c.getLong(3))) }
        }

    /** Games with at least one file in a ROM folder: the library. */
    fun gameCount(): Int =
        readableDatabase.rawQuery("SELECT COUNT(DISTINCT game_id) FROM files WHERE game_id IS NOT NULL", null).use { c -> c.moveToFirst(); c.getInt(0) }

    /**
     * The progress cache: the set of the game with RetroAchievements hash [md5], as rc_client gave it
     * ([game] its summary, [list] its achievements). False when the game isn't in the library.
     */
    fun saveAchievements(md5: String, game: org.json.JSONObject, list: String, now: Long = System.currentTimeMillis()): Boolean {
        val db = writableDatabase
        val id = db.rawQuery("SELECT id FROM games WHERE md5 = ?", arrayOf(md5.lowercase())).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
            ?: return false
        db.insertWithOnConflict("ra_sets", null, ContentValues().apply {
            put("game_id", id); put("ra_game_id", game.optInt("id")); put("title", game.optString("title"))
            put("achievements", game.optInt("achievements")); put("points", game.optInt("points"))
            put("earned", game.optInt("unlocked")); put("earned_hardcore", 0); put("fetched_at", now)
            put("badge", game.optString("badge")); put("game_json", game.toString()); put("list_json", list)
        }, SQLiteDatabase.CONFLICT_REPLACE)
        return true
    }

    /**
     * The library's games whose achievements aren't kept yet, or were looked up ([RaLibraryFetch], marked "fetched")
     * before [olderThan] or by an older look-up ([RaLibraryFetch.FETCH_VERSION]); rc_client's own progress from a play is
     * never replaced by a look-up.
     */
    fun md5sNeedingSets(olderThan: Long): List<String> =
        readableDatabase.rawQuery(
            "SELECT g.md5 FROM games g WHERE g.md5 IS NOT NULL AND EXISTS (SELECT 1 FROM files f WHERE f.game_id = g.id)" +
                " AND NOT EXISTS (SELECT 1 FROM ra_sets s WHERE s.game_id = g.id AND s.game_json IS NOT NULL" +
                " AND (s.game_json NOT LIKE '%\"fetched\":true%' OR (s.fetched_at >= ?" +
                " AND s.game_json LIKE '%\"fetchedV\":${com.joeysretro.joey64.achievements.RaLibraryFetch.FETCH_VERSION}%')))",
            arrayOf("$olderThan"),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0).lowercase()) } }

    /** Includes played games. Refreshing definitions must not replace a player's saved progress. */
    fun librarySetGames(): Map<String, Int> =
        readableDatabase.rawQuery(
            "SELECT g.md5, COALESCE(s.ra_game_id, 0) FROM games g LEFT JOIN ra_sets s ON s.game_id=g.id WHERE g.md5 IS NOT NULL AND EXISTS (SELECT 1 FROM files f WHERE f.game_id = g.id)",
            null,
        ).use { c -> buildMap { while (c.moveToNext()) put(c.getString(0).lowercase(), c.getInt(1)) } }

    /** A look-up's sets, unless a play kept rc_client's own in the meantime. */
    fun saveFetchedAchievements(md5: String, game: org.json.JSONObject, list: String): Boolean {
        val own = readableDatabase.rawQuery(
            "SELECT 1 FROM ra_sets s JOIN games g ON g.id = s.game_id WHERE g.md5 = ? AND s.game_json IS NOT NULL AND s.game_json NOT LIKE '%\"fetched\":true%'",
            arrayOf(md5.lowercase())).use { it.moveToFirst() }
        return !own && saveAchievements(md5, game, list)
    }

    /** Every cached set: (game id, its summary JSON, the game's last-played ms). */
    fun achievementGames(): List<Triple<Long, String, Long>> =
        readableDatabase.rawQuery(
            "SELECT s.game_id, s.game_json, COALESCE(g.last_played_at, 0) FROM ra_sets s JOIN games g ON g.id = s.game_id WHERE s.game_json IS NOT NULL", null,
        ).use { c -> buildList { while (c.moveToNext()) add(Triple(c.getLong(0), c.getString(1), c.getLong(2))) } }

    /** One game's cached set: (summary JSON, achievement list JSON, when it was kept), or null. */
    fun achievementsOf(gameId: Long): Triple<String, String, Long>? =
        readableDatabase.rawQuery("SELECT game_json, list_json, fetched_at FROM ra_sets WHERE game_id = ? AND game_json IS NOT NULL", arrayOf("$gameId"))
            .use { c -> if (c.moveToFirst()) Triple(c.getString(0), c.getString(1) ?: "[]", c.getLong(2)) else null }

    /** Achievement [id] of [gameId] was earned with no connection: its kept set shows it. */
    fun markEarned(gameId: Long, id: Int, atMs: Long) {
        writableDatabase.transaction { changeSet(gameId) { g, l -> com.joeysretro.joey64.achievements.RaCache.earned(g, l, id, atMs) } }
    }

    /**
     * Every kept copy of RetroAchievements' game [raGameId], with [change] made to its summary and list (null: none).
     * Not a new look-up of the set, so when it was kept stays. Whether any copy changed.
     */
    fun changeSets(raGameId: Int, change: (String, String) -> Pair<org.json.JSONObject, String>?): Boolean {
        var any = false
        writableDatabase.transaction {
            val ids = rawQuery("SELECT game_id FROM ra_sets WHERE ra_game_id = ? AND game_json IS NOT NULL", arrayOf("$raGameId"))
                .use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
            for (id in ids) if (changeSet(id, change)) any = true
        }
        return any
    }

    private fun changeSet(gameId: Long, change: (String, String) -> Pair<org.json.JSONObject, String>?): Boolean {
        val (game, list) = achievementsOf(gameId) ?: return false
        val (g, l) = change(game, list) ?: return false
        writableDatabase.update("ra_sets", ContentValues().apply { put("earned", g.optInt("unlocked")); put("game_json", g.toString()); put("list_json", l) },
            "game_id = ?", arrayOf("$gameId"))
        return true
    }

    /** A game whose badges can be kept: [stamp] changes when its kept set does. */
    data class BadgeGame(val gameId: Long, val stamp: Long)

    /** The games with a kept set, for the badge download: recently played and favourites first, then by name. */
    fun badgeGames(): List<BadgeGame> =
        readableDatabase.rawQuery(
            "SELECT s.game_id, s.fetched_at FROM ra_sets s JOIN games g ON g.id = s.game_id WHERE s.game_json IS NOT NULL AND s.achievements > 0" +
                " AND EXISTS (SELECT 1 FROM files f WHERE f.game_id = g.id)" +
                " ORDER BY (g.last_played_at IS NOT NULL OR g.favorite != 0) DESC, COALESCE(g.last_played_at, 0) DESC, g.title COLLATE NOCASE", null,
        ).use { c -> buildList { while (c.moveToNext()) add(BadgeGame(c.getLong(0), c.getLong(1))) } }

    /** Sign-out: the cached progress belonged to that account. */
    fun clearAchievementCache() {
        writableDatabase.transaction {
            for (t in LibrarySchema.RA_CACHE) delete(t, null, null)
        }
    }

    companion object {
        const val NAME = "library.db"
        /** The built-in collection's name, which no other can take. */
        const val FAVOURITES = "Favourites"

        @Volatile private var instance: LibraryDb? = null

        fun get(context: Context): LibraryDb =
            instance ?: synchronized(this) { instance ?: LibraryDb(context.applicationContext).also { instance = it } }
    }
}
