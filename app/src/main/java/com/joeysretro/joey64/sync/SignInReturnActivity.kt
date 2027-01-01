package com.joeysretro.joey64.sync

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** A service's sign-in page sends the player here: hands the address to the sign-in that waits and brings Joey64 back. Anyone can open it, so [LinkSignIn] decides what an address is worth. */
class SignInReturnActivity : Activity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        LinkSignIn.came.value = intent?.dataString?.take(4096)
        packageManager.getLaunchIntentForPackage(packageName)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
        finish()
    }
}
