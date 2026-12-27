package com.joeysretro.joey64

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process

/**
 * Starts the game screen again in a fresh process (MainActivity.switchGame: the core cannot load a second game in the
 * process that loaded the first). Runs in its own process (":restart" in the manifest), as ProcessPhoenix does: it
 * kills the game's process, starts the next game, and ends its own process.
 */
class RestartActivity : Activity() {
    // English plurals and digits where the app has no translation for the device's language (AppLanguage, issue #10).
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        com.joeysretro.joey64.launcher.text.AppLanguage.apply(this, base)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Process.killProcess(intent.getIntExtra(EXTRA_PID, -1))
        @Suppress("DEPRECATION")
        intent.getParcelableExtra<Intent>(EXTRA_NEXT)?.let { startActivity(it) }
        finish()
        Runtime.getRuntime().exit(0)
    }

    companion object {
        private const val EXTRA_NEXT = "com.joeysretro.joey64.RESTART_NEXT"
        private const val EXTRA_PID = "com.joeysretro.joey64.RESTART_PID"

        /** A restart is on its way: this process ends, and the next may read the ROM cache. Nothing writes there any more. */
        @Volatile var underWay = false
            private set

        fun restart(from: Context, next: Intent) {
            underWay = true
            from.startActivity(Intent(from, RestartActivity::class.java).apply {
                // Its own action each time: Android only brings a task to the front that began with this same intent (a game that
                // was itself started through here with none open), and the next game never came.
                action = "com.joeysretro.joey64.RESTART.${android.os.SystemClock.elapsedRealtimeNanos()}"
                putExtra(EXTRA_NEXT, next)
                putExtra(EXTRA_PID, Process.myPid())
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }
}
