package com.joeysretro.joey64

import androidx.compose.ui.text.input.TextFieldValue
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.LifecycleOwner
import com.joeysretro.joey64.launcher.components.FarTyping
import com.joeysretro.joey64.launcher.components.FocusSafeFrame
import com.joeysretro.joey64.launcher.components.KeyOrTouch
import com.joeysretro.joey64.launcher.components.PopupLayers
import com.joeysretro.joey64.launcher.components.PopupLayersHost
import com.joeysretro.joey64.video.OtherWindow

/**
 * The pause menu's window on another screen ([w]). It never takes Android's focus: that would take the controller from the
 * game screen, and which of two screens has it follows the last touch. The game screen hands the keys over instead
 * ([key], [motion]); a finger on a second screen that is touchable reaches the window itself. Main thread.
 */
class FarMenu(private val activity: Activity, private val w: OtherWindow, private val owner: LifecycleOwner,
              dress: (View) -> Unit, bringHere: () -> Unit, content: @Composable () -> Unit) {
    val layers = PopupLayers(if (w.builtIn) Typing(activity) else TvTyping(activity, w), tv = !w.builtIn, bringHere)
    private val back = OnBackPressedDispatcher {}
    private var backDown = false
    private var added = false

    // The window's own context isn't an activity's: a page of Android's or a browser is opened by the game screen, on the device.
    private val context = object : ContextWrapper(w.context) {
        override fun startActivity(intent: Intent) = activity.startActivity(intent)
        override fun startActivity(intent: Intent, options: Bundle?) = activity.startActivity(intent, options)
    }

    private val root = object : FocusSafeFrame(context) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean = layers.callback?.dispatchTouchEvent(ev) ?: super.dispatchTouchEvent(ev)
        fun touch(ev: MotionEvent) = super.dispatchTouchEvent(ev)
    }

    init {
        val keys = object : Window.Callback by activity {
            override fun dispatchKeyEvent(event: KeyEvent) = give(event)
            override fun dispatchGenericMotionEvent(event: MotionEvent) = root.dispatchGenericMotionEvent(event)
            override fun dispatchTouchEvent(event: MotionEvent) = root.touch(event)
        }
        // As a popup's own window has them (JoeyDialog's PopupWindowSetup).
        layers.callback = com.joeysretro.joey64.controls.TriggerKeys.Callback(KeyOrTouch(com.joeysretro.joey64.controls.LidTouch.Callback(keys), tv = false, root))
        dress(root)
        root.setViewTreeOnBackPressedDispatcherOwner(object : OnBackPressedDispatcherOwner {
            override val lifecycle get() = owner.lifecycle
            override val onBackPressedDispatcher get() = back
        })
        root.addView(ComposeView(context).apply { setContent { PopupLayersHost(layers, content) } },
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** Shows or hides the window; false when Android wouldn't have it (the menu then opens on the device). */
    fun show(on: Boolean): Boolean {
        backDown = false
        if (on && !added) try {
            w.windows.addView(root, WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT,
            ).apply {
                token = w.token
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            })
            added = true
        } catch (e: RuntimeException) {
            JLog.e(MainActivity.TAG, "pause menu: can't open on the other screen: $e")
            return false
        }
        root.visibility = if (on) View.VISIBLE else View.GONE
        if (!on) layers.typing.close()
        return true
    }

    /** Hidden for a while with what is open in it: a window's root that is invisible, not gone, keeps its focus. */
    fun veil(on: Boolean) {
        backDown = false
        root.visibility = if (on) View.INVISIBLE else View.VISIBLE
        if (on) layers.typing.close()
    }

    fun key(event: KeyEvent): Boolean {
        val editor = layers.typing as? TvTyping
        if (editor?.active == true) return editor.key(event)
        return layers.callback?.dispatchKeyEvent(event) ?: false
    }
    /** A stick or trigger; false leaves it to Android, which makes D-pad presses of it for the game screen. */
    fun motion(event: MotionEvent): Boolean = (layers.typing as? TvTyping)?.active == true || layers.callback?.dispatchGenericMotionEvent(event) == true

    private fun give(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        // Android gives a window without a focused view one on the first D-pad press; no window without the focus gets that.
        if (down && root.findFocus() == null) root.requestFocus()
        if (event.keyCode == KeyEvent.KEYCODE_BACK && down && event.repeatCount == 0) backDown = true
        if (root.dispatchKeyEvent(event)) return true
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return false
        if (!down && backDown) {
            backDown = false
            if (!event.isCanceled) { if (back.hasEnabledCallbacks()) back.onBackPressed() else layers.back() }
        }
        return true
    }

    fun destroy() {
        layers.typing.close()
        if (added) try { w.windows.removeViewImmediate(root) } catch (e: Exception) {}
        added = false
        (root.getChildAt(0) as? ComposeView)?.disposeComposition()
    }

    /** The keyboard on the device's own screen, on a field there that nobody sees; the menu's own field shows the text. */
    private class Typing(private val activity: Activity) : FarTyping {
        private var field: Field? = null

        override fun open(value: TextFieldValue, password: Boolean, lines: Boolean, onText: (TextFieldValue) -> Unit,
                      onDone: () -> Unit, onClosed: () -> Unit, unavailable: () -> Unit) {
            close()
            val f = Field(activity, onClosed)
            f.alpha = 0f
            f.inputType = InputType.TYPE_CLASS_TEXT or when {
                password -> InputType.TYPE_TEXT_VARIATION_PASSWORD
                lines -> InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                else -> 0
            }
            f.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or if (lines) 0 else EditorInfo.IME_ACTION_DONE
            f.setText(value.text); f.setSelection(f.text.length)
            f.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = onText(TextFieldValue(s?.toString().orEmpty(), androidx.compose.ui.text.TextRange(s?.length ?: 0)))
            })
            f.setOnEditorActionListener { _, _, _ -> if (lines) false else { onDone(); true } }
            field = f
            activity.addContentView(f, ViewGroup.LayoutParams(1, 1))
            f.requestFocus()
            f.post { if (field === f) activity.getSystemService(InputMethodManager::class.java).showSoftInput(f, 0) }
        }

        override fun close() {
            val f = field ?: return
            field = null
            activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(f.windowToken, 0)
            (f.parent as? ViewGroup)?.removeView(f)
        }

        private class Field(context: Context, private val onClosed: () -> Unit) : EditText(context) {
            override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
                if (keyCode != KeyEvent.KEYCODE_BACK && keyCode != KeyEvent.KEYCODE_BUTTON_B) return super.onKeyPreIme(keyCode, event)
                if (event.action == KeyEvent.ACTION_UP) onClosed()
                return true
            }
        }
    }
}
