package com.folderbooks.player

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.session.MediaController
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlayerActivity : ControllerActivity() {

    private lateinit var cover: ImageView
    private lateinit var bookTitle: TextView
    private lateinit var chapterText: TextView
    private lateinit var trackText: TextView
    private lateinit var seekBar: SeekBar
    private lateinit var elapsed: TextView
    private lateinit var remaining: TextView
    private lateinit var playButton: FloatingActionButton
    private lateinit var prevButton: ImageButton
    private lateinit var nextButton: ImageButton
    private lateinit var rewindButton: ImageButton
    private lateinit var forwardButton: ImageButton
    private lateinit var speedButton: MaterialButton
    private lateinit var chaptersButton: MaterialButton

    private var requestHandled = false
    private var shownBookId: String? = null
    private var userSeeking = false
    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            updatePosition()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        findViewById<View>(R.id.root).applySystemBarPadding()
        requestHandled = savedInstanceState?.getBoolean(STATE_HANDLED) ?: false

        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }
        cover = findViewById(R.id.cover)
        bookTitle = findViewById(R.id.bookTitle)
        chapterText = findViewById(R.id.chapter)
        trackText = findViewById(R.id.track)
        seekBar = findViewById(R.id.seek)
        elapsed = findViewById(R.id.elapsed)
        remaining = findViewById(R.id.remaining)
        playButton = findViewById(R.id.play)
        prevButton = findViewById(R.id.prev)
        nextButton = findViewById(R.id.next)
        rewindButton = findViewById(R.id.rewind)
        forwardButton = findViewById(R.id.forward)
        speedButton = findViewById(R.id.speed)
        chaptersButton = findViewById(R.id.chapters)
        CoverLoader.showPlaceholder(cover)

        playButton.setOnClickListener { controller?.let { PlayerBridge.togglePlayPause(it) } }
        prevButton.setOnClickListener { controller?.seekToPrevious() }
        nextButton.setOnClickListener { controller?.seekToNext() }
        rewindButton.setOnClickListener { controller?.seekBack() }
        forwardButton.setOnClickListener { controller?.seekForward() }
        speedButton.setOnClickListener { chooseSpeed() }
        chaptersButton.setOnClickListener { chooseChapter() }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) elapsed.text = formatTime(progress.toLong())
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                userSeeking = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                userSeeking = false
                controller?.seekTo(bar.progress.toLong())
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestHandled = false
        controller?.let { handleRequest(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_HANDLED, requestHandled)
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onControllerReady(c: MediaController) {
        handleRequest(c)
        onPlayerChanged()
    }

    /** Opened for a specific book: load it, unless it is the one already playing. */
    private fun handleRequest(c: MediaController) {
        if (requestHandled) return
        requestHandled = true
        val bookId = intent.getStringExtra(EXTRA_BOOK_ID) ?: return
        if (PlayerBridge.currentBookId(this, c) == bookId) return
        lifecycleScope.launch {
            val book = withContext(Dispatchers.IO) { LibraryStore.find(applicationContext, bookId) }
            val current = controller
            if (book == null || current == null) {
                if (book == null) {
                    Toast.makeText(this@PlayerActivity, R.string.book_missing, Toast.LENGTH_LONG).show()
                }
                return@launch
            }
            PlayerBridge.playBook(this@PlayerActivity, current, book)
        }
    }

    override fun onPlayerChanged() {
        val c = controller ?: return
        val bookId = PlayerBridge.currentBookId(this, c)
        if (bookId != shownBookId) {
            shownBookId = bookId
            showBook(bookId, c)
        }

        val count = c.mediaItemCount
        chapterText.text = if (count > 0) {
            getString(R.string.chapter_of, c.currentMediaItemIndex + 1, count)
        } else {
            ""
        }
        trackText.text = c.currentMediaItem?.mediaMetadata?.title ?: ""

        val showPlay = PlayerBridge.showPlayButton(c)
        playButton.setImageResource(if (showPlay) R.drawable.ic_play else R.drawable.ic_pause)
        playButton.contentDescription = getString(if (showPlay) R.string.play else R.string.pause)
        speedButton.text = formatSpeed(c.playbackParameters.speed)

        val hasMedia = count > 0
        for (v in listOf(playButton, prevButton, nextButton, rewindButton, forwardButton, chaptersButton)) {
            v.isEnabled = hasMedia
        }
        seekBar.isEnabled = hasMedia
        updatePosition()
    }

    private fun showBook(bookId: String?, c: MediaController) {
        bookTitle.text = c.currentMediaItem?.mediaMetadata?.albumTitle ?: ""
        if (bookId == null) {
            CoverLoader.showPlaceholder(cover)
            return
        }
        lifecycleScope.launch {
            val book = withContext(Dispatchers.IO) { LibraryStore.find(applicationContext, bookId) }
            if (shownBookId != bookId) return@launch
            if (book != null) {
                bookTitle.text = book.title
                CoverLoader.into(lifecycleScope, cover, book, PLAYER_COVER_PX)
            } else {
                CoverLoader.showPlaceholder(cover)
            }
        }
    }

    private fun updatePosition() {
        val c = controller ?: return
        val duration = c.duration
        val position = c.currentPosition.coerceAtLeast(0)
        if (duration != C.TIME_UNSET && duration > 0) {
            seekBar.max = duration.toInt()
            if (!userSeeking) {
                seekBar.progress = position.coerceAtMost(duration).toInt()
                elapsed.text = formatTime(position)
            }
            remaining.text = "-" + formatTime(duration - position)
        } else {
            if (!userSeeking) {
                seekBar.max = 1
                seekBar.progress = 0
            }
            elapsed.text = formatTime(position)
            remaining.text = "--:--"
        }
    }

    private fun chooseSpeed() {
        val c = controller ?: return
        val current = c.playbackParameters.speed
        val labels = SPEEDS.map { formatSpeed(it) }.toTypedArray()
        val checked = SPEEDS.indexOfFirst { kotlin.math.abs(it - current) < 0.01f }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.playback_speed)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                controller?.setPlaybackSpeed(SPEEDS[which])
                dialog.dismiss()
            }
            .show()
    }

    private fun chooseChapter() {
        val c = controller ?: return
        val count = c.mediaItemCount
        if (count == 0) return
        val titles = Array<CharSequence>(count) { i ->
            c.getMediaItemAt(i).mediaMetadata.title ?: getString(R.string.chapter_n, i + 1)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.chapters)
            .setSingleChoiceItems(titles, c.currentMediaItemIndex) { dialog, which ->
                controller?.let {
                    it.seekTo(which, 0L)
                    it.play()
                }
                dialog.dismiss()
            }
            .show()
    }

    companion object {
        const val EXTRA_BOOK_ID = "book_id"
        private const val STATE_HANDLED = "request_handled"
        private const val PLAYER_COVER_PX = 1024
        private val SPEEDS = floatArrayOf(0.75f, 0.9f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f)
    }
}
