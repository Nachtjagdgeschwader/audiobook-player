package com.folderbooks.player

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlin.math.max
import kotlin.math.min

class BookAdapter(
    private val scope: CoroutineScope,
    private val onClick: (Book) -> Unit,
) : RecyclerView.Adapter<BookAdapter.Holder>() {

    private var items: List<Book> = emptyList()

    @SuppressLint("NotifyDataSetChanged")
    fun submit(books: List<Book>) {
        items = books
        notifyDataSetChanged()
    }

    @SuppressLint("NotifyDataSetChanged")
    fun refreshProgress() = notifyDataSetChanged()

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.cover)
        val progress: ProgressBar = view.findViewById(R.id.progress)
        val title: TextView = view.findViewById(R.id.title)
        val subtitle: TextView = view.findViewById(R.id.subtitle)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_book, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val book = items[position]
        val ctx = holder.itemView.context
        val count = book.tracks.size
        holder.title.text = book.title

        val p = Prefs.progress(ctx, book.id)
        when {
            p == null -> {
                holder.subtitle.text = ctx.resources.getQuantityString(R.plurals.files, count, count)
                holder.progress.visibility = View.INVISIBLE
            }
            p.finished -> {
                holder.subtitle.text = ctx.getString(R.string.finished)
                holder.progress.visibility = View.VISIBLE
                holder.progress.progress = 100
            }
            else -> {
                val chapter = min(p.trackIndex + 1, max(count, 1))
                holder.subtitle.text = ctx.getString(R.string.chapter_of, chapter, count)
                holder.progress.visibility = View.VISIBLE
                holder.progress.progress = max(2, p.trackIndex * 100 / max(count, 1))
            }
        }

        CoverLoader.into(scope, holder.cover, book, GRID_COVER_PX)
        holder.itemView.setOnClickListener { onClick(book) }
    }

    companion object {
        const val GRID_COVER_PX = 512
    }
}
