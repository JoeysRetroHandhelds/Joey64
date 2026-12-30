package com.joeysretro.joey64

import android.os.Build
import android.view.WindowManager.LayoutParams

/** Android 15 lays out non-floating windows behind every cutout. MainActivity.updateSafeArea
 * still keeps the game inside the safe area when the player has turned Fill camera cutout off. */
internal fun displayCutoutMode(fill: Boolean = true, sdk: Int = Build.VERSION.SDK_INT): Int = when {
    sdk >= 35 -> LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    fill -> LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    else -> LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
}
