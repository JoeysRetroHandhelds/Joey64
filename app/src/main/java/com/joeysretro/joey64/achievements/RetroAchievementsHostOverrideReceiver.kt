package com.joeysretro.joey64.achievements

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.joeysretro.joey64.JLog

/**
 * RAOfflineProxy's host override (plan, Phase 7; the same broadcast Mupen64Plus AE takes):
 * `com.joeysretro.joey64.action.SET_RETROACHIEVEMENTS_HOST_OVERRIDE` with the string extra `host`, and
 * `...CLEAR_RETROACHIEVEMENTS_HOST_OVERRIDE`. RAOfflineProxy finds this receiver by its class name: keep the name.
 * Any app can send it and it doesn't say who sent it, so the address in it is never used: either action only makes
 * Joey64 ask RAOfflineProxy's own status provider again ([RaBridge.proxyNudge], [RaProxyStatus]), which says whether
 * it runs and on which port.
 */
class RetroAchievementsHostOverrideReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val host = when {
            action.endsWith(SET) -> intent.getStringExtra(EXTRA_HOST)?.trim()?.takeIf { it.isNotEmpty() }
            action.endsWith(CLEAR) -> null
            else -> { JLog.w(TAG, "unknown host-override action: $action"); return }
        }
        val pending = goAsync()
        RaBridge.proxyNudge(context, host) { pending.finish() }
    }

    private companion object {
        const val TAG = "joey64ra"
        const val SET = ".action.SET_RETROACHIEVEMENTS_HOST_OVERRIDE"
        const val CLEAR = ".action.CLEAR_RETROACHIEVEMENTS_HOST_OVERRIDE"
        const val EXTRA_HOST = "host"
    }
}
