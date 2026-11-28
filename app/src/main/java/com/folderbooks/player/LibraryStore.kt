package com.folderbooks.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONArray
import java.io.File

/** Library folders the user picked, plus a cached scan result so the shelf opens instantly. */
object LibraryStore {
    private const val PREFS = "library"
    private const val KEY_ROOTS = "roots"
    private const val CACHE_FILE = "library.json"

    @Volatile
    private var cached: List<Book>? = null

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun roots(ctx: Context): List<Uri> =
        (prefs(ctx).getStringSet(KEY_ROOTS, null) ?: emptySet())
            .sorted()
            .map { Uri.parse(it) }

    fun addRoot(ctx: Context, uri: Uri) {
        ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val set = HashSet(prefs(ctx).getStringSet(KEY_ROOTS, null) ?: emptySet())
        set += uri.toString()
        prefs(ctx).edit().putStringSet(KEY_ROOTS, set).apply()
    }

    fun removeRoot(ctx: Context, uri: Uri) {
        try {
            ctx.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
        }
        val set = HashSet(prefs(ctx).getStringSet(KEY_ROOTS, null) ?: emptySet())
        set -= uri.toString()
        prefs(ctx).edit().putStringSet(KEY_ROOTS, set).apply()
    }

    /** Human-readable name such as "Internal storage/Audiobooks". */
    fun rootLabel(ctx: Context, uri: Uri): String {
        val docId = try {
            DocumentsContract.getTreeDocumentId(uri)
        } catch (e: Exception) {
            return uri.toString()
        }
        val volume = docId.substringBefore(':')
        val path = docId.substringAfter(':', "")
        val volumeName = if (volume == "primary") ctx.getString(R.string.internal_storage) else volume
        return if (path.isEmpty()) volumeName else "$volumeName/$path"
    }

    /** Last scan result. Reads from disk on first call, so call it off the main thread. */
    fun cachedBooks(ctx: Context): List<Book> {
        cached?.let { return it }
        val file = File(ctx.applicationContext.filesDir, CACHE_FILE)
        val books = try {
            if (file.exists()) {
                val arr = JSONArray(file.readText())
                (0 until arr.length()).map { Book.fromJson(arr.getJSONObject(it)) }
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
        cached = books
        return books
    }

    /** Rescans all library folders. Slow: call off the main thread. */
    fun rescan(ctx: Context): List<Book> {
        val app = ctx.applicationContext
        val books = LibraryScanner.scan(app, roots(app))
        val arr = JSONArray()
        for (b in books) arr.put(b.toJson())
        try {
            File(app.filesDir, CACHE_FILE).writeText(arr.toString())
        } catch (_: Exception) {
        }
        cached = books
        return books
    }

    fun find(ctx: Context, id: String): Book? = cachedBooks(ctx).firstOrNull { it.id == id }
}
