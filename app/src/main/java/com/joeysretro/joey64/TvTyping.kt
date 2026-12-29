package com.joeysretro.joey64

import android.app.Activity
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.widget.doAfterTextChanged
import com.joeysretro.joey64.launcher.components.FarTyping
import com.joeysretro.joey64.video.OtherWindow

/** showSoftInput's result alone says nothing about which display Android used. */
internal class TvIme {
    enum class Action { Wait, Return, Close }
    private var shown = false
    fun check(tv: Boolean, local: Boolean, timeout: Boolean, hardware: Boolean): Action {
        if (local) return Action.Return
        if (tv) shown = true
        return when {
            tv || hardware -> Action.Wait
            shown -> Action.Close
            timeout -> Action.Return
            else -> Action.Wait
        }
    }
}

/** Only Android's key creates a focusable panel. The game and its controller menu never take focus. */
internal class TvTyping(private val activity: Activity, private val w: OtherWindow) : FarTyping {
    private var field: Editor? = null
    val active get() = field != null

    override fun open(value: TextFieldValue, password: Boolean, lines: Boolean, onText: (TextFieldValue) -> Unit,
                      onDone: () -> Unit, onClosed: () -> Unit, unavailable: () -> Unit) {
        close()
        if (!w.display.isValid || w.token == null) { unavailable(); return }
        val editor = Editor(w.context, onClosed)
        editor.apply {
            inputType = InputType.TYPE_CLASS_TEXT or when {
                password -> InputType.TYPE_TEXT_VARIATION_PASSWORD
                lines -> InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                else -> 0
            }
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or
                if (lines) 0 else EditorInfo.IME_ACTION_DONE
            setBackgroundColor(0xff142132.toInt())
            setTextColor(android.graphics.Color.WHITE)
            textSize = 20f
            maxLines = if (lines) 4 else 1
            setText(value.text)
            setSelection(value.selection.start, value.selection.end)
            doAfterTextChanged { publish() }
            send = { if (field === editor) onText(it) }
            setOnEditorActionListener { _, _, event ->
                if (lines) false else {
                    if (field === editor && (event == null || event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0)) onDone()
                    true
                }
            }
        }
        field = editor
        val ime = TvIme()
        fun check(timeout: Boolean) {
            if (field !== editor) return
            val action = ime.check(editor.imeVisible(), activity.window.decorView.imeVisible(), timeout, editor.hardware)
            when (action) {
                TvIme.Action.Return -> { close(); unavailable() }
                TvIme.Action.Close -> { close(); onClosed() }
                TvIme.Action.Wait -> Unit
            }
        }
        editor.setOnApplyWindowInsetsListener { view, insets ->
            view.post { check(false) }
            insets
        }
        try {
            w.windows.addView(editor, WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL, WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                token = w.token
                gravity = android.view.Gravity.BOTTOM
                @Suppress("DEPRECATION")
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            })
            editor.requestFocus()
            editor.postDelayed({ check(true) }, 1500)
        } catch (_: RuntimeException) {
            close()
            unavailable()
        }
    }

    // Some controllers keep sending keys to the activity. Never pass them through to the underlying menu.
    fun key(event: KeyEvent): Boolean {
        field?.dispatchKeyEvent(event)
        return true
    }

    override fun close() {
        val editor = field ?: return
        field = null
        editor.send = null
        editor.windowToken?.let { token ->
            editor.context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(token, 0)
        }
        editor.text?.clear()
        try { w.windows.removeViewImmediate(editor) } catch (_: RuntimeException) { /* display removed */ }
    }

    private fun View.imeVisible() = if (Build.VERSION.SDK_INT >= 30)
        rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
    else androidx.core.view.ViewCompat.getRootWindowInsets(this)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true

    private class Editor(context: Context, val back: () -> Unit) : EditText(context) {
        var send: ((TextFieldValue) -> Unit)? = null
        var hardware = false
        fun publish() {
            val change = send ?: return
            val s = text ?: return
            val a = BaseInputConnection.getComposingSpanStart(s)
            val b = BaseInputConnection.getComposingSpanEnd(s)
            change(TextFieldValue(s.toString(), TextRange(selectionStart.coerceAtLeast(0), selectionEnd.coerceAtLeast(0)),
                if (a >= 0 && b > a) TextRange(a, b) else null))
        }
        override fun onSelectionChanged(start: Int, end: Int) {
            super.onSelectionChanged(start, end)
            publish()
        }
        override fun onWindowFocusChanged(focused: Boolean) {
            super.onWindowFocusChanged(focused)
            if (focused) post {
                if (send != null && hasWindowFocus() && hasFocus()) context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0)
            }
        }
        private fun backKey(e: KeyEvent): Boolean {
            if (e.keyCode != KeyEvent.KEYCODE_BACK && e.keyCode != KeyEvent.KEYCODE_BUTTON_B) return false
            if (e.action == KeyEvent.ACTION_UP && !e.isCanceled && send != null) back()
            return true
        }
        override fun onKeyPreIme(code: Int, event: KeyEvent) = backKey(event) || super.onKeyPreIme(code, event)
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.isPrintingKey && event.device?.isVirtual == false) hardware = true
            return backKey(event) || super.dispatchKeyEvent(event)
        }
    }
}
