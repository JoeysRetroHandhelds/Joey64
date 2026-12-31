package com.joeysretro.joey64.launcher.screens

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.joeysretro.joey64.launcher.components.FilePicker
import com.joeysretro.joey64.launcher.storage.RomFolders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** Opens [picker] at [now], the box art folder in use, else at ES-DE's covers where there are any, else as Android likes. Looked for off the main thread, at most a moment. */
@Composable
internal fun rememberOpenAtArt(picker: FilePicker<Uri?>?, now: () -> String?): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val to by rememberUpdatedState(picker)
    val at by rememberUpdatedState(now)
    return remember(scope) {
        var opening: Job? = null
        {
            val known = pickerStart(at())
            if (known != null) to?.launch(known)
            else if (opening?.isActive != true) opening = scope.launch {
                val found = scope.async(Dispatchers.IO) { com.joeysretro.joey64.launcher.boxart.OwnArt.pickerStart(context) }
                to?.launch(kotlinx.coroutines.withTimeoutOrNull(500) { found.await() })
            }
        }
    }
}

/**
 * Opens [picker] at the ROM folders' start ([RomFolders.start]), or at [above]'s answer when it has one. The start is looked
 * for as the page opens, never in the press: a card can take seconds to answer (report 6097).
 */
@Composable
internal fun rememberOpenAtRoms(picker: FilePicker<Uri?>?, above: () -> Uri? = { null }): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val to by rememberUpdatedState(picker)
    val at by rememberUpdatedState(above)
    LaunchedEffect(Unit) { if (at() == null) RomFolders.lookForStart(context) }
    return remember(scope) {
        var opening: Job? = null
        {
            val known = at()
            if (known != null) to?.launch(known)
            else if (opening?.isActive != true) opening = scope.launch { to?.launch(RomFolders.start(context)) }
        }
    }
}
