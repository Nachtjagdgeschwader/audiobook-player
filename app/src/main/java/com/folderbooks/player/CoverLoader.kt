package com.folderbooks.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.widget.ImageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections

/**
 * Loads a book cover: the image file found in the book folder, or, if there is none,
 * the picture embedded in the first audio file. Results are cached in memory.
 */
object CoverLoader {
    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val missing: MutableSet<String> = Collections.synchronizedSet(HashSet())

    private fun key(book: Book, sizePx: Int) =
        "${book.coverUri ?: book.tracks.firstOrNull()?.uri}@$sizePx"

    /** Forget "no cover" results, e.g. after a rescan in which images might have been added. */
    fun clearMissing() = missing.clear()

    fun into(scope: CoroutineScope, view: ImageView, book: Book, sizePx: Int) {
        val key = key(book, sizePx)
        view.tag = key
        val cached = cache.get(key)
        if (cached != null) {
            showCover(view, cached)
            return
        }
        showPlaceholder(view)
        if (key in missing) return
        val appContext = view.context.applicationContext
        scope.launch {
            val bitmap = withContext(Dispatchers.IO) { decode(appContext, book, sizePx) }
            if (bitmap != null) cache.put(key, bitmap) else missing += key
            if (bitmap != null && view.tag == key) showCover(view, bitmap)
        }
    }

    fun showPlaceholder(view: ImageView) {
        view.scaleType = ImageView.ScaleType.CENTER
        view.setImageResource(R.drawable.ic_book_placeholder)
    }

    private fun showCover(view: ImageView, bitmap: Bitmap) {
        view.scaleType = ImageView.ScaleType.CENTER_CROP
        view.setImageBitmap(bitmap)
    }

    private fun decode(ctx: Context, book: Book, sizePx: Int): Bitmap? {
        book.coverUri?.let { uri -> decodeUri(ctx, Uri.parse(uri), sizePx)?.let { return it } }
        val first = book.tracks.firstOrNull() ?: return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(ctx, Uri.parse(first.uri))
            retriever.embeddedPicture?.let { decodeBytes(it, sizePx) }
        } catch (e: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun decodeUri(ctx: Context, uri: Uri, sizePx: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, sizePx)
            }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun decodeBytes(bytes: ByteArray, sizePx: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, sizePx)
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    } catch (e: OutOfMemoryError) {
        null
    }

    private fun sampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= target && height / (sample * 2) >= target) sample *= 2
        return sample
    }
}
