package com.joeysretro.joey64.sync

/**
 * What the player deleted here and the sync hasn't noted yet, by place and path. Noted before the file goes, without waiting
 * for a pass that runs: until a deletion is over its file is left alone, and then the book says the place's copy stays there.
 * [read] and [write] keep it, as the app can end in between.
 */
internal class Deletes(private val read: () -> Set<String>, private val write: (Set<String>) -> Unit) {
    private val going = HashMap<String, Int>()
    private fun key(of: String, path: String) = "$of\n$path"

    @Synchronized fun begin(of: String, path: String) { val k = key(of, path); going[k] = (going[k] ?: 0) + 1; read().let { if (k !in it) write(it + k) } }
    /** [ok]: the file is gone. */
    @Synchronized fun end(of: String, path: String, ok: Boolean) {
        val k = key(of, path); val n = (going.remove(k) ?: 1) - 1
        if (n > 0) going[k] = n else if (!ok) read().let { if (k in it) write(it - k) }
    }
    @Synchronized fun waits(of: String, path: String) = key(of, path) in read()
    /** Those that are over. */
    @Synchronized fun over(of: String): List<String> = read().filter { it.startsWith("$of\n") && it !in going }.map { it.substringAfter('\n') }
    @Synchronized fun noted(of: String, path: String) { val k = key(of, path); if (k !in going) write(read() - k) }
}
