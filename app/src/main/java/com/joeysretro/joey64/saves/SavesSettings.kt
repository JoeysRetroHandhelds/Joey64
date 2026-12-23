package com.joeysretro.joey64.saves

import com.joeysretro.joey64.R
import androidx.annotation.StringRes
import android.content.Context
import com.joeysretro.joey64.JLog
import org.json.JSONObject
import java.io.File

/** Settings › Saves › Continue on Play (approved Saves mockup, 2026-11-07: scratchpad build_saves.py). */
enum class ContinueOnPlay(@StringRes val label: Int, @StringRes val detail: Int) {
    Never(R.string.saves_choice_continue_never, R.string.saves_choice_continue_never_detail),
    Ask(R.string.saves_choice_continue_ask, R.string.saves_choice_continue_ask_detail),
    Always(R.string.saves_choice_continue_always, R.string.saves_choice_continue_always_detail),
}

/**
 * Settings › Saves › Continue from (2026-12-08, approved mockup mock_continuefrom_b.png): which state
 * Continue on Play = Always goes on from. Manual skips the auto save state (written on every exit) and goes on from the
 * newest state the player saved; with none, the game starts fresh.
 */
enum class ContinueFrom(@StringRes val label: Int, @StringRes val detail: Int) {
    Auto(R.string.saves_choice_from_auto, R.string.saves_choice_from_auto_detail),
    Manual(R.string.saves_choice_from_manual, R.string.saves_choice_from_manual_detail),
}

/** Settings › Saves › Back up saves: when a game's save RAM is copied into `backups/`. */
enum class BackupWhen(@StringRes val label: Int, @StringRes val detail: Int) {
    OnStart(R.string.saves_choice_backups_on_start, R.string.saves_choice_backups_on_start_detail),
    Daily(R.string.saves_choice_backups_daily, R.string.saves_choice_backups_daily_detail),
    Off(R.string.common_off, R.string.saves_choice_backups_off_detail),
}

/**
 * Settings › Saves, the same for every game. The defaults are how Joey64 worked before the tab,
 * except [backups] (new, On start).
 */
data class SavesOptions(
    /** Quit to library writes the auto slot (Continue's). Off: quitting writes no state. */
    val saveOnQuit: Boolean = true,
    /** Ask by default (approved E4 2026-11-11, contplay_mock.png; it was Never). */
    val continueOnPlay: ContinueOnPlay = ContinueOnPlay.Ask,
    /** How many quit saves each game keeps: Auto, Auto 2, ... ([QUIT_SAVES]). */
    val quitSaves: Int = 1,
    val backups: BackupWhen = BackupWhen.OnStart,
    /** Save RAM copies kept per game ([BACKUPS_KEEP]), oldest removed first. */
    val backupsKeep: Int = 5,
    /** Minutes between recovery states; 0 = Off ([RECOVERY_MINUTES]). */
    val recoveryMinutes: Int = 2,
    /** Which state Always goes on from ([ContinueFrom]); Auto by default (2026-12-08; last, so positional calls keep their meaning). */
    val continueFrom: ContinueFrom = ContinueFrom.Auto,
    /**
     * Increment save state automatically (approved slotinc mockup 2026-12-14): each save state goes to a new slot after the
     * newest, counting up past 10 as RetroArch's do. Off by default.
     */
    val increment: Boolean = false,
    /** Save states to keep with [increment]: 0-999, 0 keeps every one; past it the oldest slot is deleted. */
    val incrementKeep: Int = 0,
    /** Visible periodic Auto saves. Independent of hidden recovery and save on quit. */
    val timedMinutes: Int = 0,
) {
    /**
     * Play's "Always do this" (Pick where to start's Y): Start fresh sets Never, Auto save state sets Always from the auto save
     * state (settings audit 2026-12-10: Continue from was left as it was, so a kept Manual state went on from a slot while the
     * pop-up said the auto save state).
     */
    fun alwaysFromPlay(fresh: Boolean): SavesOptions =
        if (fresh) copy(continueOnPlay = ContinueOnPlay.Never) else copy(continueOnPlay = ContinueOnPlay.Always, continueFrom = ContinueFrom.Auto)

    fun toJson(): JSONObject = JSONObject().apply {
        put("version", 1)
        put("saveOnQuit", saveOnQuit); put("continueOnPlay", continueOnPlay.name); put("continueFrom", continueFrom.name); put("quitSaves", quitSaves)
        put("backups", backups.name); put("backupsKeep", backupsKeep); put("recoveryMinutes", recoveryMinutes)
        put("increment", increment); put("incrementKeep", incrementKeep)
        put("timedMinutes", timedMinutes)
    }

    companion object {
        val QUIT_SAVES = listOf(1, 3, 5, 10)
        val BACKUPS_KEEP = listOf(3, 5, 10, 20)
        val RECOVERY_MINUTES = listOf(0, 1, 2, 5)
        val TIMED_MINUTES = listOf(0, 1, 2, 5, 10)
        const val INCREMENT_KEEP_MAX = 999

        fun fromJson(o: JSONObject): SavesOptions {
            val d = SavesOptions()
            fun <E : Enum<E>> pick(entries: List<E>, key: String, def: E) = entries.firstOrNull { it.name == o.optString(key) } ?: def
            fun num(key: String, allowed: List<Int>, def: Int) = o.optInt(key, def).takeIf { it in allowed } ?: def
            return SavesOptions(
                saveOnQuit = o.optBoolean("saveOnQuit", d.saveOnQuit),
                continueOnPlay = pick(ContinueOnPlay.entries, "continueOnPlay", d.continueOnPlay),
                continueFrom = pick(ContinueFrom.entries, "continueFrom", d.continueFrom),
                quitSaves = num("quitSaves", QUIT_SAVES, d.quitSaves),
                backups = pick(BackupWhen.entries, "backups", d.backups),
                backupsKeep = num("backupsKeep", BACKUPS_KEEP, d.backupsKeep),
                recoveryMinutes = num("recoveryMinutes", RECOVERY_MINUTES, d.recoveryMinutes),
                timedMinutes = (o.opt("timedMinutes") as? Int)?.takeIf { it in TIMED_MINUTES } ?: d.timedMinutes,
                increment = o.optBoolean("increment", d.increment),
                incrementKeep = o.optInt("incrementKeep", d.incrementKeep).coerceIn(0, INCREMENT_KEEP_MAX),
            )
        }
    }
}

/** `files/savesettings/saves.json`, written whole (`.part`, then renamed). Not in `saves/`, which is the games' save RAM. */
class SavesStore(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, DIR))

    private val file = File(dir, "saves.json")

    fun read(): SavesOptions {
        if (!file.isFile) return SavesOptions()
        return try { SavesOptions.fromJson(JSONObject(file.readText())) } catch (e: Exception) { JLog.e(TAG, "can't read ${file.name}: $e"); SavesOptions() }
    }

    fun save(o: SavesOptions) {
        try {
            dir.mkdirs()
            val part = File(dir, file.name + ".part")
            part.writeText(o.toJson().toString(1))
            if (!part.renameTo(file)) { file.delete(); if (!part.renameTo(file)) throw java.io.IOException("can't rename ${part.name}") }
        } catch (e: Exception) {
            JLog.e(TAG, "can't write ${file.name}: $e")
        }
    }

    companion object {
        const val DIR = "savesettings"
        private const val TAG = "Joey64Saves"
    }
}
