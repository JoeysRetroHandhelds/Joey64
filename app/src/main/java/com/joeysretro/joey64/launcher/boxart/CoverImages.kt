package com.joeysretro.joey64.launcher.boxart

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decoded covers for the grid, kept in memory (an eighth of the app's heap), at about the size they're shown, so scrolling
 * back doesn't read or decode again. A tile that scrolled away before its turn is never read.
 */
object CoverImages {
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    private val keys = CoverKeys()
    private const val OWN_WIDTH = 1024
    /** A few at a time: more only makes each wait longer on a card. */
    private val readers = Dispatchers.IO.limitedParallelism(4)

    fun cached(cover: Cover, width: Int = 0): ImageBitmap? = cache.get(keys.key(cover.name, width))

    // The launcher shares the game's process. When both are hidden, let go of
    // offscreen covers. Visible tiles can still hold their own bitmap references.
    fun releaseCachedCovers() = cache.evictAll()

    fun replaced(name: String) = keys.replaced(name)

    suspend fun load(context: Context, cover: Cover, width: Int = 0): ImageBitmap? {
        // A decode started before a replacement must never populate the replacement's cache key.
        val key = keys.key(cover.name, width)
        cache.get(key)?.let { return it }
        return withContext(readers) {
            val bytes = if (cover.file != null) runCatching { cover.file.readBytes() }.getOrNull()
                else if (cover.own != null) OwnArt.bytes(context, cover.own) else Covers.store(context).read(cover.name)
            // The player's own pictures can be any size: never read whole.
            val picture = bytes?.let { decode(it, if (cover.own != null && width == 0) OWN_WIDTH else width) }?.asImageBitmap()?.also { cache.put(key, it) }
            if (picture == null && cover.own != null) OwnArt.failed(context, cover.name.split('/')[1], cover.own)
            picture
        }
    }

    private fun decode(bytes: ByteArray, width: Int): android.graphics.Bitmap? {
        val o = BitmapFactory.Options()
        if (width > 0) {
            o.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            o.inJustDecodeBounds = false
            o.inSampleSize = sample(o.outWidth, o.outHeight, width)
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    }

    /** The most a [w] x [h] picture can be halved and still fill a tile [width] wide (the tile's 1.45:1, cropped), give or take a tenth. */
    internal fun sample(w: Int, h: Int, width: Int): Int {
        var s = 1
        while (w / (s * 2) >= width * .9f && h / (s * 2) >= width / 1.45f * .9f) s *= 2
        return s
    }

    /**
     * Goes up when a box art run has written covers. A tile's file is the same path when its cover is replaced
     * (Joey64's own cover over ScreenScraper's), and its game row doesn't change, so nothing made the tile look
     * again: the old picture stayed until the app restarted (Thor 2026-11-12, Sands of Time). [rememberCover] reads it.
     */
    val version = androidx.compose.runtime.mutableIntStateOf(0)

    fun changed() { version.intValue++ }
}

/** [cover]'s picture, null while it loads or when it can't be read. [width]: the tile's, in pixels; 0 keeps it whole. */
@Composable
fun rememberCover(cover: Cover?, width: Int = 0): State<ImageBitmap?> {
    val version = CoverImages.version.intValue
    val context = LocalContext.current.applicationContext
    return produceState(cover?.let { CoverImages.cached(it, width) }, cover, width, version) {
        // A new key keeps the old picture until it's set: set it each time, so No box art (null)
        // or a new image doesn't leave the last cover up. A replaced file keeps the old picture until the new one is
        // decoded, so it doesn't blink.
        if (cover == null) { value = null; return@produceState }
        value = CoverImages.cached(cover, width) ?: CoverImages.load(context, cover, width)
    }
}
