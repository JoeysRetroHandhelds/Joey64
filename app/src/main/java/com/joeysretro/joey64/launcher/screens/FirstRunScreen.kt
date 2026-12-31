package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.joeysretro.joey64.R
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import com.joeysretro.joey64.launcher.components.rememberFilePicker
import com.joeysretro.joey64.launcher.layout.LocalScreenLayout
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.FolderLook
import com.joeysretro.joey64.launcher.LibraryModel
import com.joeysretro.joey64.launcher.components.AddLine
import com.joeysretro.joey64.launcher.components.ButtonRow
import com.joeysretro.joey64.launcher.components.FolderBox
import com.joeysretro.joey64.launcher.components.JoeyButton
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.SetupBody
import com.joeysretro.joey64.launcher.components.SetupButtonsTop
import com.joeysretro.joey64.launcher.components.SetupHeading
import com.joeysretro.joey64.launcher.components.SetupPage
import com.joeysretro.joey64.launcher.components.SetupSmall
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.storage.RomFolders
import kotlinx.coroutines.launch

/**
 * First run (Play-safe first run, 2026-11-05, screens 1 and 2):
 *  1. "Choose your ROMs folder": Android's folder picker, opened at the N64 folder in ROMs when
 *     there is one, else at ROMs.
 * 2. "Found N N64 games" in that folder. The folders are a list (2026-11-06): each with its
 *     games and a Remove button, then "Add another folder", which picks one more. Use this folder
 *     (Use these folders) saves them all.
 * A folder with no games isn't added; the screen says so ("No N64 games found" with Choose
 * another folder when it was the first, a line under the list otherwise). Back takes the last
 * folder off the list. [onUse] saves the folders; Import from RetroArch follows ([ImportScreen]).
 *
 * Screens 3-4 (where saves go) follow: [DataFolderStep].
 */
@Composable
fun FirstRunScreen(model: LibraryModel, initial: List<Uri> = emptyList(), initialArt: Uri? = null, onUse: (List<Uri>, /** The player's own box art folder. */ Uri?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val landing = LocalFocusLanding.current
    val picked = remember { mutableStateListOf<FolderLook>() }
    // The last folder picked, when it had no N64 games (it isn't added).
    var empty by remember { mutableStateOf<FolderLook?>(null) }
    var looking by remember { mutableStateOf(false) }
    // The player's own box art folder, and one that had no picture for any of the games (it isn't used).
    var art by remember { mutableStateOf<com.joeysretro.joey64.launcher.boxart.OwnArt.Look?>(null) }
    var noArt by remember { mutableStateOf<String?>(null) }
    var lookingArt by remember { mutableStateOf(false) }
    suspend fun lookArt(uri: Uri) {
        lookingArt = true
        val look = model.previewArt(uri, picked)
        if (look != null && look.games > 0) { art = look; noArt = null }
        else noArt = look?.folders?.lastOrNull() ?: com.joeysretro.joey64.launcher.storage.FolderNames.of(context, uri).let { it.folders.lastOrNull() ?: it.place }
        lookingArt = false
    }
    val artPicker = rememberFilePicker(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) { landing?.arm(); return@rememberFilePicker }
        scope.launch { lookArt(uri); landing?.arm() }
    }
    val chooseArt = rememberOpenAtArt(artPicker) { art?.tree?.toString() }
    /** Another ROMs folder, or one less: the box art folder's count is for the games that are listed. */
    suspend fun countAgain() { val a = art ?: return; if (picked.isNotEmpty()) model.previewArt(a.tree, picked)?.let { art = it } }

    val picker = rememberFilePicker(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) { landing?.arm(); return@rememberFilePicker }
        looking = true
        scope.launch {
            val look = try { model.look(uri) } catch (e: Exception) { FolderLook(uri, 0, "", emptyList()) }
            when {
                look.roms == 0 -> empty = look
                picked.none { it.tree == uri } -> { picked += look; empty = null; countAgain() }
                else -> empty = null   // the same folder again: already on the list
            }
            looking = false
            landing?.arm()
        }
    }
    val choose = rememberOpenAtRoms(picker)
    // Back from the data folder step (2026-11-29): the folders already in use, as picked.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (initial.isEmpty()) return@LaunchedEffect
        looking = true
        initialArt?.let { lookingArt = true }
        for (u in initial) picked += try { model.look(u) } catch (e: Exception) { FolderLook(u, 0, "", emptyList()) }
        looking = false
        // One that can't be read now (its card is out) stays the player's choice.
        if (initialArt != null) {
            art = model.previewArt(initialArt, picked) ?: com.joeysretro.joey64.launcher.storage.FolderNames.of(context, initialArt)
                .let { com.joeysretro.joey64.launcher.boxart.OwnArt.Look(initialArt, it.place, it.folders, 0) }
            lookingArt = false
        }
        landing?.arm()
    }

    BackHandler(enabled = picked.isNotEmpty() || empty != null) {
        if (empty != null) empty = null else if (art != null) art = null else picked.removeAt(picked.lastIndex)
        noArt = null
        landing?.arm()
    }

    SetupPage {
        when {
            looking -> SetupHeading(stringResource(R.string.firstrun_looking))
            lookingArt -> SetupHeading(stringResource(R.string.firstrun_looking_art))
            picked.isEmpty() && empty == null -> {
                SetupHeading(stringResource(R.string.firstrun_title))
                SetupBody(stringResource(R.string.firstrun_body))
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.firstrun_choose), primary = true, modifier = Modifier.initialFocus(), onClick = choose)
                }
            }
            picked.isEmpty() -> {
                val e = empty!!
                SetupHeading(stringResource(R.string.firstrun_none))
                if (e.place.isNotEmpty()) FolderBox(e.place, e.folders, Modifier.padding(top = 16.dp))
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(R.string.firstrun_choose_another), primary = true, modifier = Modifier.initialFocus(), onClick = choose)
                }
            }
            else -> {
                SetupHeading(if (picked.size == 1) stringResource(R.string.firstrun_found, pluralStringResource(R.plurals.firstrun_n64_games, picked[0].roms, picked[0].roms))
                    else pluralStringResource(R.plurals.firstrun_found_folders, picked.size, picked.size))
                // One width for every line: the widest folder's.
                Column(
                    Modifier.padding(top = 16.dp).width(IntrinsicSize.Max),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // On a phone the count and Remove can leave only a few letters for the path.
                    val narrow = LocalScreenLayout.current.widthDp < 480f
                    val remove = stringResource(R.string.firstrun_remove)
                    @Composable
                    fun folder(place: String, folders: List<String>, count: String, onRemove: () -> Unit) {
                        if (narrow) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                FolderBox(place, folders, Modifier.fillMaxWidth())
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(count, style = JoeyTheme.type.small, color = JoeyTheme.colors.textDim,
                                        modifier = Modifier.weight(1f).padding(start = 14.dp))
                                    JoeyButton(remove, primary = false, onClick = onRemove)
                                }
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                FolderBox(place, folders, Modifier.weight(1f), subs = count)
                                JoeyButton(remove, primary = false, onClick = onRemove)
                            }
                        }
                    }
                    for (look in picked) folder(look.place, look.folders, pluralStringResource(R.plurals.firstrun_games, look.roms, look.roms)) {
                        picked.remove(look); landing?.arm(); scope.launch { countAgain() }
                    }
                    AddLine(stringResource(R.string.firstrun_add_another), Modifier.fillMaxWidth(), onClick = choose)
                    val a = art
                    if (a == null) AddLine(stringResource(R.string.firstrun_own_art), Modifier.fillMaxWidth(), note = stringResource(R.string.firstrun_own_art_otherwise), onClick = chooseArt)
                    else {
                        Text(stringResource(R.string.game_box_art_title), style = JoeyTheme.type.small, color = JoeyTheme.colors.textDim, modifier = Modifier.padding(start = 14.dp))
                        folder(a.place, a.folders, pluralStringResource(R.plurals.firstrun_games, a.games, a.games)) { art = null; landing?.arm() }
                    }
                }
                noArt?.let { SetupSmall(stringResource(R.string.firstrun_no_art, it), bright = true) }
                empty?.let { SetupSmall(stringResource(R.string.firstrun_not_added, it.folders.lastOrNull() ?: it.place)) }
                ButtonRow(Modifier.padding(top = SetupButtonsTop)) {
                    JoeyButton(stringResource(if (picked.size > 1 || art != null) R.string.firstrun_continue else R.string.firstrun_use), primary = true, modifier = Modifier.initialFocus()) {
                        onUse(picked.map { it.tree }, art?.tree)
                    }
                }
            }
        }
    }
}
