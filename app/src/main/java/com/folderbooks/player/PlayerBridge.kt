package com.folderbooks.player

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player

/** Shared helpers for turning a [Book] into a playlist and driving a [Player]. */
object PlayerBridge {
    const val EXTRA_BOOK_ID = "book_id"

    fun mediaItems(book: Book): List<MediaItem> {
        val artwork = book.coverUri?.let { Uri.parse(it) }
        return book.tracks.mapIndexed { index, track ->
            val extras = Bundle().apply { putString(EXTRA_BOOK_ID, book.id) }
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(book.title)
                .setAlbumTitle(book.title)
                .setTrackNumber(index + 1)
                .setTotalTrackCount(book.tracks.size)
                .setArtworkUri(artwork)
                .setExtras(extras)
                .build()
            MediaItem.Builder()
                .setMediaId(track.uri)
                .setUri(track.uri)
                .setMediaMetadata(metadata)
                .setRequestMetadata(
                    MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(track.uri)).build()
                )
                .build()
        }
    }

    /** Where to start this book: saved chapter + position, or the beginning if finished. */
    fun startPoint(ctx: Context, book: Book): Pair<Int, Long> {
        val p = Prefs.progress(ctx, book.id) ?: return 0 to 0L
        if (p.finished || book.tracks.isEmpty()) return 0 to 0L
        if (p.trackIndex !in book.tracks.indices) return 0 to 0L
        return p.trackIndex to p.positionMs
    }

    fun currentBookId(ctx: Context, player: Player): String? {
        if (player.mediaItemCount == 0) return null
        return player.currentMediaItem?.mediaMetadata?.extras?.getString(EXTRA_BOOK_ID)
            ?: Prefs.lastBookId(ctx)
    }

    fun saveProgress(ctx: Context, player: Player) {
        val bookId = currentBookId(ctx, player) ?: return
        Prefs.saveProgress(
            ctx,
            bookId,
            player.currentMediaItemIndex,
            player.currentPosition,
            player.playbackState == Player.STATE_ENDED,
        )
    }

    /** Loads [book] at its saved position, remembering where the previous book was left. */
    fun playBook(ctx: Context, player: Player, book: Book, autoplay: Boolean = true) {
        if (book.tracks.isEmpty()) return
        saveProgress(ctx, player)
        Prefs.setLastBookId(ctx, book.id)
        val (index, position) = startPoint(ctx, book)
        player.setMediaItems(mediaItems(book), index, position)
        player.prepare()
        if (autoplay) player.play()
    }

    fun showPlayButton(player: Player): Boolean =
        !player.playWhenReady ||
            player.playbackState == Player.STATE_IDLE ||
            player.playbackState == Player.STATE_ENDED

    fun togglePlayPause(player: Player) {
        if (showPlayButton(player)) {
            when (player.playbackState) {
                Player.STATE_IDLE -> player.prepare()
                Player.STATE_ENDED -> player.seekToDefaultPosition(0)
            }
            player.play()
        } else {
            player.pause()
        }
    }
}
