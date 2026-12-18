package com.joeysretro.joey64.launcher.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.launcher.LibraryModel
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.library.GameLauncher
import com.joeysretro.joey64.launcher.storage.BiosImport

/** The 64DD BIOS picker (and the missing cartridge's): Android's folder picker (2026-11-07: pick a folder, Joey64 searches it, BiosImport.importFolder). */
@Composable
internal fun rememberBiosPicker(initialTree: String? = null, onPicked: (Uri?) -> Unit): () -> Unit {
    // A BIOS import copies files. Keep the retry hint in this screen only, without retaining a grant.
    val last = androidx.compose.runtime.remember(initialTree) { androidx.compose.runtime.mutableStateOf(initialTree) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) last.value = uri.toString()
        onPicked(uri)
    }
    return { launcher.launch(pickerStart(last.value)) }
}

/**
 * Lands focus again each time the popup's contents are built, so the rebuilt "No ... in that folder" text has Choose
 * again focused (2026-11-07 on the Thor: nothing focused until a D-pad press). The popup's landing had already landed
 * on Choose folder, which the rebuild removes; and the picker leaves the window in touch mode (a tap on the system's
 * Allow), where Compose refuses to focus an option, so it goes back to key mode first, as [JoeyDialog] does on open.
 * The picker's result no longer arms the screen's landing either: that moved focus to the game behind the popup.
 */
@Composable
internal fun LandAgain() {
    val landing = LocalFocusLanding.current
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(Unit) {
        inputMode.requestInputMode(InputMode.Keyboard)
        landing?.arm()
    }
}

/** "Found 64DD BIOS: Japan v1.2, USA (prototype)". */
internal fun foundBiosTitle(words: Words, found: List<BiosImport.Ipl>) = words.get(R.string.bios_found, found.joinToString(words.get(R.string.bios_list_separator)) { it.label })

/**
 * Play on a 64DD disk with no 64DD BIOS (2026-11-07; the player picks a folder and
 * the app searches it): "This game needs the 64DD BIOS" with Choose folder and Cancel; after a good pick the game
 * starts ([LibraryModel.biosPicked]), after a pick without one "No 64DD BIOS in that folder" with Choose again and
 * Cancel. Shown by the library and Search, where Play is.
 */
@Composable
internal fun NeedsBiosPopup(model: LibraryModel, start: (Intent) -> Unit) {
    val ask = model.needsBios.collectAsStateWithLifecycle().value ?: return
    val picker = rememberBiosPicker { uri ->
        uri?.let { model.biosPicked(it, start) }
    }
    JoeyDialog(onDismiss = { model.biosCancelled() }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 460.dp) {
        // Built again when the text changes, so focus starts on its first option.
        key(ask.missed) { Column {
            LandAgain()
            if (ask.missed) {
                PopupTitle(stringResource(R.string.bios_none_in_folder))
                JoeyOption(stringResource(R.string.bios_choose_again), modifier = Modifier.initialFocus()) { picker() }
            } else {
                PopupTitle(stringResource(R.string.bios_needed_title), stringResource(if (ask.development) R.string.bios_needed_note_dev else R.string.bios_needed_note))
                JoeyOption(stringResource(R.string.bios_choose_folder), modifier = Modifier.initialFocus()) { picker() }
            }
            JoeyOption(stringResource(R.string.bios_cancel)) { model.biosCancelled() }
        } }
    }
}

/**
 * Play on F-Zero X Expansion Kit or Dezaemon DD with no F-Zero X (Japan) / Dezaemon 3D (Japan) in the library
 * (2026-11-07, popup A, the BIOS popup's flow): "This disk needs F-Zero X (Japan)" with Choose folder and Cancel; the
 * picked folder is read into the library ([LibraryModel.cartPicked]) and the disk starts with the cartridge, or "No
 * F-Zero X (Japan) in that folder" with Choose again and Cancel. Shown by the library and Search, where Play is.
 */
@Composable
internal fun NeedsCartPopup(model: LibraryModel, start: (Intent) -> Unit) {
    val ask = model.needsCart.collectAsStateWithLifecycle().value ?: return
    val picker = rememberBiosPicker { uri ->
        uri?.let { model.cartPicked(it, start) }
    }
    val cart = GameLauncher.CART_NAMES[ask.code] ?: ask.code
    val disk = GameLauncher.DISK_NAMES[ask.code] ?: com.joeysretro.joey64.launcher.components.gameName(ask.game.title)
    JoeyDialog(onDismiss = { model.cartCancelled() }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 460.dp) {
        // Built again when the text changes, so focus starts on its first option.
        key(ask.missed) { Column {
            LandAgain()
            if (ask.missed) {
                PopupTitle(stringResource(R.string.bios_cart_none_in_folder, cart))
                JoeyOption(stringResource(R.string.bios_choose_again), modifier = Modifier.initialFocus()) { picker() }
            } else {
                PopupTitle(stringResource(R.string.bios_cart_needed_title, cart), stringResource(R.string.bios_cart_needed_note, disk, cart))
                JoeyOption(stringResource(R.string.bios_choose_folder), modifier = Modifier.initialFocus()) { picker() }
            }
            JoeyOption(stringResource(R.string.bios_cancel)) { model.cartCancelled() }
        } }
    }
}
