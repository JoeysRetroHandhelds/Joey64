package com.joeysretro.joey64.launcher.text

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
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
 *
 * Settings › Appearance › Language (langrow mockup 2026-12-07): Match system ("") or a
 * language tag, English or one of [available]. Android 13 and newer keep it as the app's own language
 * (LocaleManager, the same setting as Android's Settings › Apps › Joey64 › Language, so either place changes both);
 * older ones keep it in the `language` prefs and every screen's context gets it here ([apply], [wrap], [resources]).
 */
object AppLanguage {
    private val ENGLISH: Locale = Locale.ENGLISH
    private const val PREFS = "language"
    private const val KEY = "tag"
    private const val REOPEN = "reopen_settings"

    /** The translations in this build (values-xx folders with lang_translated true), as language tags. */
    fun available(): List<String> = com.joeysretro.joey64.BuildConfig.TRANSLATIONS.split(',').filter { it.isNotEmpty() }

    /** The Language setting's choices: Match system (""), English, then each translation. */
    fun choices(): List<String> = listOf("", "en") + available()

    /** A language's name written in itself; "" is the caller's own Match system words. */
    fun name(tag: String): String = when (tag) {
        "en" -> "English"
        "zh-CN" -> "简体中文"
        "zh-TW" -> "繁體中文"
        else -> Locale.forLanguageTag(tag).let { l -> l.getDisplayName(l).replaceFirstChar { it.titlecase(l) } }
    }

    /** The language picked in Settings, "" for Match system. */
    fun chosen(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            val list = context.getSystemService(LocaleManager::class.java)?.applicationLocales ?: return ""
            return if (list.isEmpty) "" else list[0].toLanguageTag()
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""
    }

    /**
     * Sets the language. Android 13 and newer restart the app's screens in it themselves; older ones get [activity]
     * recreated here (the game screen and other screens take it when they next open).
     */
    fun choose(activity: Activity, tag: String) {
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).putBoolean(REOPEN, true).commit()
        cache = null
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        } else activity.recreate()
    }

    /**
     * Sets the language without a screen to recreate: a restored backup or the data folder's settings copy (settings
     * audit 2026-12-10, L1b). Android 13 and newer restart the app's screens in it; older ones take it at the launcher's
     * restart that follows a restore. A tag this build has no translation for is left alone.
     */
    fun restore(context: Context, tag: String) {
        if (tag.isNotEmpty() && tag != "en" && tag !in available()) return
        if (tag == chosen(context)) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).commit()
        cache = null
        if (Build.VERSION.SDK_INT >= 33) context.getSystemService(LocaleManager::class.java)?.applicationLocales =
            if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
    }

    /** True once after [choose]: the launcher that starts again in the new language opens on Settings, where it was. */
    fun takeReopen(context: Context): Boolean {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.getBoolean(REOPEN, false)) return false
        p.edit().putBoolean(REOPEN, false).apply()
        return true
    }

    /** Before Android 13: the picked language's locale, when it's English or a translation this build has. */
    private fun pickedOld(base: Context): Locale? {
        if (Build.VERSION.SDK_INT >= 33) return null
        val tag = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""
        return if (tag == "en" || tag in available()) Locale.forLanguageTag(tag) else null
    }

    /** Android needs a first locale to select plural rules, even when the text is already English. */
    fun needsEnglish(conf: Configuration, res: Resources): Boolean {
        val loc = conf.locales.takeIf { !it.isEmpty }?.get(0) ?: return true
        if (loc.language == "en") return false
        if (loc.country == "XA" || loc.country == "XB") return false
        return !res.getBoolean(R.bool.lang_translated)
    }

    /** An override that only sets the locale (every other field left undefined, so it follows the device). */
    fun englishOverride(): Configuration = localeOverride(ENGLISH)

    private fun localeOverride(l: Locale): Configuration = Configuration().apply { setLocales(LocaleList(l)) }

    /** The override [base] needs: the picked language (before Android 13), else English where there's no translation. */
    private fun overrideFor(base: Context): Configuration? {
        pickedOld(base)?.let { return localeOverride(it) }
        return if (needsEnglish(base.resources.configuration, base.resources)) englishOverride() else null
    }

    /** For an activity's attachBaseContext, after super: the picked language, or English where there's no translation. */
    fun apply(activity: Activity, base: Context) {
        overrideFor(base)?.let { activity.applyOverrideConfiguration(it) }
    }

    /** For a service's or other plain context's attachBaseContext: the context to attach. */
    fun wrap(base: Context): Context = overrideFor(base)?.let { base.createConfigurationContext(it) } ?: base

    /** For the session log: the device's language, the one the text uses, and (debug builds) a plural with a number. */
    fun logLine(activity: Context, base: Context): String {
        val device = base.resources.configuration.locales.toLanguageTags()
        val used = activity.resources.configuration.locales.toLanguageTags()
        val english = needsEnglish(base.resources.configuration, base.resources)
        val picked = chosen(base).ifEmpty { "match system" }
        val sample = if (com.joeysretro.joey64.BuildConfig.DEBUG)
            ", sample \"" + activity.resources.getQuantityString(R.plurals.ra_pop_points, 21, 21) + "\"" +
                (if (english && !base.resources.configuration.locales.isEmpty)
                    " (device rules: \"" + base.resources.getQuantityString(R.plurals.ra_pop_points, 21, 21) + "\")" else "")
        else ""
        return "language: $device, setting $picked, text in $used" +
            (if (english) " (no translation: English plurals and digits)" else "") + sample
    }

    @Volatile private var cache: Triple<LocaleList, LocaleList, Resources>? = null

    /** Resources for words from any context (the application's included, which no activity override reaches). */
    fun resources(context: Context): Resources {
        val res = context.resources
        val conf = res.configuration
        val o = overrideFor(context) ?: return res
        if (o.locales == conf.locales) return res
        cache?.let { (from, to, r) -> if (from == conf.locales && to == o.locales) return r }
        val r = context.createConfigurationContext(o).resources
        cache = Triple(conf.locales, o.locales, r)
        return r
    }
}
