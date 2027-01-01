package com.joeysretro.joey64.launcher.storage

/** The folder [at] inside [whole], as a space of its own. */
class SubSpace(private val whole: FileSpace, private val at: List<String>) : FileSpace {
    override fun list(dir: List<String>) = whole.list(at + dir)
    override fun listKnown(dir: List<String>) = whole.listKnown(at + dir)
    override fun exists(path: List<String>) = whole.exists(at + path)
    override fun invalidateListing(dir: List<String>) = whole.invalidateListing(at + dir)
    override fun knownAbsent(path: List<String>) = whole.knownAbsent(at + path)
    override fun knownAbsent(dir: List<String>, names: Collection<String>) = whole.knownAbsent(at + dir, names)
    override fun unlisted(dir: List<String>) = whole.unlisted(at + dir)
    override fun entry(path: List<String>) = whole.entry(at + path)
    override fun openRead(path: List<String>) = whole.openRead(at + path)
    override fun openDirect(path: List<String>) = whole.openDirect(at + path)
    override fun openWrite(path: List<String>) = whole.openWrite(at + path)
    override fun rename(path: List<String>, newName: String) = whole.rename(at + path, newName)
    override fun replace(part: List<String>, name: String, may: (ByteArray?) -> Boolean) = whole.replace(at + part, name, may)
    override fun delete(path: List<String>) = whole.delete(at + path)
    override fun setModified(path: List<String>, time: Long) = whole.setModified(at + path, time)
    override fun openFd(path: List<String>, mode: String) = whole.openFd(at + path, mode)
}
