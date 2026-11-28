package com.folderbooks.player

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/** The shelf: every folder with audio files shown as a book with its cover. */
class MainActivity : ControllerActivity() {

    private lateinit var adapter: BookAdapter
    private lateinit var scanProgress: ProgressBar
    private lateinit var emptyView: View
    private lateinit var emptyText: TextView
    private lateinit var mini: View
    private lateinit var miniCover: ImageView
    private lateinit var miniTitle: TextView
    private lateinit var miniSubtitle: TextView
    private lateinit var miniPlay: ImageButton

    private var books: List<Book> = emptyList()
    private var libraryLoaded = false
    private var miniBook: Book? = null
    private var scanJob: Job? = null

    private val pickFolder =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                try {
                    LibraryStore.addRoot(this, uri)
                    rescan()
                } catch (e: SecurityException) {
                    Toast.makeText(this, R.string.folder_permission_error, Toast.LENGTH_LONG).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<View>(R.id.root).applySystemBarPadding()
        setSupportActionBar(findViewById<MaterialToolbar>(R.id.toolbar))

        scanProgress = findViewById(R.id.scanProgress)
        emptyView = findViewById(R.id.empty)
        emptyText = findViewById(R.id.emptyText)
        mini = findViewById(R.id.mini)
        miniCover = findViewById(R.id.miniCover)
        miniTitle = findViewById(R.id.miniTitle)
        miniSubtitle = findViewById(R.id.miniSubtitle)
        miniPlay = findViewById(R.id.miniPlay)

        adapter = BookAdapter(lifecycleScope) { openBook(it) }
        val list = findViewById<RecyclerView>(R.id.books)
        val spans = max(2, resources.configuration.screenWidthDp / 170)
        list.layoutManager = GridLayoutManager(this, spans)
        list.adapter = adapter

        findViewById<Button>(R.id.chooseFolder).setOnClickListener { pickFolder.launch(null) }
        mini.setOnClickListener { miniBook?.let { openBook(it) } }
        miniPlay.setOnClickListener { onMiniPlayClicked() }

        lifecycleScope.launch {
            val cached = withContext(Dispatchers.IO) { LibraryStore.cachedBooks(applicationContext) }
            showBooks(cached)
            // Pick up added / removed files every time the app is opened.
            if (savedInstanceState == null && LibraryStore.roots(this@MainActivity).isNotEmpty()) rescan()
        }
    }

    override fun onResume() {
        super.onResume()
        adapter.refreshProgress()
        updateMini()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        R.id.action_add_folder -> {
            pickFolder.launch(null)
            true
        }
        R.id.action_rescan -> {
            rescan()
            true
        }
        R.id.action_manage_folders -> {
            manageFolders()
            true
        }
        else -> super.onOptionsItemSelected(item)
    }

    override fun onPlayerChanged() = updateMini()

    private fun openBook(book: Book) {
        startActivity(
            Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_BOOK_ID, book.id)
        )
    }

    private fun rescan() {
        if (scanJob?.isActive == true) return
        scanProgress.visibility = View.VISIBLE
        scanJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { LibraryStore.rescan(applicationContext) }
            CoverLoader.clearMissing()
            scanProgress.visibility = View.GONE
            showBooks(result)
        }
    }

    private fun showBooks(list: List<Book>) {
        books = list
        libraryLoaded = true
        adapter.submit(list)
        if (list.isEmpty()) {
            emptyView.visibility = View.VISIBLE
            emptyText.setText(
                if (LibraryStore.roots(this).isEmpty()) R.string.empty_no_folder else R.string.empty_no_books
            )
        } else {
            emptyView.visibility = View.GONE
        }
        updateMini()
    }

    private fun manageFolders() {
        val roots = LibraryStore.roots(this)
        if (roots.isEmpty()) {
            pickFolder.launch(null)
            return
        }
        val labels = roots.map { LibraryStore.rootLabel(this, it) }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.library_folders)
            .setItems(labels) { _, which ->
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.remove_folder_title)
                    .setMessage(getString(R.string.remove_folder_message, labels[which]))
                    .setPositiveButton(R.string.remove) { _, _ ->
                        LibraryStore.removeRoot(this, roots[which])
                        rescan()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
            .setPositiveButton(R.string.add_folder) { _, _ -> pickFolder.launch(null) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Bottom bar with the book that is playing, or the one listened to last. */
    private fun updateMini() {
        if (!::mini.isInitialized || !libraryLoaded) return
        val c = controller
        val loadedId = c?.let { PlayerBridge.currentBookId(this, it) }
        val bookId = loadedId ?: Prefs.lastBookId(this)
        val book = bookId?.let { id -> books.firstOrNull { it.id == id } }
        if (book == null) {
            mini.visibility = View.GONE
            miniBook = null
            return
        }
        mini.visibility = View.VISIBLE
        if (miniBook?.id != book.id || miniBook?.coverUri != book.coverUri) {
            CoverLoader.into(lifecycleScope, miniCover, book, MINI_COVER_PX)
        }
        miniBook = book
        miniTitle.text = book.title

        val isLoaded = c != null && loadedId == book.id
        miniSubtitle.text = if (isLoaded) {
            c?.currentMediaItem?.mediaMetadata?.title ?: ""
        } else {
            val p = Prefs.progress(this, book.id)
            if (p == null || p.finished) {
                resources.getQuantityString(R.plurals.files, book.tracks.size, book.tracks.size)
            } else {
                getString(R.string.chapter_of, p.trackIndex + 1, book.tracks.size)
            }
        }
        val showPlay = !isLoaded || c == null || PlayerBridge.showPlayButton(c)
        miniPlay.setImageResource(if (showPlay) R.drawable.ic_play else R.drawable.ic_pause)
        miniPlay.contentDescription = getString(if (showPlay) R.string.play else R.string.pause)
    }

    private fun onMiniPlayClicked() {
        val c = controller ?: return
        val book = miniBook ?: return
        if (c.mediaItemCount > 0 && PlayerBridge.currentBookId(this, c) == book.id) {
            PlayerBridge.togglePlayPause(c)
        } else {
            PlayerBridge.playBook(this, c, book)
        }
    }

    companion object {
        private const val MINI_COVER_PX = 160
    }
}
