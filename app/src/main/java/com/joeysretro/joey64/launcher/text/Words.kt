package com.joeysretro.joey64.launcher.text

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * UI words from the string resources (issue #10), for code outside composition that builds text (helpers, models).
 * Plain JVM tests give their own, which reads res/values/strings.xml (test TestWords), so they keep checking the English.
 */
interface Words {
    fun get(@StringRes id: Int, vararg args: Any): String
    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String
}

/** [Words] from [context]'s resources, read each time (never at class init), so they follow the locale. */
class ContextWords(private val context: Context) : Words {
    // AppLanguage: English plurals and digits where there's no translation, also from the application's context.
    override fun get(id: Int, vararg args: Any): String =
        AppLanguage.resources(context).let { if (args.isEmpty()) it.getString(id) else it.getString(id, *args) }
    override fun plural(id: Int, count: Int, vararg args: Any): String = AppLanguage.resources(context).getQuantityString(id, count, *args)
}

/** [Words] for the composition's context; made again when the configuration (the locale) changes. */
@Composable
fun rememberWords(): Words {
    val context = LocalContext.current
    val conf = LocalConfiguration.current
    return remember(context, conf) { ContextWords(context) }
}
