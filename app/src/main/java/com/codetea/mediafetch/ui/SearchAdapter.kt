package com.codetea.mediafetch.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.codetea.mediafetch.core.MediaItem
import com.codetea.mediafetch.core.Sources
import com.codetea.mediafetch.databinding.ItemSearchBinding
import java.util.Locale

/** 毫秒转 mm:ss；0 或负数返回空串 */
internal fun fmtDuration(ms: Long): String {
    if (ms <= 0L) return ""
    val total = ms / 1000
    return String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
}

/** 音源显示名 */
internal fun sourceName(source: String): String = when (source) {
    Sources.NETEASE -> "网易云"
    Sources.BILIBILI -> "哔哩哔哩"
    else -> source
}

/** 搜索结果列表 */
class SearchAdapter(
    private val onDownload: (MediaItem) -> Unit,
    private val onLongClick: (MediaItem) -> Unit,
) : RecyclerView.Adapter<SearchAdapter.VH>() {

    private val items = ArrayList<MediaItem>()

    fun submit(list: List<MediaItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun append(list: List<MediaItem>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }

    class VH(val binding: ItemSearchBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemSearchBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val b = holder.binding
        b.tvTitle.text = item.title.ifBlank { item.id }
        b.tvSubtitle.text = subtitle(item)
        b.btnDownload.setOnClickListener { onDownload(item) }
        b.root.setOnLongClickListener {
            onLongClick(item)
            true
        }
    }

    /** 副标题：歌手/UP主 · 时长 · 备注 */
    private fun subtitle(item: MediaItem): String {
        val parts = ArrayList<String>()
        if (item.artist.isNotBlank()) parts.add(item.artist)
        fmtDuration(item.durationMs).takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        if (item.note.isNotBlank()) parts.add(item.note)
        if (parts.isEmpty()) parts.add(item.id)
        return parts.joinToString(" · ")
    }
}
