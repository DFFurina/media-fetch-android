package com.codetea.mediafetch.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.codetea.mediafetch.core.DownloadTask
import com.codetea.mediafetch.core.Registry
import com.codetea.mediafetch.databinding.ItemTasksBinding

/** 音质标识转显示名，查不到就原样显示 */
internal fun qualityLabel(source: String, value: String): String = try {
    Registry.engine(source).qualityOptions().firstOrNull { it.second == value }?.first ?: value
} catch (_: Throwable) {
    value
}

/** 下载任务列表 */
class TaskAdapter(
    private val onCancel: (DownloadTask) -> Unit,
    private val onRetry: (DownloadTask) -> Unit,
    private val onOpen: (DownloadTask) -> Unit,
) : RecyclerView.Adapter<TaskAdapter.VH>() {

    private val items = ArrayList<DownloadTask>()

    fun submit(list: List<DownloadTask>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class VH(val binding: ItemTasksBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemTasksBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val task = items[position]
        val b = holder.binding

        b.tvTitle.text = task.title.ifBlank { task.item.id }
        b.tvSubtitle.text = "${sourceName(task.source)} · ${qualityLabel(task.source, task.quality)}"
        b.progress.progress = task.progress.coerceIn(0, 100)
        b.tvState.text = stateText(task)

        when (task.state) {
            DownloadTask.State.RUNNING, DownloadTask.State.QUEUED -> {
                b.btnAction.visibility = View.VISIBLE
                b.btnAction.text = "取消"
                b.btnAction.setOnClickListener { onCancel(task) }
            }
            DownloadTask.State.FAILED -> {
                b.btnAction.visibility = View.VISIBLE
                b.btnAction.text = "重试"
                b.btnAction.setOnClickListener { onRetry(task) }
            }
            else -> {
                b.btnAction.visibility = View.GONE
                b.btnAction.setOnClickListener(null)
            }
        }

        b.root.setOnClickListener { onOpen(task) }
    }

    private fun stateText(task: DownloadTask): String = when (task.state) {
        DownloadTask.State.DONE -> "完成 ${task.progress}%"
        DownloadTask.State.FAILED -> "失败：${task.detail.ifBlank { "未知错误" }}"
        DownloadTask.State.CANCELLED -> "已取消"
        DownloadTask.State.RUNNING -> "${task.detail.ifBlank { "下载中" }} ${task.progress}%"
        DownloadTask.State.QUEUED -> "排队中"
    }
}
