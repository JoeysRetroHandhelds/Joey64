package com.joeysretro.joey64.video

import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words

/**
 * Why a texture pack can't be opened, used, converted or added (issue #10). What's saved (failures.json, status.json)
 * and compared is the [Reason]'s stable [Reason.code] with its [arg]; the words come from the string resources only
 * when shown ([text], [short]). [read] still takes the English sentences saved before the codes.
 */
data class TexFail(val reason: Reason, val arg: String = "") {
    /** How the sentence starts: "Can't open it: ...", "Can't use it: ...", or the reason alone. */
    enum class Lead { Open, Use, None }

    /**
     * [legacy]: the English sentence saved before the codes (%s: [arg]), read back by [read] and written to the logs.
     * [retried]: a failure of the file or storage, not the pack: tried again at the next run, not kept.
     */
    enum class Reason(val code: String, val lead: Lead, @StringRes val words: Int, val legacy: String, val retried: Boolean = false) {
        /** [arg] ".zip" or ".7z". */
        Damaged("damaged", Lead.Open, R.string.texpack_why_damaged, "Can't open it: the %s is damaged"),
        Password("password", Lead.Open, R.string.texpack_why_password, "Can't open it: it needs a password"),
        /** The added file was deleted (a lasting failure, not tried again). */
        Gone("gone", Lead.Open, R.string.texpack_why_gone, "Can't open it: the file isn't there any more"),
        NoPack("nopack", Lead.Use, R.string.texpack_why_no_pack, "Can't use it: there's no texture pack in it"),
        Outside("outside", Lead.Use, R.string.texpack_why_outside, "Can't use it: a name in it points outside the pack"),
        /** Taking a file out stopped with too little left on Joey64's storage. */
        NoRoom("noroom", Lead.None, R.string.texpack_why_no_room, "there isn't room for it", retried = true),
        Unreadable("unreadable", Lead.None, R.string.texpack_why_unreadable, "the file can't be read", retried = true),
        NotCopied("notcopied", Lead.None, R.string.texpack_why_not_copied, "the pack couldn't be copied", retried = true),
        NotWritten("notwritten", Lead.None, R.string.texpack_why_not_written, "a file couldn't be written", retried = true),
        /** [arg]: the error's class name. */
        Crashed("crashed", Lead.None, R.string.texpack_why_crashed, "it couldn't be converted (%s)"),
        NotMade("notmade", Lead.None, R.string.texpack_why_not_made, "the pack file couldn't be made"),
        NoHtc("nohtc", Lead.None, R.string.texpack_why_no_htc, "this version of Joey64 can't read HTC packs"),
        NotWhole("notwhole", Lead.None, R.string.texpack_why_not_whole, "the pack in it isn't whole"),
        NoPngs("nopngs", Lead.None, R.string.texpack_why_no_pngs, "no PNGs found in it"),
        /** A PNG pack's folder (copied from its grant). */
        FolderUnreadable("folderunreadable", Lead.None, R.string.texpack_why_folder_unreadable, "the folder can't be read"),
        /** Removed while its PNGs were copied. */
        Removed("removed", Lead.None, R.string.texpack_why_removed, "it was removed"),
        /** [arg] "<failed>/<total>" (a plural on the total). */
        FilesNotCopied("filesnotcopied", Lead.None, 0, "%s files couldn't be copied"),
        /** Card 2's (a pick looked through; never saved). */
        PickUnreadable("pickunreadable", Lead.None, R.string.texpack_why_pick_unreadable, "it can't be read"),
        NotAPackFile("notapackfile", Lead.None, R.string.texpack_why_not_a_pack_file, "it isn't a .zip, .7z, .hts or .htc"),
        AlreadyAdded("alreadyadded", Lead.None, R.string.texpack_why_already_added, "already added"),
        /** Saved text that matches no reason (shown as it was saved). */
        Other("other", Lead.None, 0, "%s"),
    }

    /** "Can't ..." sentences (the archives' own, queue 5t): shown as they are; the rest are a conversion's ("Can't convert it: ..."). */
    val cant: Boolean get() = reason.lead != Lead.None || (reason == Reason.Other && arg.startsWith("Can't"))

    /** The reason without its lead: "the .zip is damaged" (card 2's left-out line, the in-game pop-up). */
    fun short(words: Words): String = when (reason) {
        Reason.Other -> if (cant) arg.substringAfter(": ") else arg
        Reason.FilesNotCopied -> {
            val (failed, total) = counts()
            words.plural(R.plurals.texpack_why_files_not_copied, total, failed, total)
        }
        Reason.Damaged, Reason.Crashed -> words.get(reason.words, arg)
        else -> words.get(reason.words)
    }

    /** The whole sentence: "Can't open it: the .zip is damaged". */
    fun text(words: Words): String = when (reason.lead) {
        Lead.Open -> words.get(R.string.texpack_why_cant_open, short(words))
        Lead.Use -> words.get(R.string.texpack_why_cant_use, short(words))
        Lead.None -> if (reason == Reason.Other) arg else short(words)
    }

    private fun counts(): Pair<Int, Int> {
        val parts = arg.split('/')
        return (parts.getOrNull(0)?.toIntOrNull() ?: 0) to (parts.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    /** What's saved: "damaged:.zip", "nopngs". */
    fun encode(): String = if (arg.isEmpty() || reason == Reason.Other) (if (reason == Reason.Other) arg else reason.code) else reason.code + ":" + arg

    /** The old English sentence, for the logs. */
    override fun toString(): String = when (reason) {
        Reason.FilesNotCopied -> counts().let { (f, t) -> "$f of $t files couldn't be copied" }
        else -> reason.legacy.replace("%s", arg)
    }

    companion object {
        fun damaged(archive: String) = TexFail(Reason.Damaged, TexArchives.kind(archive))
        fun crashed(e: Throwable) = TexFail(Reason.Crashed, e.javaClass.simpleName)
        fun filesNotCopied(failed: Int, total: Int) = TexFail(Reason.FilesNotCopied, "$failed/$total")

        private val byCode = Reason.entries.filter { it != Reason.Other }.associateBy { it.code }
        private val crashedOld = Regex("it couldn't be converted \\((.*)\\)")
        private val filesOld = Regex("(\\d+) of (\\d+) files couldn't be copied")
        private val damagedOld = Regex("Can't open it: the (\\.zip|\\.7z) is damaged")

        /**
         * A saved reason: a code ("damaged:.zip"), or the English sentence saved before the codes; null for none. Text
         * matching neither is kept as [Reason.Other] and shown as it was.
         */
        fun read(s: String?): TexFail? {
            if (s.isNullOrEmpty()) return null
            if (' ' !in s) {
                val code = s.substringBefore(':')
                byCode[code]?.let { return TexFail(it, if (':' in s) s.substringAfter(':') else "") }
            }
            damagedOld.matchEntire(s)?.let { return TexFail(Reason.Damaged, it.groupValues[1]) }
            crashedOld.matchEntire(s)?.let { return TexFail(Reason.Crashed, it.groupValues[1]) }
            filesOld.matchEntire(s)?.let { return filesNotCopied(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            Reason.entries.firstOrNull { '%' !in it.legacy && it.legacy == s }?.let { return TexFail(it) }
            return TexFail(Reason.Other, s)
        }
    }
}
