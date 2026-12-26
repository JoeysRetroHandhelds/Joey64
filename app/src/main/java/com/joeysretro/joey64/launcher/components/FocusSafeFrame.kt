package com.joeysretro.joey64.launcher.components

import android.content.Context
import android.graphics.Rect
import android.widget.FrameLayout
import com.joeysretro.joey64.JLog

/**
 * Holds a ComposeView between the window and Compose, so a focus request from Android's view tree that finds a Compose
 * focus node already gone is a refusal, not a crash.
 *
 * When a focused Compose node leaves, Compose clears the view's focus and Android asks the root view to take it again
 * (View.clearFocus -> rootViewRequestFocus -> AndroidComposeView.requestFocus). Compose then enters its focus tree, and a
 * focusRestorer whose fallback FocusRequester belongs to an element that has just left (the Library grid's first tile,
 * scrolled away or torn down) calls that requester with no guard: "FocusRequester is not initialized" ended the launcher
 * (reports 1532, 0.2.14, and 1493, 0.2.13). Compose 1.8's FocusRestorerNode makes that call itself, so the app can't
 * catch it any lower than here. Refusing matches [FocusLanding]: the next window focus or D-pad press lands focus.
 */
open class FocusSafeFrame(context: Context) : FrameLayout(context) {
    override fun onRequestFocusInDescendants(direction: Int, previouslyFocusedRect: Rect?): Boolean =
        try {
            super.onRequestFocusInDescendants(direction, previouslyFocusedRect)
        } catch (e: IllegalStateException) {
            if (e.message?.contains("FocusRequester is not initialized") != true) throw e
            JLog.i(TAG, "A focus request from the view tree found a Compose element detached; refused")
            false
        }

    private companion object { const val TAG = "Joey64Focus" }
}
