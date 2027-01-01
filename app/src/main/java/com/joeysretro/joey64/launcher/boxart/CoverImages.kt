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
import java.io.InputStream

internal inline fun <T> coverOrNull(read: () -> T?): T? = try {
    read()
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}

/**
 * Decoded covers for the grid, kept in memory (an eighth of the app's heap), at about the size they're shown, so scrolling
 * back doesn't read or decode again. A tile that scrolled away before its turn is never read.
 */
object CoverImages {
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    private val keys = CoverKeys()
    private const val DETAIL_WIDTH = 1024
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
            coverOrNull {
                val target = width.takeIf { it > 0 } ?: DETAIL_WIDTH
                val bitmap = when {
                    cover.file != null -> decode(target) { cover.file.inputStream() }
                    cover.own != null -> decode(target) { OwnArt.open(context, cover.own) }
                    else -> Covers.store(context).read(cover.name)?.let { bytes -> decode(target) { bytes.inputStream() } }
                }
                // A temporary allocation failure must not remove the folder match.
                if (bitmap == null && cover.own != null) OwnArt.failed(context, cover.name.split('/')[1], cover.own)
                bitmap?.asImageBitmap()?.also { cache.put(key, it) }
            }
        }
    }

    // Check the actual file before replacing a chosen picture. A cached tile can
    // outlive its storage card, so decode a small copy without touching the cache.
    internal fun canDecode(open: () -> InputStream?): Boolean {
        val probe = decode(64, open) ?: return false
        probe.recycle()
        return true
    }

    // A document stream need not support reset. Reopen after reading just the dimensions.
    private inline fun decode(width: Int, open: () -> InputStream?): android.graphics.Bitmap? {
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        open()?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        o.inJustDecodeBounds = false
        o.inSampleSize = sample(o.outWidth, o.outHeight, width)
        return open()?.use { BitmapFactory.decodeStream(it, null, o) }
    }

    /** The most a [w] x [h] picture can be halved and still fill a tile [width] wide (the tile's 1.45:1, cropped), give or take a tenth. */
    internal fun sample(w: Int, h: Int, width: Int): Int {
        if (width <= 0) return 1
        var s = 1
        while (w / (s * 2) >= width * .9f && h / (s * 2) >= width / 1.45f * .9f) s *= 2
        // One short edge can otherwise force a very long panorama to decode at full size.
        while (w.toLong() / s * (h / s) > 4L * width * width) s *= 2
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

/** [cover]'s picture, null while it loads or when it can't be read. [width]: the tile's in pixels, 0 for the detail view. */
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
