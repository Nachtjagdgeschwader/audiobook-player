package com.folderbooks.player

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log

/**
 * Walks the chosen library folders through the Storage Access Framework.
 *
 * Rules:
 *  - every folder that directly contains audio files becomes a book; its files, in natural
 *    order, are the book's playlist;
 *  - a folder with no audio of its own but with "CD1", "CD2" / "Disc 1" / "Part 1" / "Диск 1"…
 *    subfolders becomes ONE book with all discs joined in order;
 *  - the cover is an image in the book folder, preferring names like cover / folder / front.
 */
object LibraryScanner {
    private const val TAG = "LibraryScanner"
    private const val MAX_DEPTH = 8

    private val AUDIO_EXT = setOf(
        "mp3", "m4a", "m4b", "aac", "ogg", "oga", "opus", "flac", "wav", "mka", "3gp", "amr",
    )
    private val NOT_AUDIO_EXT = setOf("m3u", "m3u8", "pls", "cue", "txt", "nfo")
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif")
    private val COVER_NAMES = listOf("cover", "folder", "front", "album", "art")
    private val DISC_DIR = Regex(
        """^\s*(cd|disc|disk|part|pt|vol|volume|диск|часть|частина|том)\.?\s*[-_#]?\s*\d+.*$""",
        RegexOption.IGNORE_CASE,
    )

    private class Entry(val docId: String, val name: String)
    private class Listing(val audio: List<Entry>, val images: List<Entry>, val dirs: List<Entry>)

    private val byName = Comparator<Entry> { a, b -> NaturalOrder.compare(a.name, b.name) }

    fun scan(context: Context, treeUris: List<Uri>): List<Book> {
        val books = ArrayList<Book>()
        for (tree in treeUris) {
            try {
                scanTree(context, tree, books)
            } catch (e: Exception) {
                // Permission revoked, SD card removed, etc. Skip this root.
                Log.w(TAG, "Cannot scan $tree", e)
            }
        }
        return books.sortedWith { a, b -> NaturalOrder.compare(a.title, b.title) }
    }

    private fun scanTree(ctx: Context, tree: Uri, out: MutableList<Book>) {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val name = queryName(ctx, DocumentsContract.buildDocumentUriUsingTree(tree, rootId))
            ?: rootId.substringAfterLast(':').substringAfterLast('/').ifEmpty { "Audiobooks" }
        visit(ctx, tree, Entry(rootId, name), out, 0)
    }

    private fun visit(ctx: Context, tree: Uri, dir: Entry, out: MutableList<Book>, depth: Int) {
        val listing = list(ctx, tree, dir.docId)
        var subdirs: List<Entry> = listing.dirs

        if (listing.audio.isNotEmpty()) {
            val tracks = listing.audio.map { it to it.name.substringBeforeLast('.') }
            out += makeBook(tree, dir, tracks, listing.images)
        } else {
            val discs = listing.dirs.filter { DISC_DIR.matches(it.name) }
            if (discs.size >= 2) {
                val tracks = ArrayList<Pair<Entry, String>>()
                val images = ArrayList(listing.images)
                val merged = HashSet<Entry>()
                for (disc in discs) {
                    val dl = list(ctx, tree, disc.docId)
                    if (dl.audio.isEmpty()) continue
                    for (a in dl.audio) tracks += a to "${disc.name} · ${a.name.substringBeforeLast('.')}"
                    if (images.isEmpty()) images += dl.images
                    merged += disc
                }
                if (merged.size >= 2) {
                    out += makeBook(tree, dir, tracks, images)
                    subdirs = listing.dirs.filter { it !in merged }
                }
            }
        }

        if (depth < MAX_DEPTH) {
            for (d in subdirs) visit(ctx, tree, d, out, depth + 1)
        }
    }

    private fun list(ctx: Context, tree: Uri, docId: String): Listing {
        val audio = ArrayList<Entry>()
        val images = ArrayList<Entry>()
        val dirs = ArrayList<Entry>()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val projection = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
        )
        ctx.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                if (name.startsWith(".")) continue
                val mime = c.getString(2) ?: ""
                val entry = Entry(id, name)
                when {
                    mime == Document.MIME_TYPE_DIR -> dirs += entry
                    isAudio(name, mime) -> audio += entry
                    isImage(name, mime) -> images += entry
                }
            }
        }
        audio.sortWith(byName)
        images.sortWith(byName)
        dirs.sortWith(byName)
        return Listing(audio, images, dirs)
    }

    private fun ext(name: String) = name.substringAfterLast('.', "").lowercase()

    private fun isAudio(name: String, mime: String): Boolean {
        val e = ext(name)
        if (e in NOT_AUDIO_EXT) return false
        return e in AUDIO_EXT || mime.startsWith("audio/")
    }

    private fun isImage(name: String, mime: String) =
        ext(name) in IMAGE_EXT || mime.startsWith("image/")

    private fun pickCover(images: List<Entry>): Entry? {
        if (images.isEmpty()) return null
        for (key in COVER_NAMES) {
            images.firstOrNull { it.name.substringBeforeLast('.').lowercase().contains(key) }
                ?.let { return it }
        }
        return images.firstOrNull { !it.name.lowercase().contains("back") } ?: images.first()
    }

    private fun makeBook(
        tree: Uri,
        dir: Entry,
        tracks: List<Pair<Entry, String>>,
        images: List<Entry>,
    ): Book {
        fun uriOf(e: Entry) = DocumentsContract.buildDocumentUriUsingTree(tree, e.docId).toString()
        return Book(
            id = uriOf(dir),
            title = dir.name,
            tracks = tracks.map { (entry, title) -> Track(uriOf(entry), title) },
            coverUri = pickCover(images)?.let { uriOf(it) },
        )
    }

    private fun queryName(ctx: Context, uri: Uri): String? = try {
        ctx.contentResolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: Exception) {
        null
    }
}
