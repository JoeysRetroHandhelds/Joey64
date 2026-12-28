package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.R
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.launcher.LibraryModel
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.InfoRow
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.PromptText
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.library.DetailsText
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * Screens 1-2 of the problem screens (scratchpad build_problems2.py / problems2_mock.png,
 * 2026-11-08): a game the library started that didn't start. "<game> won't start" with OK and Details; the text says
 * the file looks damaged only when it has a No-Intro name but not that copy's MD5 ([LibraryModel.StartFailed.damaged]),
 * else "Joey64 couldn't start it". Details: File, Folder, Size, MD5, What happened, then OK; B goes back.
 */
@Composable
internal fun StartFailedPopup(model: LibraryModel) {
    val f = model.startFailed.collectAsStateWithLifecycle().value ?: return
    var details by remember(f) { mutableStateOf(false) }
    val c = JoeyTheme.colors
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    fun w(id: Int, vararg args: Any) = words.get(id, *args)
    JoeyDialog(
        onDismiss = { model.startFailedSeen() },
        hints = if (details) listOf(Hint("A", w(R.string.hint_ok)), Hint("B", w(R.string.hint_back)))
            else listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(R.string.hint_close))),
        interceptBack = { if (details) { details = false; true } else false },
        width = 470.dp,
    ) {
        // Built again on each step, so focus starts on its first option.
        key(details) { Column {
            LandAgain()
            val playing = f.why == com.joeysretro.joey64.launcher.GameStartFailed.Why.Playing
            if (!details) {
                val folders = f.folders.joinToString(" › ")
                val where = if (folders.isEmpty()) f.file else w(R.string.problem_start_where, f.file, folders)
                val title = com.joeysretro.joey64.launcher.components.gameName(f.game.shown)
                if (playing) PopupTitle(w(R.string.problem_playing_title, title), where)
                else PopupTitle(w(R.string.problem_start_title, title),
                    w(if (f.damaged) R.string.problem_start_damaged else R.string.problem_start_couldnt) + "\n" + where)
                JoeyOption(w(R.string.common_ok), Modifier.initialFocus()) { model.startFailedSeen() }
                JoeyOption(w(R.string.problem_start_details)) { details = true }
            } else {
                PopupTitle(com.joeysretro.joey64.launcher.components.gameName(f.game.shown), w(if (playing) R.string.problem_why_what_happened else R.string.problem_why_title))
                @Composable
                fun Row(label: String, value: String, code: Boolean = false) =
                    InfoRow(label, value, labelColor = c.textDim, valueColor = c.text,
                        valueStyle = if (code) JoeyTheme.type.code else JoeyTheme.type.row,
                        // The reason and a long file name wrap rather than cut (code audit 4, E1-M4).
                        valueLines = if (code) 1 else 3)
                Row(w(R.string.problem_why_file), f.file)
                val folder = (listOfNotNull(f.place) + f.folders).joinToString(" › ")
                if (folder.isNotEmpty()) Row(w(R.string.problem_why_folder), folder)
                DetailsText.size(f.size, words).takeIf { it.isNotEmpty() }?.let { Row(w(R.string.problem_why_size), it) }
                Row(w(R.string.problem_why_md5), f.game.md5, code = true)
                Row(w(R.string.problem_why_what_happened), w(f.why.text))
                JoeyOption(w(R.string.common_ok), Modifier.initialFocus()) { model.startFailedSeen() }
            }
        } }
    }
}

/**
 * Netplay's library popups. The room is lost (netplay mockup 2026-11-10, screen 4, OK only: "The netplay game
 * ended"); Couldn't reach the room and Your copy doesn't match the host's (Play together v2, 2026-11-06), the
 * joiner's side of a join that failed; Couldn't join the room (the room is full or the place is taken: mockup B
 * 2026-11-10, scratchpad build_netplay4.py, Try again starts the same join again). The host's name and copy aren't sent by
 * the room yet, so they read "the host".
 * Details (mismatch): this player's file and MD5.
 */
@Composable
internal fun NetEndedPopup(model: LibraryModel) {
    val n = model.netEnded.collectAsStateWithLifecycle().value ?: return
    if (n.need == com.joeysretro.joey64.launcher.GameStartFailed.Need.NetVersion) { OtherVersionPopup(n.hostName, n.version) { model.netEndedSeen() }; return }
    var details by remember(n) { mutableStateOf(false) }
    val c = JoeyTheme.colors
    val context = LocalContext.current
    val turned = n.need == com.joeysretro.joey64.launcher.GameStartFailed.Need.NetTurnedDown
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    fun w(id: Int, vararg args: Any) = words.get(id, *args)
    JoeyDialog(
        onDismiss = { model.netEndedSeen() },
        hints = when {
            details -> listOf(Hint("A", w(R.string.hint_ok)), Hint("B", w(R.string.hint_back)))
            turned -> listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(R.string.hint_close)))
            else -> listOf(Hint("A", w(if (n.need == com.joeysretro.joey64.launcher.GameStartFailed.Need.NetMismatch) R.string.hint_select else R.string.hint_ok)), Hint("B", w(R.string.hint_close)))
        },
        interceptBack = { if (details) { details = false; true } else false },
        width = 470.dp,
    ) {
        key(details) { Column {
            LandAgain()
            fun bold(s: String) = SpanStyle(fontWeight = FontWeight.Bold, color = c.text)
            when {
                details && n.game != null -> {
                    PopupTitle(com.joeysretro.joey64.launcher.components.gameName(n.game.shown), w(R.string.netplay_ended_your_copy))
                    InfoRow(w(R.string.netplay_ended_file), n.file, labelColor = c.textDim, valueColor = c.text)
                    InfoRow(w(R.string.netplay_ended_md5), n.game.md5, labelColor = c.textDim, valueColor = c.text, valueStyle = JoeyTheme.type.code)
                    JoeyOption(w(R.string.common_ok), Modifier.initialFocus()) { model.netEndedSeen() }
                }
                n.need == com.joeysretro.joey64.launcher.GameStartFailed.Need.NetLost -> {
                    PopupTitle(w(R.string.netplay_ended_title))
                    PromptText(AnnotatedStringOf(w(R.string.netplay_ended_lost)))
                    JoeyOption(w(R.string.common_ok), Modifier.initialFocus()) { model.netEndedSeen() }
                }
                // 2026-11-12: when the host leaves on purpose, say so.
                n.need == com.joeysretro.joey64.launcher.GameStartFailed.Need.NetHostClosed -> {
                    PopupTitle(w(R.string.netplay_ended_title))
                    PromptText(AnnotatedStringOf(w(R.string.netplay_ended_host_closed)))
                    JoeyOption(w(R.string.common_ok), Modifier.initialFocus()) { model.netEndedSeen() }
                }
                turned -> {
                    val host = n.hostName ?: w(R.string.netplay_the_host)
                    PopupTitle(if (n.hostName != null) w(R.string.netplay_ended_cant_join_named, n.hostName) else w(R.string.netplay_ended_cant_join))
                    PromptText(AnnotatedStringOf(w(R.string.netplay_ended_full, host)))
                    JoeyOption(w(R.string.netplay_ended_try_again), Modifier.initialFocus()) { model.netTryAgain { context.startActivity(it) } }
                    JoeyOption(w(R.string.common_ok)) { model.netEndedSeen() }
                }
                n.need == com.joeysretro.joey64.launcher.GameStartFailed.Need.NetUnreachable -> {
                    PopupTitle(if (n.hostName != null) w(R.string.netplay_ended_cant_reach_named, n.hostName) else w(R.string.netplay_ended_cant_reach))
                    val h = n.hostName
                    // A room picked from a list had no code typed (2026-11-10).
                    PromptText(AnnotatedStringOf(when {
                        !n.fromCode -> w(R.string.netplay_ended_no_answer)
                        h != null -> w(R.string.netplay_ended_router_named, h)
                        else -> w(R.string.netplay_ended_router)
                    }))
                    JoeyOption(w(R.string.common_ok), Modifier.initialFocus()) { model.netEndedSeen() }
                }
                else -> {
                    PopupTitle(w(R.string.netplay_ended_mismatch_title))
                    // As drawn (v2 screen f): "The host has <theirs>; yours is <mine>." once the room says its copy.
                    val named = com.joeysretro.joey64.launcher.components.gameName(n.hostGame ?: n.game?.shown ?: "")
                    val short = com.joeysretro.joey64.launcher.library.LibraryArrange.shortTitle(named)
                    PromptText(com.joeysretro.joey64.launcher.ingame.boldParts(when {
                        n.hostGame != null && n.game != null -> w(R.string.netplay_ended_mismatch_both, short, n.hostGame, n.file)
                        n.hostGame != null -> w(R.string.netplay_ended_mismatch_not_in_library, short, n.hostGame)
                        else -> w(R.string.netplay_ended_mismatch_yours, short, n.file)
                    }, bold("")))
                    JoeyOption(w(R.string.common_ok), Modifier.initialFocus()) { model.netEndedSeen() }
                    if (n.game != null) JoeyOption(w(R.string.netplay_ended_details)) { details = true }
                }
            }
        } }
    }
}

/** A room of another version of Joey64: who has to update. Without the host's name it says the host. */
@Composable
private fun OtherVersionPopup(hostName: String?, version: String, close: () -> Unit) {
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val context = LocalContext.current
    val c = JoeyTheme.colors
    val own = com.joeysretro.joey64.netplay.PlayTogether.VERSION
    val weUpdate = com.joeysretro.joey64.netplay.LobbyLines.compareVersions(own, version) < 0
    val host = hostName?.let { boldName(it) } ?: words.get(R.string.netplay_the_host_start)
    // The update card takes this one's place; "Up to date" and "Couldn't check" stand on the row that asked.
    val updates = com.joeysretro.joey64.launcher.update.LocalUpdates.current
    var asked by remember { mutableStateOf(false) }
    if (asked && updates?.prompt?.collectAsStateWithLifecycle()?.value != null) androidx.compose.runtime.LaunchedEffect(Unit) { close() }
    JoeyDialog(
        onDismiss = close,
        hints = if (weUpdate) listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_close))) else listOf(Hint("A", words.get(R.string.hint_ok)), Hint("B", words.get(R.string.hint_close))),
        width = 470.dp,
    ) {
        Column {
            LandAgain()
            PopupTitle(if (weUpdate) words.get(R.string.netplay_version_update) else words.get(R.string.netplay_version_host_updates, host))
            PromptText(com.joeysretro.joey64.launcher.ingame.boldParts(
                if (version.isEmpty()) words.get(R.string.netplay_version_text_older, host, own) else words.get(R.string.netplay_version_text, host, boldName(version), own),
                SpanStyle(fontWeight = FontWeight.Bold, color = c.text)))
            if (weUpdate && com.joeysretro.joey64.BuildConfig.PLAY) JoeyOption(words.get(R.string.netplay_version_play), Modifier.initialFocus()) { close(); openPlay(context) }
            else if (weUpdate && updates != null) {
                val row = updates.row.collectAsStateWithLifecycle().value
                com.joeysretro.joey64.launcher.components.JoeyRow(words.get(R.string.about_row_check), Modifier.initialFocus(),
                    trailing = { f -> if (asked) CheckValue(row, updates.lastCheck, System.currentTimeMillis(), f) }) { asked = true; updates.checkNow() }
            }
            JoeyOption(words.get(R.string.common_ok), if (weUpdate) Modifier else Modifier.initialFocus()) { close() }
        }
    }
}

/** A name or version from another device in a text with bold parts: it can't start one. */
internal fun boldName(s: String) = s.replace('<', '\u2039')

/** Joey64 in Google Play, or its page in the browser without the Play app. */
private fun openPlay(context: android.content.Context) {
    fun open(url: String) = try { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))); true } catch (e: android.content.ActivityNotFoundException) { false }
    open("market://details?id=" + context.packageName) || open("https://play.google.com/store/apps/details?id=" + context.packageName)
}

private fun AnnotatedStringOf(s: String) = androidx.compose.ui.text.AnnotatedString(s)

/**
 * The data folder can't be reached (its card is out, Android took the permission away, or it was renamed or deleted): why,
 * that the saves are safe, and what to do. Before a game with no save in Joey64 it says that instead, Play anyway starts it
 * and B doesn't. [onlyGame]: on pages other than the library, which says the rest.
 */
@Composable
internal fun DataLostPopup(model: LibraryModel, onlyGame: Boolean = false) {
    val ask = model.dataLost.collectAsStateWithLifecycle().value ?: return
    if (onlyGame && ask.game == null) return
    val context = LocalContext.current
    fun start(i: android.content.Intent) = context.startActivity(i)
    val picker = rememberBiosPicker(ask.tree) { uri -> uri?.let { model.dataLostChosen(it, ::start) } }
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    fun w(id: Int, vararg args: Any) = words.get(id, *args)
    val game = ask.game
    JoeyDialog(onDismiss = { model.dataLostClosed() },
        hints = listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(if (game != null) R.string.hint_back else R.string.hint_not_now))), width = 470.dp) {
        // Built again only for another question: a new reason after Try again keeps the focus where it is.
        key(game?.id) { Column {
            LandAgain()
            val bold = SpanStyle(fontWeight = FontWeight.Bold, color = JoeyTheme.colors.text)
            PopupTitle(w(R.string.data_lost_title))
            PromptText(com.joeysretro.joey64.launcher.ingame.boldParts(
                com.joeysretro.joey64.launcher.storage.DataFolderLost.text(words, ask.why, boldName(ask.path), game != null), bold))
            PromptText(com.joeysretro.joey64.launcher.ingame.boldParts(
                if (game != null) w(R.string.data_lost_game_text, boldName(ask.name)) else w(R.string.data_lost_safe), bold))
            JoeyOption(w(R.string.problem_lost_try_again), Modifier.initialFocus()) { model.dataLostTryAgain(::start) }
            JoeyOption(w(R.string.problem_lost_choose_again)) { picker() }
            JoeyOption(w(if (game != null) R.string.data_lost_play_anyway else R.string.problem_lost_not_now)) { model.dataLostCarryOn(::start) }
        } }
    }
}

/** A picked ROM folder that Android gives no lasting access to: it wasn't added. OK only; also over first run. */
@Composable
internal fun FolderRefusedPopup(model: LibraryModel) {
    if (!model.folderRefused.collectAsStateWithLifecycle().value) return
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    fun w(id: Int) = words.get(id)
    JoeyDialog(onDismiss = { model.folderRefusedSeen() }, hints = listOf(Hint("A", w(R.string.hint_ok)), Hint("B", w(R.string.hint_close))), width = 470.dp) {
        Column {
            LandAgain()
            PopupTitle(w(R.string.problem_refused_title), w(R.string.problem_refused_text))
            JoeyOption(w(R.string.common_ok), Modifier.initialFocus()) { model.folderRefusedSeen() }
        }
    }
}

/**
 * Screen 3: a ROM folder that can't be reached (the SD card is out, or Android took the permission away). Its games are
 * greyed; this asks once when the library opens, and again on A on a greyed game. Try again reads the folder; Choose the
 * folder again opens Android's folder picker; Not now (and B) closes it.
 */
@Composable
internal fun LostFolderPopup(model: LibraryModel) {
    val ask = model.lostFolder.collectAsStateWithLifecycle().value ?: return
    val context = LocalContext.current
    val store = remember { com.joeysretro.joey64.launcher.settings.SettingsStore(context) }
    val folders = store.settings.collectAsStateWithLifecycle(initialValue = null).value?.romFolders.orEmpty().map { it.toUri() }
    val picker = rememberBiosPicker(ask.tree) { uri -> uri?.let { model.lostChosen(it, folders) } }
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    fun w(id: Int, vararg args: Any) = words.get(id, *args)
    JoeyDialog(onDismiss = { model.lostNotNow() }, hints = listOf(Hint("A", w(R.string.hint_select)), Hint("B", w(R.string.hint_not_now))), width = 470.dp) {
        key(ask) { Column {
            LandAgain()
            PopupTitle(w(R.string.problem_lost_title))
            PromptText(com.joeysretro.joey64.launcher.ingame.boldParts(w(R.string.problem_lost_text, ask.path),
                SpanStyle(fontWeight = FontWeight.Bold, color = JoeyTheme.colors.text)))
            JoeyOption(w(R.string.problem_lost_try_again), Modifier.initialFocus()) { model.lostTryAgain(folders) }
            JoeyOption(w(R.string.problem_lost_choose_again)) { picker() }
            JoeyOption(w(R.string.problem_lost_not_now)) { model.lostNotNow() }
        } }
    }
}
