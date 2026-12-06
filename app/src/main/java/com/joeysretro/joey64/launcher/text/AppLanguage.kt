package com.joeysretro.joey64.launcher.text

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import com.joeysretro.joey64.R
import java.util.Locale

/**
 * English until there's a translation (issue #10). With no strings for the device's language the text falls back to
 * English, but Android still takes that language's plural rules and digits for it: a Russian device showed "21 point",
 * a French one "0 point", and Persian or Bengali digits came into "%d" (batch 5 review, 2026-12-06). So where the
 * resources have no translation for the language in use, they resolve as English, plurals and numbers included.
 *
 * A translation says it is one with `<bool name="lang_translated">true</bool>` in its values-xx folder (res/values/lang.xml
 * has false). The debug pseudo-locales (en-XA, ar-XB) are left alone: they're for checking layouts.
 */
object AppLanguage {
    private val ENGLISH: Locale = Locale.ENGLISH

    /** True when [res] (resolved for [conf]) has no translation for the language in use, which isn't English. */
    fun needsEnglish(conf: Configuration, res: Resources): Boolean {
        val loc = conf.locales.takeIf { !it.isEmpty }?.get(0) ?: return false
        if (loc.language == "en") return false
        if (loc.country == "XA" || loc.country == "XB") return false
        return !res.getBoolean(R.bool.lang_translated)
    }

    /** An override that only sets the locale (every other field left undefined, so it follows the device). */
    fun englishOverride(): Configuration = Configuration().apply { setLocales(LocaleList(ENGLISH)) }

    /** For an activity's attachBaseContext, after super: English resources where there's no translation. */
    fun apply(activity: Activity, base: Context) {
        if (needsEnglish(base.resources.configuration, base.resources)) activity.applyOverrideConfiguration(englishOverride())
    }

    /** For a service's or other plain context's attachBaseContext: the context to attach. */
    fun wrap(base: Context): Context =
        if (needsEnglish(base.resources.configuration, base.resources)) base.createConfigurationContext(englishOverride()) else base

    /** For the session log: the device's language, the one the text uses, and (debug builds) a plural with a number. */
    fun logLine(activity: Context, base: Context): String {
        val device = base.resources.configuration.locales.toLanguageTags()
        val used = activity.resources.configuration.locales.toLanguageTags()
        val english = needsEnglish(base.resources.configuration, base.resources)
        val sample = if (com.joeysretro.joey64.BuildConfig.DEBUG)
            ", sample \"" + activity.resources.getQuantityString(R.plurals.ra_pop_points, 21, 21) + "\"" +
                (if (english) " (device rules: \"" + base.resources.getQuantityString(R.plurals.ra_pop_points, 21, 21) + "\")" else "")
        else ""
        return "language: $device, text in $used" + (if (english) " (no translation: English plurals and digits)" else "") + sample
    }

    @Volatile private var cache: Pair<LocaleList, Resources>? = null

    /** Resources for words from any context (the application's included, which no activity override reaches). */
    fun resources(context: Context): Resources {
        val res = context.resources
        val conf = res.configuration
        if (!needsEnglish(conf, res)) return res
        cache?.let { (locales, english) -> if (locales == conf.locales) return english }
        val english = context.createConfigurationContext(englishOverride()).resources
        cache = conf.locales to english
        return english
    }
}
