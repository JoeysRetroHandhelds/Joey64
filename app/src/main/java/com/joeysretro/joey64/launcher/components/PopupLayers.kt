package com.joeysretro.joey64.launcher.components

import androidx.compose.ui.text.input.TextFieldValue
import android.view.Window
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/** What a popup may take over of the window it is in: its keys and stick moves ([android.view.Window.getCallback]). */
interface PopupKeys { var callback: Window.Callback? }

/** Typing for a popup whose window can't open the keyboard: a TV can refuse the request and return to the controller keyboard. */
interface FarTyping {
    fun open(value: TextFieldValue, password: Boolean, lines: Boolean, onText: (TextFieldValue) -> Unit,
                      onDone: () -> Unit, onClosed: () -> Unit, unavailable: () -> Unit)
    fun close()
}

/**
 * Popups drawn one over the other inside one window that never has Android's focus: the pause menu on another screen,
 * where the game screen keeps the controller and hands the keys over (video/FarMenu). A popup anywhere else opens a
 * window of its own ([PopupWindow]). The top layer counts as the focused window, as a popup's own window would.
 */
@Stable
class PopupLayers(val typing: FarTyping, /** They are on a TV, not on the device's second screen. */ val tv: Boolean, /** Brings what is open to the device's own screen, for what only works there. */ val bringHere: () -> Unit) : PopupKeys {
    internal class Layer(val close: () -> Unit) {
        var locals by mutableStateOf<CompositionLocalContext?>(null)
        var content by mutableStateOf<@Composable () -> Unit>({})
    }
    internal val stack = mutableStateListOf<Layer>()
    override var callback: Window.Callback? = null

    /** Android's Back: the top popup's. */
    fun back() { stack.lastOrNull()?.close?.invoke() }
}

val LocalPopupLayers = staticCompositionLocalOf<PopupLayers?> { null }

/** The popup's window for [view] as its keys go, null outside one. */
fun popupKeys(view: android.view.View, layers: PopupLayers?): PopupKeys? =
    layers ?: (view.parent as? DialogWindowProvider)?.window?.let { w ->
        object : PopupKeys {
            override var callback: Window.Callback?
                get() = w.callback
                set(v) { w.callback = v }
        }
    }

/** Draws [layers], bottom first; [content] is what opens them. */
@Composable
fun PopupLayersHost(layers: PopupLayers, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPopupLayers provides layers) { content() }
    for (l in layers.stack.toList()) key(l) { Box(Modifier.fillMaxSize()) { l.locals?.let { CompositionLocalProvider(it) { l.content() } } } }
}

/** A popup's own window; inside a [PopupLayersHost], the next layer there. [top]: nothing is over it (always so for a window). */
@Composable
internal fun PopupWindow(onDismiss: () -> Unit, content: @Composable (top: Boolean) -> Unit) {
    val layers = LocalPopupLayers.current
    if (layers == null) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = true,
                // The window fills the screen, so "outside" is the popup's own dim: handled there.
                dismissOnClickOutside = false,
            ),
        ) { content(true) }
        return
    }
    val close = androidx.compose.runtime.rememberUpdatedState(onDismiss)
    val layer = remember { PopupLayers.Layer { close.value() } }
    layer.locals = currentCompositionLocalContext
    layer.content = {
        val top = layers.stack.lastOrNull() === layer
        val window = LocalWindowInfo.current
        val info = remember(window, top) { object : WindowInfo by window { override val isWindowFocused get() = top } }
        CompositionLocalProvider(LocalWindowInfo provides info) { content(top) }
    }
    DisposableEffect(layer) {
        layers.stack.add(layer)
        onDispose { layers.stack.remove(layer) }
    }
}
