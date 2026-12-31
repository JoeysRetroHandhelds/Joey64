package com.joeysretro.joey64.launcher.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import java.io.File

/** Opens one of Android's file or folder pickers ([rememberFilePicker]). */
class FilePicker<I> internal constructor(private val context: Context, private val launcher: ActivityResultLauncher<I>, private val missing: MutableState<Boolean>) {
    fun launch(input: I) {
        if (missing.value) return
        try {
            if (BuildConfig.DEBUG && File(context.filesDir, "dev_no_picker").exists()) throw ActivityNotFoundException("dev_no_picker")
            launcher.launch(input)
        } catch (e: ActivityNotFoundException) {
            JLog.w("Joey64Picker", "Android has no app to pick with: $e")
            missing.value = true
        }
    }
}

/**
 * Every picker of the launcher and the in-game pages (SharedElementsTest). Android's Files app shows them, and it can be
 * turned off or missing: a plain launch then closed Joey64. Here the player is told, and [onResult] gets a cancelled
 * pick once they close that, so the page goes on as after Back in the picker.
 */
@Composable
fun <I, O> rememberFilePicker(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): FilePicker<I> {
    val context = LocalContext.current
    val result by rememberUpdatedState(onResult)
    val missing = remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(contract) { result(it) }
    if (missing.value) FilesAppMissingPopup {
        missing.value = false
        result(contract.parseResult(Activity.RESULT_CANCELED, null))
    }
    return remember(context, launcher) { FilePicker(context, launcher, missing) }
}

@Composable
private fun FilesAppMissingPopup(onClose: () -> Unit) {
    val context = LocalContext.current
    JoeyDialog(onDismiss = onClose, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 460.dp) {
        Column {
            PopupTitle(stringResource(R.string.picker_missing_title))
            PopupNote(stringResource(R.string.picker_missing_text))
            ButtonRow(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                JoeyButton(stringResource(R.string.picker_missing_settings), primary = true, modifier = Modifier.initialFocus()) {
                    openFilesAppSettings(context)
                    onClose()
                }
                JoeyButton(stringResource(R.string.hint_close), primary = false, onClick = onClose)
            }
        }
    }
}

/** Android's Files app under Google's name and AOSP's (AndroidManifest's queries list both: a page for an app that isn't there opens empty). */
internal val FILES_APPS = listOf("com.google.android.documentsui", "com.android.documentsui")

/** The Files app's page in Android's settings, else the list of all apps. */
private fun openFilesAppSettings(context: Context) {
    val there = FILES_APPS.filter { try { context.packageManager.getPackageInfo(it, 0); true } catch (_: Exception) { false } }
    val pages = there.map { Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", it, null)) } +
        Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS) + Intent(Settings.ACTION_APPLICATION_SETTINGS)
    val opened = pages.any { try { context.startActivity(it); true } catch (_: Exception) { false } }
    if (!opened) JLog.w("Joey64Picker", "no settings page for the Files app")
}
