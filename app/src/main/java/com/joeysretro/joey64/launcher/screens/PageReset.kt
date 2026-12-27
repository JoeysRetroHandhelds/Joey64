package com.joeysretro.joey64.launcher.screens

import android.content.Context
import com.joeysretro.joey64.achievements.RaOptions
import com.joeysretro.joey64.achievements.RaSettings
import com.joeysretro.joey64.audio.AudioStore
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.emulation.EmuKey
import com.joeysretro.joey64.emulation.EmuStore
import com.joeysretro.joey64.onscreen.OnScreen
import com.joeysretro.joey64.onscreen.OnScreenStore
import com.joeysretro.joey64.saves.SavesOptions
import com.joeysretro.joey64.saves.SavesStore
import com.joeysretro.joey64.video.Hdr
import com.joeysretro.joey64.video.HdrGame
import com.joeysretro.joey64.video.HdrStore
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoStore

/*
 * Start on a page inside a settings tab: only that page's rows go back, not the whole tab's.
 */

/** A page with rows Start can put back. A game has none of its own on Fast-forward and rewind. */
internal fun pageResets(page: SettingsPage, game: Boolean): Boolean = when (page) {
    SettingsPage.About, SettingsPage.ImportExport, SettingsPage.Covers, SettingsPage.RaNotifications, SettingsPage.RaAccount -> false
    SettingsPage.FastForward -> !game
    else -> true
}

/** What a Video page's rows set. */
internal fun pageVideoKeys(page: SettingsPage): Set<VideoKey> = videoRowIds(page).flatMap { VIDEO_ROW_KEYS[it].orEmpty() }.toSet()

/** What an Emulation page's rows set, but fast-forward's, rewind's and slow motion's own (Hotkeys) and the two sounds (Audio). */
internal fun pageEmuKeys(page: SettingsPage): Set<EmuKey> = EmuKey.entries.filter { emuPage(it) == page }.toSet()

/** Performance overlay's rows as they come, the notifications' as they are; or the other way round. */
internal fun OnScreen.pageDefaults(page: SettingsPage): OnScreen {
    val d = OnScreen()
    val overlay = if (page == SettingsPage.Overlay) d else this
    return (if (page == SettingsPage.Overlay) this else d).copy(stats = overlay.stats, corner = overlay.corner, size = overlay.size,
        background = overlay.background, graph = overlay.graph, custom = overlay.custom)
}

/** Save states' rows, or Backup and restore's, as they come; the rest as it is. */
internal fun SavesOptions.pageDefaults(page: SettingsPage): SavesOptions {
    val d = SavesOptions()
    return if (page == SettingsPage.SaveStates) copy(increment = d.increment, incrementKeep = d.incrementKeep, quitSaves = d.quitSaves,
        timedMinutes = d.timedMinutes, recoveryMinutes = d.recoveryMinutes)
    else copy(backups = d.backups, backupsKeep = d.backupsKeep)
}

/** The achievement pop-ups' switches and place, which Notifications shows too. */
internal fun resetPopups(context: Context) {
    val d = RaOptions()
    RaSettings.update(context) {
        it.copy(popUnlocks = d.popUnlocks, popProgress = d.popProgress, popSummary = d.popSummary, popPlace = if (it.badgePlace == d.popPlace) it.popPlace else d.popPlace)
    }
}

/** HDR's Peak and Normal white, which are kept with the screen in use and are the same for every game. */
internal fun resetHdrNumbers(context: Context) {
    Hdr.screen?.let { HdrStore(context).resetNumbers(it) }
    HdrGame.now?.saved()
}

/** How many of [game]'s own settings are on [page]. */
internal fun pageChanges(context: Context, page: SettingsPage, game: String): Int = when (page.tab) {
    SettingsTab.Video -> VideoStore(context).game(game).orEmpty().keys.count { it in pageVideoKeys(page) }
    SettingsTab.Emulation -> EmuStore(context).game(game).orEmpty().keys.count { it in pageEmuKeys(page) }
    else -> 0
}

/** [page]'s rows back to their defaults, or with a [game] back to Global. */
internal fun resetPage(context: Context, page: SettingsPage, game: String?) {
    when (page.tab) {
        SettingsTab.General -> {
            OnScreenStore(context).let { it.save(it.read().pageDefaults(page)) }
            if (page == SettingsPage.Notifications) resetPopups(context)
        }
        SettingsTab.Video -> VideoStore(context).let { s ->
            val keys = pageVideoKeys(page)
            if (game == null) s.saveAll(s.all() - keys) else s.game(game)?.let { s.saveGame(game, it - keys) }
            if (game == null && page == SettingsPage.Colour) resetHdrNumbers(context)
        }
        SettingsTab.Emulation -> EmuStore(context).let { s ->
            val keys = pageEmuKeys(page)
            if (game == null) s.saveAll(s.all() - keys) else s.game(game)?.let { s.saveGame(game, it - keys) }
            if (page == SettingsPage.FastForward && game == null) {
                ControlsStore(context).let { it.saveHotkeys(it.hotkeys().withSpeedDefaults()) }
                AudioStore(context).let { it.saveAll(it.all() - FAST_FORWARD_SOUNDS) }
            }
        }
        SettingsTab.Saves -> SavesStore(context).let { it.save(it.read().pageDefaults(page)) }
        else -> {}
    }
}
