package com.folderbooks.player

import android.content.Context

data class Progress(val trackIndex: Int, val positionMs: Long, val finished: Boolean)

/** Per-book listening position, the last opened book and the playback speed. */
object Prefs {
    private const val PROGRESS = "progress"
    private const val SETTINGS = "settings"
    private const val KEY_LAST_BOOK = "last_book"
    private const val KEY_SPEED = "speed"

    private fun progressPrefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PROGRESS, Context.MODE_PRIVATE)

    private fun settings(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)

    fun progress(ctx: Context, bookId: String): Progress? {
        val raw = progressPrefs(ctx).getString(bookId, null) ?: return null
        val parts = raw.split('|')
        return try {
            Progress(parts[0].toInt(), parts[1].toLong(), parts.getOrNull(2) == "1")
        } catch (e: Exception) {
            null
        }
    }

    fun saveProgress(ctx: Context, bookId: String, trackIndex: Int, positionMs: Long, finished: Boolean) {
        val value = "$trackIndex|${positionMs.coerceAtLeast(0)}|${if (finished) 1 else 0}"
        progressPrefs(ctx).edit().putString(bookId, value).apply()
    }

    fun lastBookId(ctx: Context): String? = settings(ctx).getString(KEY_LAST_BOOK, null)

    fun setLastBookId(ctx: Context, id: String) {
        settings(ctx).edit().putString(KEY_LAST_BOOK, id).apply()
    }

    fun speed(ctx: Context): Float = settings(ctx).getFloat(KEY_SPEED, 1f)

    fun setSpeed(ctx: Context, speed: Float) {
        settings(ctx).edit().putFloat(KEY_SPEED, speed).apply()
    }
}
