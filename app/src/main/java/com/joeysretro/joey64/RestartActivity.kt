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
        // A newer game came while this lay under its screen: nothing is ended or started for the older one.
        // One whose file is gone goes on all the same: its old screen waits for that, and the next process closes without the file.
        if (latest(this).replaced(intent.action.takeIf { intent.getBooleanExtra(EXTRA_NOTED, false) })) { finish(); return }
        Process.killProcess(intent.getIntExtra(EXTRA_PID, -1))
        @Suppress("DEPRECATION")
        intent.getParcelableExtra<Intent>(EXTRA_NEXT)?.let {
            if (!intent.getBooleanExtra(EXTRA_LIBRARY, false)) startActivity(it)
            // The library first, under the game. CLEAR_TASK: what is left of the killed process's task goes.
            else startActivities(arrayOf(Intent(this, com.joeysretro.joey64.launcher.LauncherActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK), it))
        }
        finish()
        Runtime.getRuntime().exit(0)
    }

    companion object {
        private const val EXTRA_NEXT = "com.joeysretro.joey64.RESTART_NEXT"
        /** The restart could write down that it is the newest: without that, an older note says nothing about it. */
        private const val EXTRA_NOTED = "com.joeysretro.joey64.RESTART_NOTED"
        private const val EXTRA_LIBRARY = "com.joeysretro.joey64.RESTART_LIBRARY"
        private const val EXTRA_PID = "com.joeysretro.joey64.RESTART_PID"

        /** What a restart hands over isn't written again by this process. */
        internal val romCache = RomCache()

        private fun latest(c: Context) = LatestRestart(java.io.File(c.cacheDir, "restart"))
        @Volatile private var sent = false

        /** A game starts in this process after all: a restart sent from it before doesn't count any more. */
        fun gameStarted(c: Context) { if (sent) { sent = false; latest(c).sent("game") } }

        /**
         * A start unpacks its file. What this process handed over is kept ([romCache]); what one before it did, ended by Android
         * with its restart not run yet, isn't: such a restart doesn't count any more.
         */
        fun unpacking(c: Context) { if (!sent) latest(c).sent("game") }

        /**
         * [library]: the library is put under [next] anew. Android drops an activity whose process ends before its state was
         * saved, which is the library's while the game screen over it only just came: Quit then showed the app behind.
         */
        fun restart(from: Context, next: Intent, library: Boolean = false) {
            next.getStringExtra(MainActivity.EXTRA_ROM_PATH)?.let(romCache::hand)
            // Its own action each time: Android only brings a task to the front that began with this same intent (a game that
            // was itself started through here with none open), and the next game never came.
            val id = "com.joeysretro.joey64.RESTART.${java.util.UUID.randomUUID()}"
            val noted = latest(from).sent(id); sent = true
            from.startActivity(Intent(from, RestartActivity::class.java).apply {
                action = id
                putExtra(EXTRA_NEXT, next)
                putExtra(EXTRA_NOTED, noted)
                putExtra(EXTRA_LIBRARY, library)
                putExtra(EXTRA_PID, Process.myPid())
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }
}
