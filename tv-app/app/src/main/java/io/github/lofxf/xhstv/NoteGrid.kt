package io.github.lofxf.xhstv

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import io.github.lofxf.tvsource.common.Http
import io.github.lofxf.tvsource.xhs.XhsApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Video-card grid with focus-driven infinite loading, shared by the home and search screens. */
class NoteGrid(
    private val activity: AppCompatActivity,
    private val grid: RecyclerView,
    private val status: TextView,
) {
    var source: FeedSource? = null
        private set
    var onNotLoggedIn: (() -> Unit)? = null
    private var adapter: NoteAdapter? = null
    private var job: Job? = null

    init {
        grid.layoutManager = GridLayoutManager(activity, COLUMNS)
        grid.itemAnimator = null
        status.setOnClickListener { retry() }
    }

    fun show(src: FeedSource, focusFirst: Boolean = true) {
        job?.cancel()
        job = null
        source = src
        val a = NoteAdapter(src.items, { pos -> open(pos) }, { pos -> if (pos >= src.items.size - COLUMNS * 2) loadMore() })
        adapter = a
        grid.adapter = a
        a.sync()
        if (src.items.isEmpty()) {
            loadMore(focusFirst)
        } else {
            status.isVisible = false
        }
    }

    fun retry() {
        val src = source ?: return
        if (src.items.isEmpty()) loadMore(true) else loadMore()
    }

    fun loadMore(focusFirst: Boolean = false) {
        val src = source ?: return
        if (job?.isActive == true || !src.hasMore) return
        job = activity.lifecycleScope.launch {
            if (src.items.isEmpty()) showStatus(activity.getString(R.string.loading))
            try {
                src.loadMore()
                adapter?.sync()
                if (src.items.isEmpty()) {
                    showStatus("这里还没有视频")
                } else {
                    status.isVisible = false
                    if (focusFirst) grid.post { grid.getChildAt(0)?.requestFocus() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: XhsApi.NotLoggedInException) {
                showStatus("${e.message}\n（按确认键重试）")
                onNotLoggedIn?.invoke()
            } catch (e: Exception) {
                if (src.items.isEmpty()) showStatus("加载失败：${e.message}\n（按确认键重试）")
            }
        }
    }

    /** Call from onResume: the player may have loaded more items. */
    fun sync() {
        adapter?.sync()
    }

    private fun showStatus(text: String) {
        status.text = text
        status.isVisible = true
        if (source?.items.isNullOrEmpty()) status.requestFocus()
    }

    private fun open(position: Int) {
        Playlist.source = source
        activity.startActivity(Intent(activity, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_INDEX, position))
    }

    companion object {
        const val COLUMNS = 5
    }
}

class NoteAdapter(
    private val items: List<XhsApi.Note>,
    private val onClick: (Int) -> Unit,
    private val onFocus: (Int) -> Unit,
) : RecyclerView.Adapter<NoteAdapter.Holder>() {

    private var shown = 0

    /** Shows items appended to the shared list since the last call. */
    fun sync() {
        val old = shown
        shown = items.size
        when {
            shown > old -> notifyItemRangeInserted(old, shown - old)
            shown < old -> notifyDataSetChanged()
        }
    }

    override fun getItemCount() = shown

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_note, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val n = items[position]
        holder.title.text = n.title?.takeIf { it.isNotBlank() } ?: n.author ?: ""
        holder.meta.text = listOfNotNull(
            n.author?.takeIf { it.isNotBlank() },
            n.likes?.takeIf { it.isNotBlank() }?.let { "♥ $it" },
        ).joinToString("  ")
        holder.cover.load(n.cover) {
            crossfade(true)
            addHeader("Referer", XhsApi.ORIGIN + "/")
            addHeader("User-Agent", Http.DESKTOP_UA)
        }
        holder.itemView.setOnClickListener { onClick(holder.bindingAdapterPosition) }
        holder.itemView.setOnFocusChangeListener { v, focused ->
            v.animate().scaleX(if (focused) 1.06f else 1f).scaleY(if (focused) 1.06f else 1f).setDuration(120).start()
            v.translationZ = if (focused) 8f else 0f
            if (focused) onFocus(holder.bindingAdapterPosition)
        }
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.cover)
        val title: TextView = view.findViewById(R.id.title)
        val meta: TextView = view.findViewById(R.id.meta)
    }
}
